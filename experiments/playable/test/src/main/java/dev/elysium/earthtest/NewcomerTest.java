package dev.elysium.earthtest;

import dev.elysium.earth.EarthSpawn;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.PlayerSpawnFinder;
import net.minecraft.world.phys.Vec3;

/** Where a new player starts, in land nobody has been to: -Dearthtest.newcomer=true. The game must go on while it is made. */
public final class NewcomerTest extends SurvivalTest {
    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || !Boolean.getBoolean("earthtest.newcomer")) return;
        start(this::places);
    }

    @Override boolean wanted() { return false; }

    private void places() {
        section("newcomer", () -> {
        BlockPos spawn = on(() -> level().getRespawnData().pos());
        ticks(100);
        for (int[] off : new int[][]{{0, 0}, {3000, 0}, {0, 3000}, {-3000, 1000}}) {
            BlockPos place = on(() -> {
                int x = spawn.getX() + off[0], z = spawn.getZ() + off[1];
                return new BlockPos(x, dev.elysium.earth.Land.await(cubes().generator(), () -> cubes().generator().surfaceY(x, z)), z);
            });
            ticks(20);
            worst = 0;
            long start = System.nanoTime();
            CompletableFuture<Vec3> found = on(() -> PlayerSpawnFinder.findSpawn(level(), place));
            Vec3 spot = found.orTimeout(120, TimeUnit.SECONDS).join();
            long took = (System.nanoTime() - start) / 1_000_000;
            ticks(3);
            log("   " + place.toShortString() + ": " + took + " ms, longest tick " + worst + " ms, at " + spot);
            check("the game goes on", worst < 1500, worst + " ms");
            check("on the ground", Boolean.TRUE.equals(on(() -> !at(BlockPos.containing(spot).below()).isAir() && at(BlockPos.containing(spot)).getFluidState().isEmpty())), spot);
        }
        BlockPos old = spawn.offset(3000, 0, 3000);
        worst = 0;
        on(() -> EarthSpawn.near(level(), cubes(), old));
        ticks(3);
        log("   made at once, for comparison: longest tick " + worst + " ms");
        });
    }
}
