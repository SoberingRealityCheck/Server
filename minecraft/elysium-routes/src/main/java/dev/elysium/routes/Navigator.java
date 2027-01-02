package dev.elysium.routes;

import dev.elysium.walkers.ConnectorBlock;
import dev.elysium.walkers.ConnectorEntity;
import dev.elysium.walkers.Gait;
import dev.elysium.walkers.PilotPayload;
import dev.elysium.walkers.PilotSeat;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Unit;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Walks every mech of a dimension along its route, by the same orders a pilot gives. Three plans, one inside the other: {@link Overland}
 * between two stops, {@link Trail} over the land close by, and the turn to take now. A pilot in the seat always has the last word; the route goes on when they leave it.
 */
public final class Navigator {
    /** Keeps a mech on a route in the world, and brings it back after a restart. */
    static final SubLevelLoadingTicketType<Unit> TICKET = SubLevelLoadingTicketType.create(ElysiumRoutes.id("route"), Unit.CODEC);
    private static final int LOOK = 20, REPLAN = 50;
    /** Ticks without a step before it counts as caught, and how long it then backs away. */
    private static final int CAUGHT = 90, BACK = 45, ASTRAY = 400;
    /** After so many tries it gives up, and tries again only now and then. */
    private static final int TRIES = 6, REST = 600;
    /** How many may walk with nobody within sight: each keeps land loaded for itself. */
    private static final int ALONE = Integer.getInteger("elysium.routes.alone", 4);
    private static final double SIGHT = 192;
    /** How often it looks for one on its way whose land is there and it isn't, every two seconds. */
    private static final int MISSED = 30;

    private static final Map<ServerLevel, Navigator> ALL = new WeakHashMap<>();
    /** When a world is left, or it would stay in memory for good. */
    static void forget() { ALL.clear(); }
    public static Navigator of(ServerLevel level) { return ALL.computeIfAbsent(level, Navigator::new); }

    /** A mech that is standing in the world now. */
    record Mech(ConnectorEntity core, ServerSubLevel body) {
        Vector3d at() {
            BlockPos p = core.getBlockPos();
            return body.logicalPose().transformPosition(new Vector3d(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5), new Vector3d());
        }
        Vector3d fore() {
            Direction d = core.getBlockState().getValue(ConnectorBlock.FACING);
            Vector3d f = body.logicalPose().orientation().transform(new Vector3d(d.getStepX(), 0, d.getStepZ()));
            f.y = 0;
            return f.normalize();
        }
        /** The heading it was told to keep. Its nose may turn aside for a moment to get round something, and steering against that would undo it. */
        Vector3d heading() {
            Direction d = core.getBlockState().getValue(ConnectorBlock.FACING);
            return new Vector3d(d.getStepX(), 0, d.getStepZ()).rotateY(core.gait().yaw());
        }
        boolean there() { return !core.isRemoved() && !body.isRemoved() && core.walking() && core.gait() != null; }
    }

    /** What is thought up on the way and not worth saving. */
    private static final class Mind {
        Route route;
        int next = -1;
        double size, wide, x, z, turned;
        final Ground ground = new Ground();
        List<double[]> far;
        CompletableFuture<List<double[]>> farAsk;
        Trail.Way way;
        CompletableFuture<Trail.Way> wayAsk;
        double fromX, fromZ;
        long planned, seen, still, backing, resting, good, saved, stood;
        int tries, along, astray;
        boolean ticket;
        record Passing(Trail.Snag snag, long until) { }
        final List<Passing> snags = new ArrayList<>();
    }

    private final ServerLevel level;
    private final Map<UUID, Mech> mechs = new HashMap<>();
    private final Map<UUID, Mind> minds = new HashMap<>();
    private final Map<UUID, Ship> ships = new HashMap<>();
    private int alone;

    private Navigator(ServerLevel level) { this.level = level; }

    public Map<UUID, Mech> mechs() { return mechs; }

    Map<UUID, Ship> ships() { return ships; }

    /** Whether one more may be kept going with nobody near. */
    boolean may(Vector3d at) { return level.players().stream().anyMatch(p -> p.distanceToSqr(at.x, at.y, at.z) < SIGHT * SIGHT) || ++alone <= ALONE; }
    void keep(ServerSubLevel body, boolean on) {
        ServerSubLevelContainer all = SubLevelContainer.getContainer(level);
        if (on) all.addForceLoadTicket(body, TICKET, Unit.INSTANCE); else all.removeForceLoadTicket(body, TICKET, Unit.INSTANCE);
    }

