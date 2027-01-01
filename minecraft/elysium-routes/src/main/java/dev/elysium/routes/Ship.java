package dev.elysium.routes;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.util.Util;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3d;

/** Flies one airship along its route by its own levers and wheels. It goes straight for the next stop at the height drawn there, and over whatever land stands higher than that. */
final class Ship {
    /** What it keeps between its keel and the land, and how high it flies over a stop with no height of its own. */
    private static final double CLEAR = 8, OVER = 24;
    /** The climb it asks for, in blocks a second. */
    private static final double CLIMB = 3;
    /** How far it may lean, as the sine of the angle. */
    private static final double LEAN = 0.35;
    /** How long it leaves the controls to somebody who touched them, in ticks. */
    private static final int HANDS_OFF = 200;
    private static final int FAR = 40, CELL = 16;
    /** So long in one place, in ticks, and the table says that it gets nowhere. */
    private static final int STUCK = 900;

    final ServerLevel level;
    final ServerSubLevel body;
    Helm helm;
    private boolean ticket;
    private long held, hands = -HANDS_OFF, saved;
    private double trim, leant;
    private String told = "";
    /** Land far ahead, each cell the highest of what is there, and where the reading began. */
    private double[] ahead;
    private double aheadX, aheadZ, aheadDx, aheadDz;
    private CompletableFuture<double[]> ask;
    private long asked;
    private boolean waiting;
    /** Where it was when it last got anywhere, and when. */
    private double stillX, stillY, stillZ;
    private long still;
    private int stands;
    private long seen;
    private Route.Stop askedFor;

    Ship(ServerLevel level, ServerSubLevel body, Helm helm) { this.level = level; this.body = body; this.helm = helm; }

    /** In the middle, and as high as the keel. */
    Vector3d at() { var p = body.logicalPose().position(); return new Vector3d(p.x(), body.boundingBox().minY(), p.z()); }
    /** Where it was told to stay, and for how long it has been sliding away from there. In steps of five ticks. */
    private static final int SLIDES = 80;
    private double spotX, spotZ;
    private int slides;

    Vector3d fore() { return helm.fore(); }
    boolean there() { return !body.isRemoved(); }

