import dev.elysium.routes.*;
import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.*;

/** Mechs on courses side by side, each with something in the way of the line that was drawn. Orders go through a war table, as a player's do. Nobody is near: the mechs must keep their own land loaded. */
public final class Course implements ModInitializer {
    record Case(String name, int legs, int x, int seconds, int[][] stops) { }
    static final int TOP = Integer.getInteger("trial.top", -60), FAR = 100;
    static final List<Case> CASES = java.util.stream.Stream.of(
            new Case("open", 4, 0, 60, new int[][]{{0, 60}, {30, 90}}),
            new Case("wall", 4, 200, 90, new int[][]{{0, 80}}),
            new Case("pocket", 4, 400, 120, new int[][]{{0, 80}}),
            new Case("pond", 4, 600, 90, new int[][]{{0, 90}}),
            new Case("grove", 2, 800, 120, new int[][]{{0, 90}}),
            new Case("inside", 4, 1000, 120, new int[][]{{0, 50}, {0, 100}}),
            new Case("aboard", 4, 1400, 60, new int[][]{{20, 60}}),
            new Case("back", 4, 1200, 90, new int[][]{{0, -60}}),
            new Case("gone", 4, 1600, 120, new int[][]{{0, 90}}), // taken apart on the way
            new Case("lifted", 4, 2200, 120, new int[][]{{0, 90}}), // something carries it up for a while
            new Case("base", 6, 1900, 240, new int[][]{{0, 90}, {70, 150}}))
            .filter(c -> c.name.matches(System.getProperty("trial.only", ".*"))).toList();
    static final int SAVE = Integer.getInteger("trial.save", 0);
    final Map<Case, UUID> mechs = new LinkedHashMap<>();
    final Map<Case, String> ends = new LinkedHashMap<>();
    final Map<Case, double[]> low = new HashMap<>();
    int tick; boolean good = true, lifted; long busy, most, sum;