    void tick() {
        long now = level.getGameTime();
        Orders orders = Orders.of(level);
        if (now % LOOK == 0) look();
        if (orders.all.isEmpty()) return;
        alone = 0;
        for (Iterator<Map.Entry<UUID, March>> it = orders.all.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Ship ship = ships.get(e.getKey());
            if (ship != null && ship.there()) {
                if (ship.fly(this, e.getValue(), now)) orders.setDirty();
                e.getValue().missed = 0;
                e.getValue().lost = false;
                continue;
            }
            Mech mech = mechs.get(e.getKey());
            if (mech == null || !mech.there()) {
                March gone = e.getValue();
                if (missed(gone, now)) {
                    orders.setDirty();
                    // One that was going nowhere has simply been taken apart.
                    if (!gone.going) { it.remove(); minds.remove(e.getKey()); } else { gone.going = false; gone.lost = true; }
                }
                continue;
            }
            e.getValue().missed = 0;
            e.getValue().lost = false;
            Mind mind = minds.computeIfAbsent(e.getKey(), k -> new Mind());
            March march = e.getValue();
            if (lead(mech, march, mind, now)) orders.setDirty();
            // Hung from a balloon, or dropped from one. Its orders stand, and it walks on from wherever it comes down.
            if (off(mind, now) && (march.state == March.State.WALKING || march.state == March.State.SEARCHING || march.state == March.State.BLOCKED)) march.state = March.State.LIFTED;
        }
    }

    /** One that isn't in the world. If it is on its way, as after a restart, the land where it was last seen is loaded, and the mech comes with it. True when it has been gone from there for a minute. */
    private boolean missed(March march, long now) {
        march.state = march.lost ? March.State.LOST : March.State.WAITING;
        if (march.lost) return march.route.stops().isEmpty();
        if (march.going && ++alone > ALONE || now % 40 != 0) return false;
        BlockPos at = new BlockPos(march.x, march.y, march.z);
        if (march.going) hold(at);
        if (!level.isLoaded(at)) { march.missed = 0; return false; }
        return ++march.missed >= MISSED;
    }

    /** Keeps the land right about a block for a few seconds. */
    void hold(BlockPos at) {
        // With nobody in it a dimension stops its machines after a while.
        level.resetEmptyTime();
        if (!ElysiumRoutes.CUBES || FarLand.ready(level, at) == null) level.getChunkSource().addTicketWithRadius(ElysiumRoutes.LAND, ChunkPos.containing(at), 5);
    }

    private void look() {
        mechs.clear();
        ServerSubLevelContainer all = SubLevelContainer.getContainer(level);
        if (all == null) return;
        for (ServerSubLevel s : all.getAllSubLevels()) {
            BlockPos core = s.getPlot().getCenterBlock();
            if (core != null && level.getBlockEntity(core) instanceof ConnectorEntity e && e.walking()) { mechs.put(e.name(), new Mech(e, s)); gone(s); }
            else if (ElysiumRoutes.AIR) ship(s);
        }
        ships.values().removeIf(s -> !s.there());
    }

    /** It has no controls any more, or has legs now: nothing may hold it in the world in an airship's name. */
    private void gone(ServerSubLevel s) { Ship was = ships.remove(s.getUniqueId()); if (was != null) was.drop(this); }

    private void ship(ServerSubLevel s) {
        Ship was = ships.get(s.getUniqueId());
        // What is built aboard is looked over now and then.
        if (was != null && was.body == s && (level.getGameTime() / LOOK + s.getRuntimeId()) % 10 != 0) return;
        Helm now = Helm.of(level, s);
        if (now == null) gone(s);
        else if (was == null || was.body != s) ships.put(s.getUniqueId(), new Ship(level, s, now));
        else if (!was.helm.same(now)) { was.helm = now; Lessons.of(level).all.remove(s.getUniqueId()); }
    }

