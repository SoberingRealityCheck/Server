import dev.elysium.walkers.*;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.api.sublevel.*;
import java.util.*;
import java.util.function.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import org.joml.*;

/** Builds walkers, drives them by the redstone on their connectors, and says how far and how steadily they went. */
public final class Trial implements ModInitializer {
    record Case(String name, int legs, int x, String land, double least) { }
    static final List<Case> CASES = java.util.stream.Stream.of(new Case("biped", 2, 0, "flat", 25), new Case("quad", 4, 60, "flat", 25), new Case("hexapod", 6, 120, "flat", 25),
            new Case("biped hills", 2, 180, "hills", 20), new Case("quad hills", 4, 240, "hills", 20), new Case("quad stairs", 4, 300, "stairs", 15), new Case("biped cliff", 2, 360, "cliff", 5), new Case("biped steep", 2, 960, "steep", 15), new Case("quad steep", 4, 1020, "steep", 12), new Case("quad turns", 4, 420, "turn", -14),
            new Case("biped rough", 2, 480, "rough", 20), new Case("quad rough", 4, 540, "rough", 20), new Case("biped downs", 2, 600, "downs", 20), new Case("quad downs", 4, 660, "downs", 20), new Case("biped tipped", 2, 720, "flat", 12), new Case("quad tipped", 4, 780, "hills", 12))
            .filter(c -> c.name.matches(System.getProperty("trial.only", ".*"))).toList();
    static final int TOP = -60;
    int tick; boolean good = true;
    final Map<Case, UUID> walkers = new LinkedHashMap<>();
    final Map<Case, double[]> stats = new HashMap<>();
    long busy;

