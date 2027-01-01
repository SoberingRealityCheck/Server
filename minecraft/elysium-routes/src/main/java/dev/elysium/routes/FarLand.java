package dev.elysium.routes;

import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.CubeGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** The 1:1 world's own map of its land, and its cubes. Only touched when Chunks3 is installed. */
final class FarLand {
    /** Voxels of 16 blocks: fine enough for a river. */
    private static final int LEVEL = 4;

    private FarLand() { }

    static Overland.Land of(ServerLevel level) {
        if (!(CubicLevel.of(level) instanceof ServerCubeWorld cubes)) return null;
        CubeGenerator generator = cubes.generator();
        return (x, z) -> {
            try {
                CubeGenerator.Glimpse land = generator.glimpse(LEVEL, x, z, false);
                return land == null ? null : new Overland.Lie(land.ground(), land.water() == Integer.MIN_VALUE ? 0 : Math.max(0, land.water() - land.ground()));
            } catch (RuntimeException failure) {
                if (generator.missingData(failure)) return null;
                throw failure;
            }
        };
    }

    /** Has the land about a block made and kept for a few seconds. Null if the level is no cube world; otherwise whether it is there yet. */
    static Boolean ready(ServerLevel level, BlockPos at) {
        return CubicLevel.of(level) instanceof ServerCubeWorld cubes ? cubes.readyAround(at) : null;
    }
}
