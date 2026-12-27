package dev.elysium.camp;

import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** The 1:1 world keeps its land in cubes. Only touched when Chunks3 is installed. */
final class Cubes {
    private Cubes() {}

    static boolean ready(ServerLevel level, BlockPos about) {
        return !(CubicLevel.of(level) instanceof ServerCubeWorld cubes) || cubes.readyAround(about);
    }
}
