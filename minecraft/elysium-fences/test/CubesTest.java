package dev.elysium.fences.test;

import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The same on the 1:1 world: "old" saves ordinary fences in cubes, "new" finds them joined, "gone" has the mod taken out. */
public final class CubesTest implements ModInitializer {
    /** High in the air near the start, at the meeting point of four cubes. */
    private static final int X = -548016, Y = 2608, Z = 434672;
    private ServerLevel level;
    private ServerCubeWorld cubes;
    private int bad;

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                level = server.overworld();
                cubes = (ServerCubeWorld) CubicLevel.of(level);
                run(System.getProperty("fences.phase"));
            } catch (Throwable t) { t.printStackTrace(); bad++; }
            System.out.println("fences: " + (bad == 0 ? "ALL PASSED" : bad + " FAILED"));
            server.halt(false);
        });
    }

    private void check(boolean ok, String what) {
        if (!ok) bad++;
        System.out.println("fences: " + (ok ? "ok   " : "FAIL ") + what);
    }

    /** A diagonal line of six posts across the corner where four cubes meet, y blocks up. */
    private String line(int y) {
        StringBuilder all = new StringBuilder();
        for (int i = -3; i < 3; i++) {
            BlockState s = level.getBlockState(new BlockPos(X + i, Y + y, Z + i));
            String t = s.toString();
            all.append(t.contains("fence}") ? (t.contains("north_west=true") ? "\\" : ".") + (t.startsWith("Block{diagonalfences") ? "D" : "o") + (t.contains("south_east=true") ? "\\" : ".") : "none").append(' ');
        }
        return all.toString().trim();
    }

    private void run(String phase) {
        final String joined = ".D\\ \\D\\ \\D\\ \\D\\ \\D\\ \\D.", plain = ".o. .o. .o. .o. .o. .o.";
        if (phase.equals("new")) {
            // One of the four cubes alone.
            cubes.loadNow((X >> 4) - 1, Y >> 4, (Z >> 4) - 1);
            check(line(2).equals(".D\\ \\D\\ .o. none none none"), "the post at the edge waits for the cubes beside it, the others join: " + line(2));
        }
        for (int dx = -2; dx <= 1; dx++) for (int dz = -2; dz <= 1; dz++) cubes.loadNow((X >> 4) + dx, Y >> 4, (Z >> 4) + dz);
        if (phase.equals("old")) {
            for (int i = -3; i < 3; i++) {
                Cube cube = cubes.cubeAtBlock(X + i, Y + 2, Z + i);
                cube.section.setBlockState(X + i & 15, 2, Z + i & 15, Blocks.OAK_FENCE.defaultBlockState());
                cube.markModified();
            }
            check(line(2).equals(plain), "saved unjoined: " + line(2));
        } else if (phase.equals("new")) {
            check(line(2).equals(joined), "standing fences join as their cubes load, across four cubes: " + line(2));
            for (int i = -3; i < 3; i++) level.setBlock(new BlockPos(X + i, Y + 6, Z + i), Blocks.OAK_FENCE.defaultBlockState(), 3);
            ServerTickEvents.END_LEVEL_TICK.invoker().onEndTick(level);
            check(line(6).equals(joined), "new ones join: " + line(6));
        } else {
            check(line(2).equals(plain) && line(6).equals(plain), "without Diagonal Fences all are ordinary fences: " + line(2) + " | " + line(6));
        }
    }
}
