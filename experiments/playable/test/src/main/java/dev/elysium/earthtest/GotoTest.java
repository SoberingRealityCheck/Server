package dev.elysium.earthtest;

import dev.elysium.earth.WorldFrame;
import net.minecraft.core.BlockPos;

/** Plain {@code /tp} far away, as an operator types it, then {@code /atlas goto} and {@code /atlas here}: -Dearthtest.goto=true. Places the player has never been near. */
public final class GotoTest extends SurvivalTest {
    @Override public void onInitialize() {
        if (System.getProperty("earthtest") == null || !Boolean.getBoolean("earthtest.goto")) return;
        start(this::places);
    }
    @Override boolean wanted() { return false; }

    private void places() {
        player = join("Tester");
        section("tp", () -> {
            run("gamemode creative");
            on(() -> { player.getAbilities().flying = true; return null; });
            for (String to : System.getProperty("earthtest.jumps", "-528889 2500 455492;-856468 4300 -461707;216571 500 1060245").split(";")) {
                long[] slowest = {0, System.nanoTime()};
                run("tp @s " + to.replace(',', ' '));
                until(Integer.getInteger("earthtest.stay", 400), () -> {
                    long now = System.nanoTime();
                    slowest[0] = Math.max(slowest[0], now - slowest[1]);
                    slowest[1] = now;
                    return false;
                });
                check("tp " + to + ": the server goes on", slowest[0] < 5_000_000_000L, "longest halt " + slowest[0] / 1_000_000 + " ms, now at " + on(() -> player.blockPosition().toShortString()));
            }
        });
        section("goto", () -> {
            run("gamemode survival");
            go("Santa Fe", "35.6870 -105.9378", 35.6870, -105.9378);
            go("a pair with a comma", "43.7410, -110.8024", 43.7410, -110.8024);
            go("a pair with letters", "40.7829° N, 73.9654° W", 40.7829, -73.9654);
            go("open water", "41.5 -69.0", 41.5, -69.0);
            BlockPos before = on(() -> player.blockPosition());
            run("atlas goto 48.8566 2.3522");
            ticks(60);
            check("Paris is refused", on(() -> player.blockPosition().distManhattan(before)) < 16, on(() -> player.blockPosition().toShortString()));
            run("atlas here");
        });
    }

    private void go(String name, String words, double lat, double lon) {
        double[] at = WorldFrame.toBlock(lon, lat);
        long start = System.nanoTime();
        long[] slowest = {0, 0};
        run("atlas goto " + words);
        boolean there = until(1600, () -> {
            long now = System.nanoTime();
            if (slowest[1] != 0) slowest[0] = Math.max(slowest[0], now - slowest[1]);
            slowest[1] = now;
            return Math.hypot(player.getX() - at[0], player.getZ() - at[1]) < 24;
        });
        check(name + ": arrived", there, on(() -> player.blockPosition().toShortString()) + " in " + (System.nanoTime() - start) / 1_000_000 + " ms, longest gap between looks " + slowest[0] / 1_000_000 + " ms");
        ticks(100);
        check(name + ": standing or swimming, in the open and unhurt", on(() -> {
            boolean held = player.level().getBlockState(player.blockPosition().below()).blocksMotion() || player.isInWater() || !player.level().getFluidState(player.blockPosition().below()).isEmpty();
            return held && !player.isInWall() && player.getHealth() == player.getMaxHealth();
        }), on(() -> player.level().getBlockState(player.blockPosition().below()) + ", health " + player.getHealth()));
        run("atlas here");
    }
}
