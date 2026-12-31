package dev.elysium.earthtest;

import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3d;

/** Walkers on the 1:1 ground with the whole pack: built on wild land, walked, kept through a restart, taken apart. */
public final class EarthTrial extends SurvivalTest implements PreLaunchEntrypoint {
    /** Takes the switch away from the play-through, which would otherwise run too. */
    @Override public void onPreLaunch() { System.setProperty("walkers.boot", System.getProperty("earthtest")); System.clearProperty("earthtest"); }
    @Override public void onInitialize() { start(System.getProperty("walkers.boot").equals("play") ? this::first : this::second); }

    private static final int COUNT = 5;
    private final Map<Integer, UUID> made = new LinkedHashMap<>();
    private ServerSubLevel body(UUID id) { return (ServerSubLevel) SubLevelContainer.getContainer(level()).getSubLevel(id); }
    private void find() {
        for (ServerSubLevel s : SubLevelContainer.getContainer(level()).getAllSubLevels())
            if (level().getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e && e.gait() != null && !made.containsValue(s.getUniqueId())) made.put(e.gait().legs() * 10 + made.size(), s.getUniqueId());
    }

    private void walk(String when) {
        Map<Integer, Vector3d> from = new HashMap<>();
        Map<Integer, Double> tilt = new HashMap<>();
        on(() -> { made.forEach((n, id) -> { BlockPos core = body(id).getPlot().getCenterBlock(); level().setBlockAndUpdate(core.north(), Blocks.REDSTONE_BLOCK.defaultBlockState()); from.put(n, new Vector3d(body(id).logicalPose().position())); }); return null; });
        worst = 0;
        for (int i = 0; i < 120; i++) {
            ticks(2);
            on(() -> { made.forEach((n, id) -> tilt.merge(n, Math.toDegrees(Math.acos(Math.min(1, body(id).logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y))), Math::max)); return null; });
            // The pilot flies along above the two, or the land they walk into is not kept loaded.
            if (i % 20 == 19) { Vector3d p = on(() -> { Vector3d all = new Vector3d(); for (UUID id : made.values()) all.add(body(id).logicalPose().position()); return all.div(made.size()); }); run(String.format("tp @s %.1f %.1f %.1f", p.x, p.y + 25, p.z)); }
            if (Boolean.getBoolean("trial.close")) on(() -> { for (int n : made.keySet()) { ServerSubLevel s = body(made.get(n)); BlockPos core = s.getPlot().getCenterBlock(); Vector3d p = s.logicalPose().position(), up = s.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
                StringBuilder land = new StringBuilder(); // the ground from three behind to six ahead, from the hull
                for (int z = -3; z <= 6; z++) land.append(' ').append(level().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) p.x, (int) p.z + z) - (int) p.y);
                log(String.format("     #%d %.1f %.1f %.1f nose %.0f tilt %.0f land%s %s", n, p.x, p.y, p.z, Math.toDegrees(Math.asin(s.logicalPose().orientation().transform(new Vector3d(0, 0, 1)).y)), Math.toDegrees(Math.acos(Math.min(1, up.y))), land, ((ConnectorEntity) level().getBlockEntity(core)).gait().say(p))); } return null; });
        }
        made.forEach((n, id) -> {
            Vector3d p = on(() -> new Vector3d(body(id).logicalPose().position())), was = from.get(n);
            check(n / 10 + " legs, " + when, tilt.get(n) < 40, String.format("went %.1f, climbed %.1f, most tilt %.0f", Math.hypot(p.x - was.x, p.z - was.z), p.y - was.y, tilt.get(n)));
            on(() -> { level().setBlockAndUpdate(body(id).getPlot().getCenterBlock().north(), Blocks.AIR.defaultBlockState()); return null; });
        });
        // One may meet a wall or a tree, which redstone alone can't steer it round.
        long far = made.keySet().stream().filter(n -> on(() -> body(made.get(n)).logicalPose().position().distance(from.get(n))) > 12).count();
        check("most get somewhere", far * 2 > COUNT, far + " of " + COUNT);
        log("     longest tick " + worst + " ms");
        ticks(40);
    }

    private void first() {
        section("spawn", () -> {
            player = join("Pilot");
            run("gamemode creative"); run("difficulty peaceful"); run("gamemode spectator");
            ticks(40);
            BlockPos base = on(player::blockPosition).offset(24, 0, 0);
            for (int k = 0; k < COUNT; k++) {
                BlockPos at = base.offset(k * 14 - 28, 0, k % 2 * 12);
                BlockPos ground = on(() -> { cubes().loadAround(at);
                    int top = Integer.MIN_VALUE;
                    for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) top = Math.max(top, level().getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX() + x, at.getZ() + z));
                    return at.atY(top); });
                goTo(ground.above(20));
                int legs = k == COUNT - 1 ? 4 : 2;
                on(() -> { BlockPos core = Trial.build(level(), ground, legs); log("     " + legs + " legs at " + ground.toShortString() + ": " + Trial.use(level(), core)); return null; });
            }
            ticks(60);
            on(() -> { find(); return null; });
            check("both stand", made.keySet().equals(made.keySet()) && made.size() == COUNT, made.keySet());
        });
        section("walk", () -> walk("on wild land"));
        section("things after", () -> run("save-all flush"));
    }

    private void second() {
        section("spawn", () -> {
            player = join("Pilot");
            run("gamemode spectator");
            ticks(100);
            on(() -> { find(); return null; });
            check("both are there after the restart", made.keySet().equals(made.keySet()) && made.size() == COUNT, made.keySet());
        });
        section("walk", () -> walk("after the restart"));
        section("taken apart", () -> {
            for (UUID id : made.values()) log("     " + on(() -> Trial.use(level(), body(id).getPlot().getCenterBlock())));
            ticks(10);
            int left = on(() -> SubLevelContainer.getContainer(level()).getAllSubLevels().size());
            check("no moving parts left", left == 0, left);
        });
    }
}
