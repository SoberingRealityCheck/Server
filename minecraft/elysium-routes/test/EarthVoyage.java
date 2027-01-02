package dev.elysium.earthtest;

import dev.elysium.routes.*;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.core.*;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3d;

/** An airship sent over real land of the 1:1 world and left alone: its player goes off two kilometres at once. Then a restart, with nobody near. */
public final class EarthVoyage extends SurvivalTest implements PreLaunchEntrypoint {
    @Override public void onPreLaunch() { System.setProperty("routes.boot", System.getProperty("earthtest")); System.clearProperty("earthtest"); }
    @Override public void onInitialize() { start(System.getProperty("routes.boot").equals("play") ? this::first : this::second); }

    private Vector3d ship() {
        return on(() -> { for (ServerSubLevel s : SubLevelContainer.getContainer(level()).getAllSubLevels()) return new Vector3d(s.logicalPose().position()); return null; });
    }

    private double least;
    private double watch(int seconds, Vector3d from) {
        Vector3d last = from;
        double gone = 0;
        worst = 0;
        least = 999;
        for (int i = 0; i < seconds / 10; i++) {
            ticks(200);
            Vector3d p = ship();
            if (p == null) { log("     " + i * 10 + " s: not in the world"); continue; }
            if (last != null) gone += Math.hypot(p.x - last.x, p.z - last.z);
            last = p;
            int ground = on(() -> level().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) p.x, (int) p.z));
            if (gone > 10) least = Math.min(least, p.y - ground);
            log(String.format("     %d s: %.0f, %.0f, %.0f, ground %d, %s", (i + 1) * 10, p.x, p.y, p.z, ground, on(() -> Navigator.of(level()).report()).replaceAll(": \\[.*?\\]", "")));
        }
        log("     longest tick " + worst + " ms");
        return gone;
    }

    private void first() {
        section("spawn", () -> {
            player = join("Pilot");
            run("gamemode creative"); run("difficulty peaceful"); run("gamemode spectator");
            ticks(40);
            BlockPos base = on(player::blockPosition).offset(Integer.getInteger("routes.x", 20), 0, Integer.getInteger("routes.z", 0));
            goTo(base.above(30));
            ticks(40);
            BlockPos ground = on(() -> { cubes().loadAround(base);
                int top = Integer.MIN_VALUE;
                for (int x = -5; x <= 5; x++) for (int z = -10; z <= 7; z++) top = Math.max(top, level().getHeight(Heightmap.Types.MOTION_BLOCKING, base.getX() + x, base.getZ() + z));
                return base.atY(top); });
            goTo(ground.above(20));
            Set<BlockPos> hull = on(() -> { level().setBlock(ground.offset(-12, 6, 0), ElysiumRoutes.SKY_TABLE.defaultBlockState(), 3); return Voyage.build(level(), ground, false, false); });
            ticks(20);
            on(() -> { SubLevelAssemblyHelper.assembleBlocks(level(), ground, hull, new BoundingBox3i(ground.getX() - 6, ground.getY() - 3, ground.getZ() - 14, ground.getX() + 6, ground.getY() + 12, ground.getZ() + 8)); return null; });
            ticks(40);
            on(() -> {
                WarTableEntity table = (WarTableEntity) level().getBlockEntity(ground.offset(-12, 6, 0));
                table.gather(level());
                log("     " + table.pieces());
                // The second stop has no height of its own: over the land there.
                table.order(level(), new OrderPayload(table.getBlockPos(), table.pieces().getFirst().id(), Route.NONE.mark(), new Route(List.of(new Route.Stop(ground.getX() + 20, ground.getZ() + 150, ground.getY() + 50), new Route.Stop(ground.getX() + 260, ground.getZ() + 220)), false, 5), true));
                return null;
            });
            goTo(ground.offset(0, 200, 2000));
        });
        section("alone", () -> { double gone = watch(140, ship()); check("it flies with nobody near", gone > 80, "went " + Math.round(gone)); check("clear of the land", least > 3, "least " + Math.round(least)); });
        section("things after", () -> run("save-all flush"));
    }

    private void second() {
        section("spawn", () -> { player = join("Pilot"); run("gamemode spectator"); ticks(20); });
        section("alone", () -> { double gone = watch(70, null); check("it goes on after the restart", gone > 40, "went " + Math.round(gone)); check("clear of the land", least > 3, "least " + Math.round(least)); });
    }
}