    /** One mech, one tick. True if its orders changed in a way worth saving. */
    private boolean lead(Mech mech, March march, Mind mind, long now) {
        Vector3d at = mech.at();
        march.x = (int) Math.floor(at.x);
        march.y = (int) Math.floor(at.y);
        march.z = (int) Math.floor(at.z);
        boolean save = now - mind.saved > 200;
        if (save) mind.saved = now;
        ServerSubLevelContainer all = SubLevelContainer.getContainer(level);
        if (!march.going) {
            march.state = march.arrived ? March.State.ARRIVED : March.State.HALTED;
            if (mind.ticket || mind.next != -2) all.removeForceLoadTicket(mech.body, TICKET, Unit.INSTANCE);
            mind.ticket = false;
            mind.next = -2;
            return save;
        }
        boolean watched = level.players().stream().anyMatch(p -> p.distanceToSqr(at.x, at.y, at.z) < SIGHT * SIGHT);
        if (!watched && ++alone > ALONE) {
            // It stands until somebody comes by or another has arrived; walking on, it would leave its land behind.
            if (mind.ticket) { all.removeForceLoadTicket(mech.body, TICKET, Unit.INSTANCE); mind.ticket = false; mech.core.gait().steer(Gait.Drive.STILL); }
            march.state = March.State.WAITING;
            return save;
        }
        if (!mind.ticket) { all.addForceLoadTicket(mech.body, TICKET, Unit.INSTANCE); mind.ticket = true; }
        Gait gait = mech.core.gait();
        if (gait.parked()) { march.state = March.State.PARKED; fresh(mind, at, now); return save; }
        for (ServerPlayer p : level.players()) if (p.getVehicle() instanceof PilotSeat && Sable.HELPER.getVehicleSubLevel(p) == mech.body) {
            march.state = March.State.PILOTED;
            fresh(mind, at, now);
            mind.way = null;
            mind.far = null;
            return save;
        }

        Route.Stop stop = march.route.stops().get(march.next);
        if (mind.next != march.next || mind.route == null || !mind.route.stops().equals(march.route.stops())) {
            mind.next = march.next;
            mind.route = march.route;
            mind.far = null;
            mind.farAsk = null;
            mind.way = null;
            mind.wayAsk = null;
            mind.planned = 0;
            mind.tries = 0;
            mind.resting = 0;
            fresh(mind, at, now);
        }
        measure(mech, mind, at, now);
        double left = Math.hypot(stop.x() + 0.5 - at.x, stop.z() + 0.5 - at.z);
        if (left < Math.max(1.5 * mind.size, 6)) {
            march.passed();
            if (march.arrived) gait.steer(Gait.Drive.STILL);
            return true;
        }
        keep(mind, at, now);
        if (now < mind.resting) { march.state = March.State.BLOCKED; return save; }

        // ---- the long way round
        if (mind.far == null) {
            // Six legs about a narrow hull catch on as many trunks as a wide hull does.
            if (mind.farAsk == null) mind.farAsk = Overland.plan(level, at.x, at.z, stop.x() + 0.5, stop.z() + 0.5, mind.size, 2 * (mind.wide - 1.5) + 4 * Math.max(0, gait.legs() - 4));
            march.state = March.State.SEARCHING;
            if (!mind.farAsk.isDone()) return save;
            mind.far = new ArrayList<>(mind.farAsk.exceptionally(t -> { ElysiumRoutes.LOG.warn("Could not plan a route", t); return List.of(new double[]{stop.x() + 0.5, stop.z() + 0.5}); }).join());
            mind.farAsk = null;
            mind.fromX = at.x;
            mind.fromZ = at.z;
        }
        while (mind.far.size() > 1 && Math.hypot(mind.far.getFirst()[0] - at.x, mind.far.getFirst()[1] - at.z) < 40) {
            double[] was = mind.far.removeFirst();
            mind.fromX = was[0];
            mind.fromZ = was[1];
        }

        // ---- the way over the land close by
        if (mind.wayAsk != null && mind.wayAsk.isDone()) {
            Trail.Way found = mind.wayAsk.exceptionally(t -> { ElysiumRoutes.LOG.warn("Could not find a way", t); return null; }).join();
            mind.wayAsk = null;
            if (found != null) { mind.way = found; mind.along = 0; }
        }
        if (mind.wayAsk == null && now - mind.planned > REPLAN) plan(mind, at, now);
        if (now < mind.backing) { march.state = March.State.WALKING; gait.steer(order(march, -1, 0.35 * Math.signum(mind.turned))); return save; }
        if (mind.way == null) { march.state = March.State.SEARCHING; fresh(mind, at, now); return save; }
        march.state = March.State.WALKING;
        return follow(mech, march, mind, at, left, now) || save;
    }