    @Override public void onInitialize() {
        ServerTickEvents.START_SERVER_TICK.register(s -> busy = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); say("RESULT FAIL " + t); s.halt(false); } });
    }
    static String c0(Map.Entry<Case, UUID> e) { return CASES.size() > 1 ? e.getKey().name + " " : ""; }
    static void say(String s) { System.out.println("[trial] " + s); }

    static int land(Case c, int dx, int z) {
        return switch (c.land) {
            case "hills" -> z < 8 ? 0 : (int) java.lang.Math.round(1.6 + 1.6 * java.lang.Math.sin((z - 8) * 0.35 - 1.57) + 0.8 * java.lang.Math.sin(dx * 0.8 + z * 0.2));
            case "rough" -> z < 8 ? 0 : new java.util.Random((dx + 40) / 3 * 7919L + z / 3 * 104729L).nextInt(3); // three-wide lumps, up to two high
            case "downs" -> z < 8 ? 0 : (int) java.lang.Math.round(3 - 3 * java.lang.Math.cos((z - 8) * 0.2) + java.lang.Math.sin(dx * 0.5 + z * 0.9));
            case "stairs" -> z < 8 ? 0 : java.lang.Math.min(12, (z - 6) / 2);
            case "steep" -> 18 - java.lang.Math.clamp((int) ((z - 8) * 1.1), 0, 18); // down, a block or two at a time
            case "cliff" -> z < 16 ? 0 : -3; // dug twelve deep, and too wide to go round
            default -> 0;
        };
    }

    /** With trial.save=1 the server stops in mid-stride; with trial.save=2 it starts again and the same walkers must carry on. */
    static final int SAVE = Integer.getInteger("trial.save", 0);
    final Map<Case, Double> from = new HashMap<>();

    void resume(ServerLevel w) {
        ServerSubLevelContainer all = SubLevelContainer.getContainer(w);
        if (tick == 2) w.getServer().tickRateManager().requestGameToSprint(500);
        for (ServerSubLevel s : all.getAllSubLevels()) if (s.getPlot().getCenterBlock() != null && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity)
            for (Case c : CASES) if (java.lang.Math.abs(s.logicalPose().position().x - c.x) < 30 && walkers.putIfAbsent(c, s.getUniqueId()) == null) { from.put(c, s.logicalPose().position().z); stats.put(c, new double[1]); }
        for (var e : walkers.entrySet()) if (all.getSubLevel(e.getValue()) instanceof ServerSubLevel s) {
            Vector3d up = s.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
            stats.get(e.getKey())[0] = java.lang.Math.max(stats.get(e.getKey())[0], java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.min(1, up.y))));
        }
        if (Boolean.getBoolean("trial.feet") && tick % 3 == 0) for (var e : walkers.entrySet()) if (all.getSubLevel(e.getValue()) instanceof ServerSubLevel s && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity k && k.gait() != null) say(tick + " " + c0(e) + String.format("y=%.1f z=%.1f nose=%.0f", s.logicalPose().position().y - TOP, s.logicalPose().position().z, java.lang.Math.toDegrees(java.lang.Math.asin(s.logicalPose().orientation().transform(new Vector3d(0, 0, 1)).y))) + k.gait().say(s.logicalPose().position()));
        if (tick == 100) lines(w, "after the restart", true);
        if (tick == 160) for (Case c : CASES) {
            ServerSubLevel s = walkers.containsKey(c) ? (ServerSubLevel) all.getSubLevel(walkers.get(c)) : null;
            if (s == null) { good = false; say("FAIL " + c.name + " is gone"); continue; }
            double went = s.logicalPose().position().z - from.get(c);
            boolean ok = (stats.get(c)[0] < 40 || c.name.endsWith("tipped")) && (c.land.equals("cliff") ? from.get(c) + went < 20 : went > 5 || c.least <= 5);
            good &= ok;
            say((ok ? "ok   " : "FAIL ") + String.format("%-12s after the restart from z=%.1f went %.1f, most tilt %.0f", c.name, from.get(c), went, stats.get(c)[0]));
            say(c.name + ": " + use(w, s.getPlot().getCenterBlock()));
        }
        if (tick == 180) {
            say("moving parts left after taking apart: " + all.getAllSubLevels().size());
            say("RESULT " + (good && all.getAllSubLevels().isEmpty() ? "PASS" : "FAIL"));
            w.getServer().halt(false);
        }
    }

    void run(ServerLevel w) {
        tick++;
        if (SAVE == 2) { resume(w); return; }
        if (SAVE == 1 && tick == 150) { say("stopping in mid-stride with " + SubLevelContainer.getContainer(w).getAllSubLevels().size() + " moving parts"); say("RESULT PASS"); w.getServer().halt(false); return; }
        if (tick == 2) w.getServer().tickRateManager().requestGameToSprint(500);
        if (tick == 1) for (Case c : CASES) for (int cx = (c.x - 12) >> 4; cx <= (c.x + 12) >> 4; cx++) for (int cz = -2; cz <= 6; cz++) w.setChunkForced(cx, cz, true);
        if (tick == 20) for (Case c : CASES) {
            int wide = c.land.equals("cliff") ? 29 : 9;
            for (int dx = -wide; dx <= wide; dx++) for (int z = 0; z < 90; z++) {
                int h = land(c, dx, z);
                for (int y = 0; y < h; y++) w.setBlock(new BlockPos(c.x + dx, TOP + y, z), Blocks.STONE.defaultBlockState(), 2);
                if (h < 0) for (int y = -1; y >= -12; y--) w.setBlock(new BlockPos(c.x + dx, TOP + y, z), Blocks.AIR.defaultBlockState(), 2);
            }
            BlockPos core = build(w, new BlockPos(c.x, TOP + land(c, 0, 2), 2), c.legs);
            if (c.name.equals("hexapod")) wire(w, new BlockPos(c.x, TOP, 2));
            say(c.name + ": " + use(w, core));
            ServerSubLevelContainer all = SubLevelContainer.getContainer(w);
            for (ServerSubLevel s : all.getAllSubLevels()) if (!walkers.containsValue(s.getUniqueId()) && s.getPlot().getCenterBlock() != null && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity) walkers.put(c, s.getUniqueId());
            stats.put(c, new double[]{0, 0, 0, 1e9});
        }
        if (tick > 20) for (var e : walkers.entrySet()) {
            ServerSubLevel s = (ServerSubLevel) SubLevelContainer.getContainer(w).getSubLevel(e.getValue());
            if (s == null) continue;
            BlockPos core = s.getPlot().getCenterBlock();
            if (tick == 30 && e.getKey().name.endsWith("tipped")) ((ConnectorEntity) w.getBlockEntity(core)).gait().trip(2);
            if (tick >= 30 && tick < 55 && e.getKey().name.endsWith("tipped")) dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle.of(s).addLinearAndAngularVelocity(new Vector3d(0, tick == 30 ? 7 : 0, 0), new Vector3d(1, 0, tick < 40 ? 9 : 4));
            if (tick == (e.getKey().name.endsWith("tipped") ? 130 : 60)) {
                w.setBlockAndUpdate(core.north(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                if (e.getKey().land.equals("turn")) w.setBlockAndUpdate(core.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            }
            Vector3d p = s.logicalPose().position(), up = s.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
            double[] st = stats.get(e.getKey());
            st[0] = p.z; st[1] = java.lang.Math.max(st[1], java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.min(1, up.y)))); st[2] = java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.min(1, up.y))); st[3] = java.lang.Math.min(st[3], p.y);
            if (tick % 40 == 0 && tick <= 300 && Boolean.getBoolean("trial.talk")) {
                Gait g = ((ConnectorEntity) w.getBlockEntity(core)).gait();
                say(String.format("%-12s t=%d x=%.1f y=%.2f z=%.1f tilt=%.0f yaw=%.0f feet=%d speed=%.1f", e.getKey().name, tick, p.x - e.getKey().x, p.y - TOP, p.z, java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.min(1, up.y))), g == null ? 0 : java.lang.Math.toDegrees(g.yaw()), g == null ? -1 : g.planted(), s.latestLinearVelocity.length()));
            }
            if (Boolean.getBoolean("trial.feet") && (tick > 26 && tick < 60 || tick > 125 && tick < 190) && tick % 4 == 0) say(tick + ((ConnectorEntity) w.getBlockEntity(core)).gait().say(p));
            if (Boolean.getBoolean("trial.close") && tick >= 60 && tick < 360 && tick % 2 == 0) {
                Vector3d f = s.logicalPose().orientation().transform(new Vector3d(0, 0, 1)), l = s.logicalPose().orientation().transform(new Vector3d(1, 0, 0)), v = s.latestLinearVelocity, o = s.latestAngularVelocity;
                say(c0(e) + String.format("t=%d z=%.1f y=%.2f nose=%.0f left=%.0f v=%.1f,%.1f,%.1f spin=%.1f,%.1f,%.1f feet=%d", tick, p.z, p.y - TOP, java.lang.Math.toDegrees(java.lang.Math.asin(f.y)), java.lang.Math.toDegrees(java.lang.Math.asin(l.y)), v.x, v.y, v.z, o.x, o.y, o.z, ((ConnectorEntity) w.getBlockEntity(core)).gait().planted()) + ((ConnectorEntity) w.getBlockEntity(core)).gait().say(s.logicalPose().position()));
            }
            if (tick == 300) w.setBlockAndUpdate(core.north(), Blocks.AIR.defaultBlockState());
            if (tick == 300 && e.getKey().land.equals("turn")) w.setBlockAndUpdate(core.west(), Blocks.AIR.defaultBlockState());
        }
        if (tick == 299) lines(w, "while walking", true);
        if (tick == 375) { lines(w, "taken apart", true); cut(w); }
        if (tick == 385) lines(w, "switched off", false);
        if (tick == 200) say(String.format("one tick with %d walkers: %.1f ms", walkers.size(), (System.nanoTime() - busy) / 1e6));
        if (tick == 360) for (var e : walkers.entrySet()) {
            Case c = e.getKey(); double[] st = stats.get(c);
            boolean ok = st[0] - 2 >= c.least && (c.name.endsWith("tipped") ? st[1] > 60 && st[2] < 30 : st[1] < 40) && st[3] > TOP - 1 && !(c.land.equals("cliff") && st[0] > 20);
            good &= ok;
            say((ok ? "ok   " : "FAIL ") + String.format("%-12s went %.1f, most tilt %.0f, lowest %.1f", c.name, st[0] - 2, st[1], st[3] - TOP));
            ServerSubLevel s = (ServerSubLevel) SubLevelContainer.getContainer(w).getSubLevel(e.getValue());
            if (s != null) say(c.name + ": " + use(w, s.getPlot().getCenterBlock()));
        }
        if (tick == 390) {
            int left = SubLevelContainer.getContainer(w).getAllSubLevels().size();
            say("moving parts left after taking apart: " + left);
            say("RESULT " + (good && walkers.size() == CASES.size() && left == 0 ? "PASS" : "FAIL"));
            w.getServer().halt(false);
        }
    }

    /** A redstone block on the hull, a corded line to one shin and an amethyst one to a foot, each lighting a lamp. */
    static void wire(ServerLevel w, BlockPos at) {
        BlockPos hub = at.offset(0, 7, -3), hip = at.offset(2, 5, 5);
        w.setBlock(hub, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        BlockPos[][] lines = {{hub.west(), hip.below().east(), hip.below(2).east()}, {hub.east(), hip.below(4).east(), hip.below(4).east(2)}};
        for (int i = 0; i < 2; i++) {
            BlockState end = (i == 0 ? ElysiumWalkers.WIRE_MOUNT : ElysiumWalkers.AMETHYST_LINK).defaultBlockState();
            w.setBlock(lines[i][0], end, 3); w.setBlock(lines[i][1], end.setValue(LinkBlock.FACING, Direction.EAST), 3); w.setBlock(lines[i][2], Blocks.REDSTONE_LAMP.defaultBlockState(), 3);
            ((LinkEntity) w.getBlockEntity(lines[i][1])).join((LinkEntity) w.getBlockEntity(lines[i][0]));
        }
    }
    /** Both lines and their lamps must be {@code on}. */
    void lines(ServerLevel w, String when, boolean on) {
        if (CASES.stream().noneMatch(c -> c.name.equals("hexapod"))) return;
        int right = 0;
        for (LinkEntity e : LinkEntity.all(w)) if (e.joined()) {
            boolean lamp = false;
            for (Direction d : Direction.values()) { BlockState s = w.getBlockState(e.getBlockPos().relative(d)); if (s.is(Blocks.REDSTONE_LAMP) && s.getValue(RedstoneLampBlock.LIT)) lamp = true; }
            if (lamp != on || e.gives() != (on ? 15 : 0)) say("  same " + (w.getBlockEntity(e.getBlockPos()) == e) + " src same " + (e.source() != null && w.getBlockEntity(e.source().getBlockPos()) == e.source()) + " removed " + e.isRemoved() + " powered " + (e.source() != null ? e.source().getBlockState() : "") + " ticks " + w.shouldTickBlocksAt(e.getBlockPos()) + " end at " + e.getBlockPos() + " gives " + e.gives() + ", lamp " + lamp + ", from " + (e.source() == null ? null : e.source().getBlockPos() + " hears " + w.getBestNeighborSignal(e.source().getBlockPos())) + " " + e.getBlockState());
            if (lamp == on && e.gives() == (on ? 15 : 0)) right++;
        }
        good &= right == 2;
        say((right == 2 ? "ok   " : "FAIL ") + "lines " + when + ": " + right + " of 2 right, " + LinkEntity.all(w).size() + " ends");
    }
    static void cut(ServerLevel w) {
        for (LinkEntity e : LinkEntity.all(w)) if (!e.joined()) for (Direction d : Direction.values()) if (w.getBlockState(e.getBlockPos().relative(d)).is(Blocks.REDSTONE_BLOCK)) { w.setBlockAndUpdate(e.getBlockPos().relative(d), Blocks.AIR.defaultBlockState()); return; }
    }

    public static String use(ServerLevel w, BlockPos core) {
        ConnectorEntity e = (ConnectorEntity) w.getBlockEntity(core);
        try {
            var m = ConnectorEntity.class.getDeclaredMethod(e.walking() ? "takeApart" : "putTogether", ServerLevel.class);
            m.setAccessible(true);
            return (String) m.invoke(e, w);
        } catch (ReflectiveOperationException x) { throw new RuntimeException(x.getCause() == null ? x : x.getCause()); }
    }

    /** A walker facing south, standing on y = at.y. Two legs straight and human, four or six with hips at the sides. */
    public static BlockPos build(ServerLevel w, BlockPos at, int legs) {
        BlockState steel = Blocks.IRON_BLOCK.defaultBlockState(), wood = Blocks.SPRUCE_PLANKS.defaultBlockState(), log = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        int rows = legs / 2, half = rows == 1 ? 1 : rows * 2 - 1, y = 5;
        for (int x = -1; x <= 1; x++) for (int z = -half; z <= half; z++) for (int h = 0; h < 2; h++) w.setBlock(at.offset(x, y + h, z), h == 0 ? wood : steel, 3);
        BlockPos core = at.offset(0, y + 1, 0);
        w.setBlock(core, ElysiumWalkers.CONNECTOR.defaultBlockState().setValue(ConnectorBlock.FACING, Direction.SOUTH), 3);
        w.setBlock(core.north(), Blocks.AIR.defaultBlockState(), 3); w.setBlock(core.west(), Blocks.AIR.defaultBlockState(), 3);
        w.setBlock(at.offset(0, y + 2, half), ElysiumWalkers.CONTROLS.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH), 3);
        for (int r = 0; r < rows; r++) for (int s = -2; s <= 2; s += 4) {
            BlockPos hip = at.offset(s, y, rows == 1 ? 0 : (int) java.lang.Math.round(-half + r * (2.0 * half / (rows - 1))));
            w.setBlock(hip, ElysiumWalkers.JOINT.defaultBlockState(), 3);
            w.setBlock(hip.below(), log, 3);
            w.setBlock(hip.below(2), log, 3);
            w.setBlock(hip.below(3), ElysiumWalkers.JOINT.defaultBlockState(), 3);
            w.setBlock(hip.below(4), log, 3);
            w.setBlock(hip.below(5), ElysiumWalkers.FEET[1].defaultBlockState(), 3);
        }
        return core;
    }
}
