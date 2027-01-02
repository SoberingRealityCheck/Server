package dev.elysium.earthtest;

import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.*;

/** A walking base, left to walk one way over real land. */
public final class LandTrial extends SurvivalTest implements PreLaunchEntrypoint {
    @Override public void onPreLaunch() { System.setProperty("walkers.boot", System.getProperty("earthtest")); System.clearProperty("earthtest"); }
    @Override public void onInitialize() { start(this::first); }
    static final int LEG = Integer.getInteger("base.leg", 12), ROWS = Integer.getInteger("base.rows", 3), WIDE = Integer.getInteger("base.wide", 6), HALF = Integer.getInteger("base.half", ROWS * 3);
    UUID id; final Set<UUID> seen = new HashSet<>();
    ServerSubLevel body() { return (ServerSubLevel) SubLevelContainer.getContainer(level()).getSubLevel(id); }

    private BlockPos build(BlockPos at) {
        var w = level(); int half = HALF, n = 0;
        BlockState plank = Blocks.SPRUCE_PLANKS.defaultBlockState(), log = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), joint = ElysiumWalkers.JOINT.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (int y = 0; y <= LEG + 8; y++) for (int x = -WIDE - 2; x <= WIDE + 2; x++) for (int z = -half - 2; z <= half + 2; z++) w.setBlock(at.offset(x, y, z), air, 2);
        for (int x = -5; x <= 5; x++) for (int z = -half; z <= half; z++) { w.setBlock(at.offset(x, LEG, z), plank, 2); n++; }
        // a house on deck
        for (int x = -3; x <= 3; x++) for (int z = -half + 1; z <= 1; z++) for (int y = 1; y <= 4; y++) if (y == 4 || java.lang.Math.abs(x) == 3 || z == 1 || z == -half + 1) { w.setBlock(at.offset(x, LEG + y, z), y == 4 ? Blocks.SPRUCE_PLANKS.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState(), 2); n++; }
        for (int r = 0; r < ROWS; r++) for (int s = -WIDE; s <= WIDE; s += 2 * WIDE) { int z = -half + 1 + r * (2 * half - 2) / (ROWS - 1); for (int b = 6; b < WIDE; b++) { w.setBlock(at.offset(s > 0 ? b : -b, LEG, z), log, 2); n++; }
            for (int y = 1; y <= LEG; y++) w.setBlock(at.offset(s, y, z), y == LEG || y == LEG / 2 ? joint : log, 2); w.setBlock(at.offset(s, 0, z), ElysiumWalkers.FEET[2].defaultBlockState(), 2); n += LEG + 1; }
        BlockPos core = at.offset(0, LEG + 1, half - 1);
        w.setBlock(core, ElysiumWalkers.CONNECTOR.defaultBlockState().setValue(ConnectorBlock.FACING, Direction.SOUTH), 3);
        log("     base of " + n + " blocks, " + ROWS * 2 + " legs of " + LEG);
        return core;
    }

    private double yawOf() { Vector3d f = body().logicalPose().orientation().transform(new Vector3d(0, 0, 1)); return java.lang.Math.atan2(f.x, f.z); }
    private String sense() { try { return (String) Gait.class.getMethod("sense").invoke(gait()); } catch (ReflectiveOperationException e) { return ""; } }
    /** Which blocks of it touch which blocks of the land. */
    private String touch() {
        var w = level(); java.util.Map<String, Integer> n = new java.util.TreeMap<>(); Vector3dc me = body().logicalPose().position(); Vector3d fore = body().logicalPose().orientation().transform(new Vector3d(0, 0, 1)), side = body().logicalPose().orientation().transform(new Vector3d(1, 0, 0));
        try { var m = ConnectorEntity.class.getDeclaredMethod("blocks", net.minecraft.server.level.ServerLevel.class, ServerSubLevel.class); m.setAccessible(true);
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) { if (s.logicalPose().position().distance(me) > 30) continue;
                for (BlockPos b : (List<BlockPos>) m.invoke(null, w, s)) { var kind = w.getBlockState(b); if (kind.getBlock() instanceof FootBlock) continue;
                    Vector3d p = s.logicalPose().transformPosition(new Vector3d(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5), new Vector3d());
                    for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(p.x - 0.75, p.y - 0.6, p.z - 0.75), BlockPos.containing(p.x + 0.75, p.y + 0.6, p.z + 0.75))) { var t = w.getBlockState(q); if (t.isAir() || t.is(net.minecraft.tags.BlockTags.LEAVES) || t.getCollisionShape(w, q).isEmpty()) continue;
                        Vector3d r = new Vector3d(p).sub(me); n.merge((s == body() ? "hull" : "leg") + String.format("(%.0f,%.0f,%.0f)", r.dot(side), r.y, r.dot(fore)) + "x" + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(t.getBlock()).getPath(), 1, Integer::sum); } } }
        } catch (ReflectiveOperationException e) { return e.toString(); }
        return " TOUCH " + n.keySet().stream().limit(9).toList();
    }
    private String last = "";
    private int high;
    private boolean soil(BlockPos b) { var t = level().getBlockState(b); return t.isAir() || t.canBeReplaced() || t.is(net.minecraft.tags.BlockTags.LEAVES) || t.is(net.minecraft.tags.BlockTags.LOGS) || t.getCollisionShape(level(), b).isEmpty(); }
    private double told() { return gait().yaw(); }
    private int wood(Vector3d from, double way) {
        Set<BlockPos> done = new HashSet<>(); int n = 0;
        for (double d = 0; d < 70; d += 1) for (int a = -12; a <= 12; a++) { int x = (int) java.lang.Math.floor(from.x + java.lang.Math.sin(way) * d + java.lang.Math.cos(way) * a), z = (int) java.lang.Math.floor(from.z + java.lang.Math.cos(way) * d - java.lang.Math.sin(way) * a); if (!done.add(new BlockPos(x, 0, z))) continue;
            for (int y = (int) from.y - 30; y < from.y + 30; y++) { var t = level().getBlockState(new BlockPos(x, y, z)); if (t.is(net.minecraft.tags.BlockTags.LEAVES) || t.is(net.minecraft.tags.BlockTags.LOGS)) n++; } }
        return n;
    }
    private void walk(String when, double way, int seconds) {
        // first it turns to where it should go
        for (int i = 0; i < 300; i++) { double off = on(() -> java.lang.Math.IEEEremainder(way - yawOf(), 2 * java.lang.Math.PI)); if (java.lang.Math.abs(off) < 0.06) break; on(() -> { gait().steer(new Gait.Drive(0, java.lang.Math.clamp(off * 2, -1, 1), false, false, new PilotPayload(3, false, false, false, 0, 0, 0, new Vector3f(), 0))); return null; }); ticks(2); }
        Vector3d from = on(() -> new Vector3d(body().logicalPose().position())), last = new Vector3d(from); int tilt = 0, still = 0; worst = 0;
        int before = on(() -> wood(from, way)); double dx = java.lang.Math.sin(way), dz = java.lang.Math.cos(way);
        for (int i = 0; i < seconds * 2; i++) {
            on(() -> { gait().steer(new Gait.Drive(1, 0, false, false, new PilotPayload(3, false, false, false, 0, 0, 0, new Vector3f(), 0))); return null; });
            ticks(10);
            Vector3d p = on(() -> new Vector3d(body().logicalPose().position()));
            tilt = java.lang.Math.max(tilt, on(() -> (int) java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.min(1, body().logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y)))));
            if (i % 8 == 7) run(String.format("tp @s %.1f %.1f %.1f", p.x, p.y + 25, p.z));
            if (i % 2 == 1) { if (java.lang.Math.hypot(p.x - last.x, p.z - last.z) < 0.4) still++; last.set(p); }
            if (Boolean.getBoolean("base.talk") && i % 4 == 3) log("     T " + on(() -> String.format("%.1f %.1f %.1f", p.x - from.x, p.y - from.y, p.z - from.z) + gait().say(p) + sense() + touch()));
        }
        int after = on(() -> wood(from, way));
        log(String.format("RESULT %s: %.0f along, %.0f aside, most tilt %d, stood %d s, trees lost %d of %d blocks, longest tick %d ms", when, (last.x - from.x) * dx + (last.z - from.z) * dz, (last.x - from.x) * dz - (last.z - from.z) * dx, tilt, still, before - after, before, worst));
        ticks(10);
    }
    private BlockPos small(BlockPos at, String kind) {
        var w = level();
        for (int y = 0; y <= 12; y++) for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) w.setBlock(at.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        if (!kind.equals("quad")) return Zoo.build(w, at, kind, 3);
        for (int x = -1; x <= 1; x++) for (int z = -2; z <= 2; z++) w.setBlock(at.offset(x, 6, z), Zoo.PLANK, 3);
        for (int x = -2; x <= 2; x += 4) for (int z = -2; z <= 2; z += 4) { for (int y = 1; y <= 6; y++) w.setBlock(at.offset(x, y, z), y == 3 || y == 6 ? Zoo.JOINT : Zoo.LOG, 3); w.setBlock(at.offset(x, 0, z), ElysiumWalkers.FEET[2].defaultBlockState(), 3); }
        BlockPos core = at.offset(0, 7, 0); w.setBlock(core, ElysiumWalkers.CONNECTOR.defaultBlockState().setValue(ConnectorBlock.FACING, Direction.SOUTH), 3); return core;
    }

    /** Trees inside the boxes around the hull and around each part of its legs. */
    private String touching() {
        Vector3d me = new Vector3d(body().logicalPose().position()); int hullLogs = 0, hullLeaves = 0, legLogs = 0, legLeaves = 0;
        for (ServerSubLevel s : SubLevelContainer.getContainer(level()).getAllSubLevels()) {
            if (s.logicalPose().position().distance(me) > LEG + 25) continue;
            var b = s.boundingBox(); boolean hull = s == body();
            for (BlockPos p : BlockPos.betweenClosed((int) java.lang.Math.floor(b.minX() - 0.3), (int) java.lang.Math.floor(b.minY()), (int) java.lang.Math.floor(b.minZ() - 0.3), (int) java.lang.Math.floor(b.maxX() + 0.3), (int) java.lang.Math.floor(b.maxY()), (int) java.lang.Math.floor(b.maxZ() + 0.3))) {
                var t = level().getBlockState(p);
                if (t.is(net.minecraft.tags.BlockTags.LOGS)) { if (hull) hullLogs++; else legLogs++; } else if (t.is(net.minecraft.tags.BlockTags.LEAVES)) { if (hull) hullLeaves++; else legLeaves++; }
            }
        }
        return "hull " + hullLogs + " logs " + hullLeaves + " leaves, legs " + legLogs + " logs " + legLeaves + " leaves";
    }
    private Gait gait() { return ((ConnectorEntity) level().getBlockEntity(body().getPlot().getCenterBlock())).gait(); }

    private void first() {
        section("walk", () -> {
            player = join("Pilot");
            run("gamemode creative"); run("difficulty peaceful"); run("gamemode spectator");
            ticks(20);
            for (String site : System.getProperty("base.at").split(";")) for (String kind : System.getProperty("base.kinds", "base").split(",")) for (String deg : System.getProperty("base.ways", "0").split(",")) {
            String[] g = site.split(",");
            double[] xz = g.length == 3 ? new double[]{Double.parseDouble(g[0]), Double.parseDouble(g[1])} : dev.elysium.earth.WorldFrame.toBlock(Double.parseDouble(g[1]), Double.parseDouble(g[0]));
            BlockPos at = new BlockPos((int) xz[0], 2000, (int) xz[1]);
            int r = kind.equals("base") ? WIDE + 1 : 5, r2 = kind.equals("base") ? HALF : 5;
            if (!site.equals(last)) { last = site; goTo(at); ticks(30); high = on(() -> { cubes().loadAround(at); return level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()); }); goTo(at.atY(high + 20)); ticks(200); }
            else { goTo(at.atY(high + 20)); ticks(60); }
            int[] top = {0};
            BlockPos ground = on(() -> { cubes().loadAround(at.atY(high)); java.util.List<Integer> all = new java.util.ArrayList<>(); for (int x = -r; x <= r; x++) for (int z = -r2; z <= r2; z++) { int y = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX() + x, at.getZ() + z); top[0] = java.lang.Math.max(top[0], y);
                while (y > high - 90 && soil(new BlockPos(at.getX() + x, y - 1, at.getZ() + z))) y--; all.add(y); } java.util.Collections.sort(all); log("     ground " + all.getFirst() + " to " + all.getLast() + " highest trunk " + top[0]); return at.atY(all.get(all.size() * 9 / 10)); });
            on(() -> { for (int x = -r - 2; x <= r + 2; x++) for (int z = -r2 - 2; z <= r2 + 2; z++) for (int y = ground.getY(); y < ground.getY() + 50; y++) { BlockPos b = new BlockPos(at.getX() + x, y, at.getZ() + z); if (!level().getBlockState(b).isAir()) level().setBlock(b, Blocks.AIR.defaultBlockState(), 2); } return null; });
            goTo(ground.above(30)); ticks(60);
            BlockPos core = on(() -> kind.equals("base") ? build(ground) : small(ground, kind));
            if (Boolean.getBoolean("base.under")) log("under " + on(() -> { StringBuilder b = new StringBuilder(); for (int y = -2; y < 7; y++) for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) { var t = level().getBlockState(ground.offset(x, y, z)); if (y < 0 ? x == 0 && z == 0 : !t.isAir()) b.append(" ").append(x).append(",").append(y).append(",").append(z).append("=").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(t.getBlock()).getPath()); } return b.toString(); }));
            String said = on(() -> Trial.use(level(), core)); if (!said.contains("standing")) { log("RESULT " + kind + " " + said); continue; }
            ticks(50);
            on(() -> { for (ServerSubLevel s : SubLevelContainer.getContainer(level()).getAllSubLevels()) if (level().getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e && e.gait() != null) {
                double far = s.logicalPose().position().distance(core.getX(), core.getY(), core.getZ());
                log("     a mech with " + e.gait().legs() + " legs, " + (int) far + " away"); if (far < 20 && seen.add(s.getUniqueId())) id = s.getUniqueId(); } return null; });
            { final int want = switch (kind) { case "hopper" -> 1; case "biped" -> 2; case "turret" -> 3; case "quad" -> 4; default -> 6; }; int have = on(() -> gait() == null ? -1 : gait().legs());
              if (have != want) { log("RESULT VOID " + kind + " has " + have + " legs"); on(() -> { level().setBlock(body().getPlot().getCenterBlock(), Blocks.AIR.defaultBlockState(), 3); return null; }); continue; } }
            walk((kind.equals("base") ? "base" + LEG : kind) + " at " + site + " to " + deg, java.lang.Math.toRadians(Double.parseDouble(deg)), Integer.getInteger("base.seconds", 40));
            on(() -> { level().setBlock(body().getPlot().getCenterBlock(), Blocks.AIR.defaultBlockState(), 3); return null; });
            }
        });
    }
}