    private static Gait.Drive order(March m, double ahead, double turn) {
        return new Gait.Drive(ahead, turn, false, false, new PilotPayload(m.route.pace(), false, false, false, 0, 0, 0, new Vector3f(), 0));
    }

    /** Too high for its legs, for longer than any jump takes. */
    private static boolean off(Mind mind, long now) { return mind.stood > 0 && now - mind.stood > 40; }

    private static void fresh(Mind mind, Vector3d at, long now) { mind.x = at.x; mind.z = at.z; mind.still = now; mind.astray = 0; }

    /** How long its legs are, near enough: how high the connector stands over the ground. */
    private void measure(Mech mech, Mind mind, Vector3d at, long now) {
        BlockPos.MutableBlockPos below = BlockPos.containing(at.x, at.y, at.z).mutable();
        for (int n = 0; n < 64 && !level.getBlockState(below).blocksMotion(); n++) below.move(0, -1, 0);
        double up = Math.max(at.y - below.getY() - 1, 1.5);
        // Higher than any legs of its own would put it, it is being carried. Were the legs misjudged, that mends itself in a while.
        boolean carried = mind.size > 0 && up > 1.7 * mind.size + 2;
        if (!carried) mind.stood = now;
        up = Math.min(up, 24);
        mind.size = mind.size == 0 ? up : mind.size + (!carried ? 0.02 : up < 24 ? 0.001 : 0) * (up - mind.size);
        // The box is square with the world, so a hull at an angle fills more of it than it is wide.
        var box = mech.body.boundingBox();
        double a = (box.maxX() - box.minX()) / 2, b = (box.maxZ() - box.minZ()) / 2;
        Vector3d f = mech.fore();
        double c = Math.abs(f.z), s = Math.abs(f.x), det = c * c - s * s;
        double half = Math.abs(det) > 0.6 ? (a * c - b * s) / det : mind.wide == 0 ? Math.min(a, b) * 0.75 : mind.wide - 1.5;
        mind.wide = Math.clamp(half + 1.5, 1.5, 24);
    }

