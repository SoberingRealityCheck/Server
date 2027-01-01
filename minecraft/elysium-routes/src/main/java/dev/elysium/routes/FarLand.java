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
        Woods woods = Woods.of(generator);
        return (x, z) -> {
            try {
                CubeGenerator.Glimpse land = generator.glimpse(LEVEL, x, z, false);
                return land == null ? null : new Overland.Lie(land.ground(), land.water() == Integer.MIN_VALUE ? 0 : Math.max(0, land.water() - land.ground()), woods.at(x, z));
            } catch (RuntimeException failure) {
                if (generator.missingData(failure)) return null;
                throw failure;
            }
        };
    }

    /** The generator's map of real tree cover. It has no door to the outside, so it is asked by name, and without it no woods are known. */
    private record Woods(Object covers, java.lang.reflect.Method trees) {
        /** Pixels of 64 blocks. */
        private static final int COARSE = 3;
        static Woods of(CubeGenerator generator) {
            try {
                var field = generator.getClass().getDeclaredField("covers");
                field.setAccessible(true);
                var trees = field.getType().getDeclaredMethod("trees", int.class, int.class, int.class);
                trees.setAccessible(true);
                return new Woods(field.get(generator), trees);
            } catch (ReflectiveOperationException | RuntimeException none) {
                ElysiumRoutes.LOG.warn("This world's map has no woods to read: mechs won't go round them ({})", none.toString());
                return new Woods(null, null);
            }
        }
        float at(int x, int z) {
            if (trees == null) return 0;
            try { double share = (double) trees.invoke(covers, COARSE, x, z); return Double.isNaN(share) ? 0 : (float) share; }
            catch (java.lang.reflect.InvocationTargetException failure) { return 0; }
            catch (IllegalAccessException never) { return 0; }
        }
    }

    /** Has the land about a block made and kept for a few seconds. Null if the level is no cube world; otherwise whether it is there yet. */
    static Boolean ready(ServerLevel level, BlockPos at) {
        return CubicLevel.of(level) instanceof ServerCubeWorld cubes ? cubes.readyAround(at) : null;
    }
}
