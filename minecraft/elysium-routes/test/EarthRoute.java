package dev.elysium.earthtest;

import dev.elysium.routes.*;
import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.core.*;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3d;

/** A mech sent over real land of the 1:1 world and left alone: its player goes off two kilometres at once. Then a restart, with nobody near. */
public final class EarthRoute extends SurvivalTest implements PreLaunchEntrypoint {
    @Override public void onPreLaunch() { System.setProperty("routes.boot", System.getProperty("earthtest")); System.clearProperty("earthtest"); }
    @Override public void onInitialize() { start(System.getProperty("routes.boot").equals("play") ? this::first : this::second); }

    private Vector3d mech() {
        return on(() -> { for (ServerSubLevel s : SubLevelContainer.getContainer(level()).getAllSubLevels()) if (s.getPlot().getCenterBlock() != null && level().getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity) return new Vector3d(s.logicalPose().position()); return null; });
    }

    private double watch(int seconds, Vector3d from) {
        Vector3d last = from;
        double gone = 0;
        worst = 0;
        for (int i = 0; i < seconds / 5; i++) {
            ticks(100);
            Vector3d p = mech();
            if (p == null) { log("     " + i * 5 + " s: not in the world"); continue; }
            if (last != null) gone += Math.hypot(p.x - last.x, p.z - last.z);
            last = p;
            log(String.format("     %d s: %.0f, %.0f, %.0f, ground %d, %s", (i + 1) * 5, p.x, p.y, p.z, on(() -> level().getHeight(Heightmap.Types.OCEAN_FLOOR, (int) p.x, (int) p.z)), on(() -> states())));
        }
        log("     longest tick " + worst + " ms");
        return gone;
    }
    private String states() { return Navigator.of(level()).report(); }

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
                for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) top = Math.max(top, level().getHeight(Heightmap.Types.MOTION_BLOCKING, base.getX() + x, base.getZ() + z));
                return base.atY(top); });
            goTo(ground.above(20));
            on(() -> { BlockPos core = Trial.build(level(), ground, 4); log("     at " + ground.toShortString() + ": " + Trial.use(level(), core)); level().setBlock(ground.offset(-8, 6, 0), ElysiumRoutes.TABLE.defaultBlockState(), 3); return null; });
            ticks(60);
            on(() -> {
                WarTableEntity table = (WarTableEntity) level().getBlockEntity(ground.offset(-8, 6, 0));
                table.gather(level());
                log("     " + table.pieces());
                table.order(level(), new OrderPayload(table.getBlockPos(), table.pieces().getFirst().id(), Route.NONE.mark(), new Route(List.of(new Route.Stop(ground.getX() + 220, ground.getZ() + 40), new Route.Stop(ground.getX() + 260, ground.getZ() - 220)), false, 3), true));
                return null;
            });
            goTo(ground.offset(0, 200, 2000));
        });
        section("alone", () -> { Vector3d from = mech(); double gone = watch(75, from); check("it walks with nobody near", gone > 80, "went " + Math.round(gone)); });
        section("things after", () -> run("save-all flush"));
    }

    private void second() {
        section("spawn", () -> { player = join("Pilot"); run("gamemode spectator"); ticks(20); });
        section("alone", () -> { double gone = watch(50, null); check("it goes on after the restart", gone > 40, "went " + Math.round(gone)); });
    }
}