    static void say(String s) { System.out.println("[trial] " + s); }
    @Override public void onInitialize() {
        ServerTickEvents.START_SERVER_TICK.register(s -> busy = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(Boolean.getBoolean("trial.nether") ? s.getLevel(net.minecraft.world.level.Level.NETHER) : s.overworld()); } catch (Throwable t) { t.printStackTrace(); say("RESULT FAIL " + t); s.halt(false); } });
    }

    static void fill(ServerLevel w, int x0, int y0, int z0, int x1, int y1, int z1, BlockState b) { for (BlockPos p : BlockPos.betweenClosed(x0, TOP + y0, z0, x1, TOP + y1, z1)) w.setBlock(p, b, 2); }

    static void land(ServerLevel w, Case c) {
        BlockState stone = Blocks.STONE.defaultBlockState(), log = Blocks.OAK_LOG.defaultBlockState();
        switch (c.name) {
            case "wall" -> fill(w, c.x - 40, 0, 40, c.x + 14, 8, 41, stone); // the gap is off to one side
            case "pocket" -> { fill(w, c.x - 16, 0, 45, c.x + 16, 8, 46, stone); fill(w, c.x - 16, 0, 18, c.x - 15, 8, 45, stone); fill(w, c.x + 15, 0, 18, c.x + 16, 8, 45, stone); } // walks in and must come out again
            case "pond" -> { for (int dx = -30; dx <= 24; dx++) for (int z = 25; z <= 65; z++) if (java.lang.Math.hypot(dx + 3, (z - 45) * 1.35) < 27) { fill(w, c.x + dx, -12, z, c.x + dx, -1, z, Blocks.WATER.defaultBlockState()); w.setBlock(new BlockPos(c.x + dx, TOP - 13, z), stone, 2); } }
            case "grove" -> { var r = new java.util.Random(5); for (int n = 0; n < 34; n++) { int x = c.x - 32 + r.nextInt(64), z = 18 + r.nextInt(55); fill(w, x, 0, z, x, 6, z, log); fill(w, x - 2, 6, z - 2, x + 2, 8, z + 2, Blocks.OAK_LEAVES.defaultBlockState()); } }
            case "inside" -> fill(w, c.x - 6, 0, 44, c.x + 6, 9, 56, stone); // the first stop is in the middle of a block of stone
            // Hills and single trees under a deck on legs of twenty-four blocks.
            case "base" -> { var r = new java.util.Random(9); for (int dx = -50; dx <= 110; dx++) for (int z = 26; z <= 180; z++) { int h = (int) (4 - 4 * java.lang.Math.cos((z - 26) * 0.11) + 1.5 * java.lang.Math.sin(dx * 0.13)); if (h > 0) fill(w, c.x + dx, 0, z, c.x + dx, h - 1, z, stone); } for (int n = 0; n < 26; n++) { int x = c.x - 45 + r.nextInt(150), z = 32 + r.nextInt(140), y = w.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - TOP; fill(w, x, y, z, x, y + 7, z, log); } }
            default -> { }
        }
    }

    /** A deck to live on, 17 by 27, on six legs of two bones each {@code bone} long. */
    static BlockPos base(ServerLevel w, BlockPos at, int bone) {
        int y = 2 * bone + 2;
        for (int x = -8; x <= 8; x++) for (int z = -13; z <= 13; z++) w.setBlock(at.offset(x, y, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
        for (int s = -1; s <= 1; s += 2) for (int r = -1; r <= 1; r++) {
            BlockPos hip = at.offset(9 * s, y, 11 * r);
            w.setBlock(hip, ElysiumWalkers.JOINT.defaultBlockState(), 2);
            for (int k = 1; k <= bone; k++) { w.setBlock(hip.below(k), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), 2); w.setBlock(hip.below(bone + 1 + k), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), 2); }
            w.setBlock(hip.below(bone + 1), ElysiumWalkers.JOINT.defaultBlockState(), 2);
            w.setBlock(hip.below(y), ElysiumWalkers.FEET[1].defaultBlockState(), 2);
        }
        BlockPos core = at.offset(0, y + 1, 0);
        w.setBlock(core, ElysiumWalkers.CONNECTOR.defaultBlockState().setValue(ConnectorBlock.FACING, Direction.SOUTH), 3);
        return core;
    }

    /** Two players at one table, and a stop put in on the way. */
    static boolean manners(ServerLevel w, WarTableEntity t, UUID mech) {
        Route a = new Route(List.of(new Route.Stop(0, 500), new Route.Stop(0, 900)), false, 3), b = a.add(0, new Route.Stop(0, 200)), stray = new Route(List.of(new Route.Stop(7, 7)), true, 1);
        t.order(w, new OrderPayload(t.getBlockPos(), mech, Route.NONE.mark(), a, true));
        t.order(w, new OrderPayload(t.getBlockPos(), mech, Route.NONE.mark(), stray, true)); // drawn by somebody who hadn't seen the first yet
        boolean kept = Peek.by(t, mech).route().equals(a);
        t.order(w, new OrderPayload(t.getBlockPos(), mech, a.mark(), b, true));
        boolean first = Peek.by(t, mech).route().equals(b) && Peek.by(t, mech).next() == 0;
        t.order(w, new OrderPayload(t.getBlockPos(), mech, b.mark(), Route.NONE, false));
        boolean clear = Peek.by(t, mech).route().stops().isEmpty() && Peek.by(t, mech).doing() == March.State.HALTED;
        say((kept && first && clear ? "ok   " : "FAIL ") + "nobody's stops are overwritten " + kept + ", one put in before the next comes first " + first + ", cleared " + clear);
        return kept && first && clear;
    }

    void run(ServerLevel w) {
        tick++;
        var all = SubLevelContainer.getContainer(w);
        if (tick == 2) w.getServer().tickRateManager().requestGameToSprint(6000);
        if (SAVE == 2 && tick == 1) for (Case c : CASES) mechs.put(c, null);
        if (SAVE != 2 && tick == 1) for (Case c : CASES) for (int cx = (c.x - 48) >> 4; cx <= (c.x + 48) >> 4; cx++) for (int cz = -2; cz <= 7; cz++) w.setChunkForced(cx, cz, true);
        // In the Nether: a hall cut out of the rock, the roof of the world far above.
        if (Boolean.getBoolean("trial.nether") && tick == 15) for (Case c : CASES) for (BlockPos p : BlockPos.betweenClosed(c.x - 30, TOP - 2, -30, c.x + 45, TOP + 24, 110)) w.setBlock(p, p.getY() < TOP ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        if (SAVE != 2 && tick == 20) for (Case c : CASES) {
            land(w, c);
            BlockPos core = c.name.equals("base") ? base(w, new BlockPos(c.x, TOP, 2), 11) : Trial.build(w, new BlockPos(c.x, TOP, 2), c.legs);
            UUID name = ((ConnectorEntity) w.getBlockEntity(core)).name();
            if (c.name.equals("aboard")) w.setBlock(core.offset(0, 1, 1), ElysiumRoutes.TABLE.defaultBlockState(), 3);
            say(c.name + ": " + Trial.use(w, core));
            mechs.put(c, name);
            w.setBlock(new BlockPos(c.x - 12, TOP, 2), ElysiumRoutes.TABLE.defaultBlockState(), 3);
        }
        // From here on nothing but the mechs holds the land.
        if (SAVE != 2 && tick == 75) for (Case c : CASES) {
            BlockPos at = new BlockPos(c.x - 12, TOP, 2);
            if (c.name.equals("aboard")) for (ServerSubLevel s : all.getAllSubLevels()) { BlockPos k = s.getPlot().getCenterBlock(); if (k != null && w.getBlockEntity(k.offset(0, 1, 1)) instanceof WarTableEntity own) { at = own.getBlockPos(); own.gather(w); var place = WarTableEntity.place(w, at); say("aboard: the table is at " + place); good &= java.lang.Math.abs(place.x - c.x) < 5; } }
            WarTableEntity table = (WarTableEntity) w.getBlockEntity(at);
            Piece p = table.pieces().stream().filter(q -> q.id().equals(mechs.get(c))).findFirst().orElse(null);
            if (c.name.equals("aboard")) { if (at.getX() == c.x - 12) { say("FAIL no table aboard"); good = false; } ((WarTableEntity) w.getBlockEntity(new BlockPos(c.x - 12, TOP, 2))).follow(mechs.get(c)); }
            if (p == null) { say("FAIL " + c.name + ": the table does not see its mech, " + table.pieces()); good = false; continue; }
            List<Route.Stop> stops = new ArrayList<>();
            for (int[] s : c.stops) stops.add(new Route.Stop(c.x + s[0], s[1]));
            if (c.name.equals("open")) good &= manners(w, table, p.id());
            table.order(w, new OrderPayload(at, p.id(), Peek.by(table, p.id()).route().mark(), new Route(stops, false, 3), true));
        }
        if (SAVE != 2 && tick == 80) for (Case c : CASES) for (int cx = (c.x - 48) >> 4; cx <= (c.x + 48) >> 4; cx++) for (int cz = -2; cz <= 7; cz++) w.setChunkForced(cx, cz, false);
        if (tick > 85) { long took = System.nanoTime() - busy; most = java.lang.Math.max(most, took); sum += took; }
        if (tick > 85) for (Case c : CASES) {
            if (ends.containsKey(c)) continue;
            March.State state = Peek.state(w, c, mechs);
            double[] at = Peek.at(w, c, mechs, all);
            if (at != null) { double[] l = low.computeIfAbsent(c, k -> new double[]{1e9}); l[0] = java.lang.Math.min(l[0], at[1] - TOP); }
            if (Boolean.getBoolean("trial.talk") && tick % 60 == 0) say(String.format("%-7s t=%d %s %s", c.name, tick / 20, state, at == null ? "gone" : String.format("x=%.0f y=%.1f z=%.0f", at[0] - c.x, at[1] - TOP, at[2])));
            if (c.name.equals("gone")) {
                if (tick == 260) for (ServerSubLevel s : all.getAllSubLevels()) { BlockPos k = s.getPlot().getCenterBlock(); if (k != null && w.getBlockEntity(k) instanceof ConnectorEntity e && e.name().equals(mechs.get(c))) { say("gone: " + Trial.use(w, k)); break; } }
                if (state == March.State.LOST || tick > 85 + c.seconds * 20) { ends.put(c, state + ""); good &= state == March.State.LOST; say((state == March.State.LOST ? "ok   " : "FAIL ") + "gone    " + state + " after " + tick / 20 + " s"); }
                continue;
            }
            if (c.name.equals("lifted")) {
                if (tick > 260 && tick < 420) for (ServerSubLevel s : all.getAllSubLevels()) { BlockPos k = s.getPlot().getCenterBlock(); if (k != null && w.getBlockEntity(k) instanceof ConnectorEntity e && e.name().equals(mechs.get(c))) { var hand = dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(s); hand.addLinearAndAngularVelocity(new org.joml.Vector3d(0, (tick < 340 ? 8 : -6) - hand.getLinearVelocity(new org.joml.Vector3d()).y, 0), new org.joml.Vector3d()); } }
                if (state == March.State.LIFTED) lifted = true;
                if (state == March.State.ARRIVED) { good &= lifted; say((lifted ? "ok   " : "FAIL ") + "lifted  the table said that its feet were off the ground: " + lifted); }
            }
            int[] last = c.stops[c.stops.length - 1];
            if (state == March.State.ARRIVED || tick > 85 + c.seconds * 20) {
                boolean ok = state == March.State.ARRIVED && at != null && java.lang.Math.hypot(at[0] - c.x - last[0], at[2] - last[1]) < (c.name.equals("base") ? 45 : 14) && low.get(c)[0] > 1;
                good &= ok;
                ends.put(c, state + "");
                say((ok ? "ok   " : "FAIL ") + String.format("%-7s %s after %d s at %s, lowest %.1f", c.name, state, tick / 20 - 2, at == null ? "nowhere" : String.format("%.0f, %.0f", at[0] - c.x, at[2]), low.containsKey(c) ? low.get(c)[0] : -99));
            }
        }
        if (SAVE == 1 && tick == 320) { say("stopping on the way"); say("RESULT PASS"); w.getServer().halt(false); }
        if (ends.size() == CASES.size()) { say(String.format("a tick took %.1f ms, at most %.1f", sum / 1e6 / (tick - 85), most / 1e6)); say("RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false); }
    }
}

/** Looks at the orders the way a table does. */
final class Peek {
    static Piece by(WarTableEntity t, UUID id) { return t.pieces().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow(); }
    static Piece piece(ServerLevel w, Course.Case c) {
        w.getChunk((c.x() - 12) >> 4, 0);
        WarTableEntity t = (WarTableEntity) w.getBlockEntity(new BlockPos(c.x() - 12, Course.TOP, 2));
        if (w.getGameTime() % 20 != 7) Looker.look(t, w);
        return t.pieces().isEmpty() ? null : t.pieces().getFirst();
    }
    static March.State state(ServerLevel w, Course.Case c, Map<Course.Case, UUID> m) { Piece p = piece(w, c); return p == null ? March.State.HALTED : p.doing(); }
    static double[] at(ServerLevel w, Course.Case c, Map<Course.Case, UUID> m, ServerSubLevelContainer all) {
        Piece p = piece(w, c);
        if (p == null) return null;
        for (ServerSubLevel s : all.getAllSubLevels()) if (s.getPlot().getCenterBlock() != null && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e && e.name().equals(p.id())) { var q = s.logicalPose().position(); return new double[]{q.x, q.y, q.z}; }
        return null;
    }
}
final class Looker { static void look(WarTableEntity t, ServerLevel w) { t.gather(w); } }