    /** Has the land about a mech kept and made, as nobody else may be near to do it. */
    private void keep(Mind mind, Vector3d at, long now) {
        if (now - mind.seen < 40) return;
        mind.seen = now;
        BlockPos here = BlockPos.containing(at.x, at.y, at.z);
        hold(here);
        if (ElysiumRoutes.CUBES && FarLand.ready(level, here) != null) {
            for (int dx = -48; dx <= 48; dx += 48) for (int dz = -48; dz <= 48; dz += 48) if (dx != 0 || dz != 0) {
                int x = here.getX() + dx, z = here.getZ() + dz;
                int y = level.isLoaded(new BlockPos(x, here.getY(), z)) ? Math.clamp(level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z), here.getY() - 48, here.getY() + 48) : here.getY();
                FarLand.ready(level, new BlockPos(x, y, z));
            }
        }
    }

    private void plan(Mind mind, Vector3d at, long now) {
        int pad = Trail.REACH + 12;
        if (!mind.ground.read(level, (int) at.x - pad, (int) at.z - pad, (int) at.x + pad, (int) at.z + pad, (int) at.y, 8)) return;
        mind.ground.trim((int) at.x, (int) at.z, 2 * pad);
        mind.planned = now;
        mind.snags.removeIf(s -> s.until < now);
        double[] to = mind.far.getFirst();
        double dx = to[0] - at.x, dz = to[1] - at.z, far = Math.hypot(dx, dz), part = Math.min(1, (Trail.REACH - 6) / Math.max(1, far));
        double gx = at.x + dx * part, gz = at.z + dz * part, x0 = mind.fromX, z0 = mind.fromZ;
        Trail.Walker walker = new Trail.Walker(at.x, at.z, mind.size, mind.wide);
        var plots = mind.ground.copy();
        List<Trail.Snag> snags = mind.snags.stream().map(Mind.Passing::snag).toList();
        mind.wayAsk = CompletableFuture.supplyAsync(() -> Trail.find(plots, walker, snags, x0, z0, gx, gz), Util.backgroundExecutor());
    }

    private boolean follow(Mech mech, March march, Mind mind, Vector3d at, double left, long now) {
        Trail.Way way = mind.way;
        // On along the way to the point nearest by, and aim some way past it.
        double least = Double.MAX_VALUE;
        for (int k = mind.along, n = mind.along; k < way.length() && k < n + 24; k++) {
            double d = Math.hypot(way.x()[k] - at.x, way.z()[k] - at.z);
            if (d < least) { least = d; mind.along = k; }
        }
        int aim = mind.along;
        double ahead = Math.max(1.1 * mind.size, 4);
        while (aim + 1 < way.length() && Math.hypot(way.x()[aim] - at.x, way.z()[aim] - at.z) < ahead) aim++;
        double dx = way.x()[aim] - at.x, dz = way.z()[aim] - at.z, off = Math.hypot(dx, dz);

        // The end of a way that doesn't get there: as near as the land lets it come.
        if (!way.whole() && aim == way.length() - 1 && off < Math.max(0.8 * mind.size, 3)) {
            if (left < Trail.REACH && ++mind.tries > 2) { march.passed(); if (march.arrived) mech.core.gait().steer(Gait.Drive.STILL); return true; }
            caught(mind, at, dx, dz, Math.max(8, 2 * mind.size), now);
            return false;
        }
        // Never onto land that isn't there yet.
        if (!level.isLoaded(BlockPos.containing(way.x()[aim], at.y, way.z()[aim]))) { fresh(mind, at, now); mech.core.gait().steer(Gait.Drive.STILL); return false; }

        // While it finds its own way round something it is left alone, but not for longer than it takes to try everything once.
        if (mind.astray < ASTRAY && Walk.astray(mech.core.gait())) mind.astray++;
        Vector3d f = mech.heading();
        double turn = Math.atan2(dx * f.z - dz * f.x, dx * f.x + dz * f.z);
        mech.core.gait().steer(order(march, Math.abs(turn) > 1 ? 0 : Math.cos(turn), Math.clamp(1.6 * turn, -1, 1)));

        boolean turning = Math.abs(turn) > 1 && Math.abs(turn - mind.turned) > 0.3;
        if (Math.hypot(at.x - mind.x, at.z - mind.z) > Math.max(1.5, 0.35 * mind.size) || turning) {
            fresh(mind, at, now);
            mind.turned = turn;
            if (now - mind.good > 300) mind.tries = 0;
        } else if (now - mind.still - mind.astray > CAUGHT) {
            mind.turned = turn;
            caught(mind, at, f.x, f.z, Math.max(1.5, 0.4 * mind.size), now);
        }
        return false;
    }

    /** It won't go this way: remembers the spot for some minutes, backs off and looks again. */
    private void caught(Mind mind, Vector3d at, double dx, double dz, double wide, long now) {
        double d = Math.max(0.01, Math.hypot(dx, dz)), out = mind.wide + wide;
        mind.snags.add(new Mind.Passing(new Trail.Snag(at.x + dx / d * out, at.z + dz / d * out, wide), now + 6000));
        mind.good = now;
        mind.backing = now + BACK;
        mind.planned = 0;
        fresh(mind, at, now + BACK);
        if (++mind.tries < TRIES) return;
        mind.tries = 3;
        mind.resting = now + REST;
        mind.snags.clear();
        mind.far = null;
    }

    /** For the trials. */
    public String report() {
        StringBuilder all = new StringBuilder();
        Orders.of(level).all.forEach((id, m) -> {
            Mind mind = minds.get(id);
            if (ships.get(id) != null) all.append(ships.get(id)).append(' ');
            all.append(m.state).append(" to ").append(m.next).append(mind == null ? "" : String.format(" legs %.1f half %.1f tries %d snags %d far %d way %s", mind.size, mind.wide, mind.tries, mind.snags.size(), mind.far == null ? -1 : mind.far.size(), mind.way == null ? "none" : mind.way.length() + (mind.way.whole() ? "" : " short")));
        });
        return all.toString();
    }

    /** The way it has in mind, as x and z in turn, for the map: what is left of the trail close by and then the long way. */
    List<Integer> way(UUID name) {
        Mind mind = minds.get(name);
        List<Integer> out = new ArrayList<>();
        if (mind == null || mind.far == null || mind.next < 0) return out;
        if (mind.way != null) for (int k = mind.along; k < mind.way.length(); k += Math.max(1, mind.way.length() / 12)) { out.add((int) mind.way.x()[k]); out.add((int) mind.way.z()[k]); }
        for (double[] p : mind.far) { if (out.size() > 100) break; out.add((int) p[0]); out.add((int) p[1]); }
        return out;
    }
}