    /** One tick. True if its orders changed in a way worth saving. {@code alone}: nobody is near to keep the land about it. */
    boolean fly(Navigator nav, March march, long now) {
        Vector3d at = at();
        march.x = (int) Math.floor(at.x);
        march.y = (int) Math.floor(at.y);
        march.z = (int) Math.floor(at.z);
        boolean save = now - saved > 200;
        if (save) saved = now;
        // Told to stop, or there: it stays where it is in the air until somebody takes it over.
        boolean hover = !march.going, down = march.arrived && march.route.land();
        if (hover) march.state = !march.arrived ? March.State.HALTED : down && Double.isNaN(march.high) ? March.State.LANDED : March.State.ARRIVED;
        if (hover && Double.isNaN(march.high)) { drop(nav); return save; }
        boolean room = nav.may(at);
        if (!room) {
            // Too many out alone: it hangs where it is until somebody comes by, and its land may go.
            march.state = March.State.WAITING;
            drop(nav);
            if (!helm.learned || Double.isNaN(march.high)) return save;
            if (!waiting) march.high = at.y;
            hover = true;
            down = false;
        }
        waiting = !room;
        if (!hover) { slides = 0; spotX = at.x; spotZ = at.z; }
        if (room && !ticket) { nav.keep(body, true); ticket = true; }
        if (room && now - held > 40) { held = now; nav.hold(BlockPos.containing(at.x, at.y, at.z)); }

        if (helm.touched()) { hands = now; helm.settle(); if (hover) { march.high = Double.NaN; drop(nav); return save; } }
        if (now - hands < HANDS_OFF) { march.state = March.State.PILOTED; return save; }
        if (helm.lost()) Lessons.of(level).all.remove(body.getUniqueId());
        if (!helm.learned) {
            if (!helm.learning()) helm.recall(Lessons.of(level).all.get(body.getUniqueId()));
            if (!helm.learned) {
                march.state = March.State.LEARNING;
                if (!helm.learn()) return save;
                ElysiumRoutes.LOG.debug("Learned a ship: {}", helm);
                Lessons lessons = Lessons.of(level);
                lessons.all.put(body.getUniqueId(), helm.lesson());
                lessons.setDirty();
            }
        }
        if (now % 5 != 0) return save;

        var v = body.latestLinearVelocity;
        Vector3d f = helm.fore();
        double speed = v.x * f.x + v.z * f.z, push = 0, err = 0, strong = helm.push * helm.air();
        if (!hover) {
            if (helm.push < 1 || helm.turn < 1) { march.state = March.State.NO_HELM; return save; }
            Route.Stop stop = march.route.stops().get(march.next);
            double dx = stop.x() + 0.5 - at.x, dz = stop.z() + 0.5 - at.z, left = Math.hypot(dx, dz);
            boolean last = march.next == march.route.stops().size() - 1 && !march.route.patrol();
            var box = body.boundingBox();
            double half = Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ()) / 2;
            // A ship with a rudder takes a wide turn: one that is already past a stop would circle round it for ever.
            if (left < (last ? Math.max(8, half) : Math.max(half + 6, 2 * speed)) || !helm.spins && left < 45 && Math.abs(err(dx, dz, f)) > 1.3) { march.passed(); return true; }
            double ground = land((int) stop.x(), (int) stop.z());
            march.high = stop.height() != Route.Stop.GROUND ? stop.height() : Double.isNaN(ground) ? Double.isNaN(march.high) ? at.y : march.high : ground + OVER;
            double need = Double.NEGATIVE_INFINITY, pace = Double.MAX_VALUE;
            scout(stop, at, now);
            for (double d = -half; d < Math.min(left, 640); d += d < 96 ? 4 : CELL) {
                double top = top(at, dx / left, dz / left, d, half);
                if (Double.isNaN(top)) continue;
                double rise = top + CLEAR - at.y;
                if (d < 48 + 8 * Math.max(0, speed) || rise > 0 && d < (rise / CLIMB * 1.3) * Math.max(4, speed) + half) need = Math.max(need, top + CLEAR);
                // Never nearer to a hillside than it takes to climb over.
                if (rise > 2) pace = Math.min(pace, Math.max(0, d - half - 6) / (rise / CLIMB + 1));
            }
            march.high = Math.max(march.high, need);
            err = err(dx, dz, f);
            if (last) pace = Math.min(pace, 0.5 + 0.14 * left);
            boolean facing = Math.abs(err) < 0.7 || !helm.spins;
            push = speed > pace ? -strong : facing ? strong * march.route.pace() / 5.0 * Math.min(1, 1.5 * (pace - speed)) : 0;
            march.state = pace < 1 || at.y < march.high - 12 && speed < 1 ? March.State.CLIMBING : March.State.WALKING;
            if (Math.abs(at.x - stillX) + Math.abs(at.y - stillY) + Math.abs(at.z - stillZ) > 8 || now - seen > 20) { stillX = at.x; stillY = at.y; stillZ = at.z; still = now; }
            seen = now;
            if (now - still > STUCK) march.state = March.State.BLOCKED;
        } else {
            double[] under = under();
            if (down) {
                // Flat and dry, or it stays up there.
                boolean fit = slides < SLIDES && under != null && under[2] == 0 && under[1] - under[0] <= 3 && at.y > under[1] - 2;
                march.state = fit ? March.State.LANDING : March.State.NO_GROUND;
                if (fit) march.high = under[1] - 1;
            }
            // Down already, or never gone up: no need to burn on.
            stands = under != null && at.y - under[1] < 1 && at.y > under[1] - 2 && v.y > -0.15 && v.y < 0.15 && march.high < at.y + 1 ? stands + 1 : 0;
            if (stands > 8) { stands = 0; helm.off(); march.high = Double.NaN; drop(nav); return true; }
            // A screw that no lever reaches any more never stops. Left alone it would sail on for ever: it circles over the spot instead.
            slides = Math.clamp(slides + (Math.abs(speed) > 1 ? 1 : -1), 0, 2 * SLIDES);
            if (slides >= SLIDES) { err = err(spotX - at.x, spotZ - at.z, f); if (room) march.state = March.State.DRIFTING; }
            if (Math.abs(speed) > 0.5) push = -Math.signum(speed) * strong * Math.min(1, Math.abs(speed) / 3);
        }

        // Screws hang below the balloon and lift the nose. Too much of that and it stands on its tail, where no push takes it anywhere.
        double lean = helm.lean(), soon = lean + (lean - leant) * 4;
        leant = lean;
        push *= Math.clamp((LEAN - Math.max(Math.abs(lean), Math.abs(soon))) / (LEAN / 2), 0, 1);
        double mass = helm.mass(), spin = body.latestAngularVelocity.y;
        double inertia = body.getMassTracker().getInertiaTensor().m11();
        double turn = hover && slides < SLIDES ? -2 * inertia * spin : inertia * (helm.spins ? 1.5 : 0.5) * (Math.clamp(0.5 * err, -0.35, 0.35) - spin);
        boolean burners = now % 20 == 0;
        double rise = Math.clamp(0.22 * (march.high - at.y), down ? -1.2 : -CLIMB, CLIMB), off = rise - v.y, weight = helm.weight();
        double lift = 0;
        if (burners) {
            trim = Math.clamp(trim + 0.02 * off, -0.25, 0.25);
            double want = weight * (1 + trim) + mass * Math.clamp(0.8 * off, -2.5, 2.5);
            // Gas comes and goes slowly: ask for more than is missing.
            lift = helm.balloons() ? Math.max(0, want + 2.5 * (want - helm.aloft())) : want;
        }
        helm.steer(push, turn, lift, speed, burners);
        told = String.format("speed %.1f climb %.1f off %.2f push %.0f turn %.0f", speed, v.y, err, push, turn);
        return save;
    }

    /** How far the nose has to turn. */
    private static double err(double dx, double dz, Vector3d f) { return Math.atan2(dx * f.z - dz * f.x, dx * f.x + dz * f.z); }

    /** The lowest and the highest land right below it, and whether any of that is leaves or water. Null where it isn't known. */
    private double[] under() {
        var box = body.boundingBox();
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE, bad = 0;
        for (int i = 0; i <= 4; i++) for (int j = 0; j <= 4; j++) {
            int x = (int) Math.floor(box.minX() + (box.maxX() - box.minX()) * i / 4), z = (int) Math.floor(box.minZ() + (box.maxZ() - box.minZ()) * j / 4);
            double y = land(x, z);
            if (Double.isNaN(y)) return null;
            var top = level.getBlockState(new BlockPos(x, (int) y - 1, z));
            if (top.is(net.minecraft.tags.BlockTags.LEAVES) || !top.getFluidState().isEmpty()) bad = 1;
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        return new double[]{lo, hi, bad};
    }

    void drop(Navigator nav) { if (ticket) nav.keep(body, false); ticket = false; }

    // ---- the land below

    /** The top of what stands at a place: blocks that are loaded, and otherwise what the 1:1 world knows of its land. */
    private double land(int x, int z) {
        if (level.hasChunk(x >> 4, z >> 4)) {
            if (level.dimensionType().hasCeiling()) return floor(x, z);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            BlockPos on = new BlockPos(x, y - 1, z);
            if (level.isLoaded(on) && !level.getBlockState(on).isAir()) return y;
        }
        return Double.NaN;
    }

    /** Under a roof, as in the Nether, the top of everything says nothing: what counts is the ground below the keel, or the top of what stands in the way of it. */
    private double floor(int x, int z) {
        int keel = (int) Math.floor(body.boundingBox().minY()), least = level.getMinY(), most = level.getMaxY();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, Math.clamp(keel, least, most), z);
        if (!level.isLoaded(at)) return Double.NaN;
        if (empty(at)) {
            while (at.getY() > least && empty(at)) at.move(0, -1, 0);
            return empty(at) ? Double.NaN : at.getY() + 1;
        }
        while (at.getY() < most && !empty(at)) at.move(0, 1, 0);
        return at.getY();
    }
    private boolean empty(BlockPos at) { var s = level.getBlockState(at); return !s.blocksMotion() && s.getFluidState().isEmpty(); }

    private double top(Vector3d at, double ux, double uz, double d, double half) {
        double top = Double.NaN;
        if (d < 200) for (int s = -1; s <= 1; s++) {
            double y = land((int) Math.floor(at.x + ux * d - uz * s * half), (int) Math.floor(at.z + uz * d + ux * s * half));
            if (!Double.isNaN(y) && !(top > y)) top = y;
        }
        if (!Double.isNaN(top) || ahead == null) return top;
        double along = (at.x + ux * d - aheadX) * aheadDx + (at.z + uz * d - aheadZ) * aheadDz;
        int k = (int) Math.round(along / CELL);
        return k < 0 || k >= ahead.length ? Double.NaN : ahead[k];
    }

    private void scout(Route.Stop stop, Vector3d at, long now) {
        if (ask != null && ask.isDone()) { ahead = ask.exceptionally(t -> null).join(); ask = null; }
        if (!ElysiumRoutes.CUBES || ask != null || now - asked < 100 && stop.equals(askedFor)) return;
        Overland.Land far = FarLand.of(level);
        if (far == null) return;
        asked = now;
        askedFor = stop;
        double dx = stop.x() + 0.5 - at.x, dz = stop.z() + 0.5 - at.z, left = Math.hypot(dx, dz), ux = dx / left, uz = dz / left, x = at.x, z = at.z;
        ahead = null;
        aheadX = x;
        aheadZ = z;
        aheadDx = ux;
        aheadDz = uz;
        int cells = (int) Math.min(FAR, left / CELL + 2);
        ask = CompletableFuture.supplyAsync(() -> {
            double[] out = new double[cells];
            for (int k = 0; k < cells; k++) {
                out[k] = Double.NaN;
                for (int s = -1; s <= 1; s++) {
                    Overland.Lie lie = far.at((int) (x + ux * k * CELL - uz * s * CELL), (int) (z + uz * k * CELL + ux * s * CELL));
                    // Trees stand on it that it knows nothing of.
                    if (lie != null && !(out[k] > lie.ground() + lie.deep() + 20)) out[k] = lie.ground() + lie.deep() + 20;
                }
            }
            return out;
        }, Util.backgroundExecutor());
    }

    @Override public String toString() { return String.format("%s %s trim %.2f aloft %.0f %s", told, helm.feel(), trim, helm.aloft(), helm); }
}
