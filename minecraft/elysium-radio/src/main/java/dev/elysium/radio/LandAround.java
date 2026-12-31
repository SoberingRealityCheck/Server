package dev.elysium.radio;

import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.CubeGenerator;
import java.util.OptionalDouble;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;

/** How high the land lies for ten kilometres about a tower, from the 1:1 world's own map. Only touched when Chunks3 is installed. */
final class LandAround {
    private static final int[] OUT = {2000, 5000, 10_000};
    private static final int WAYS = 12, LEVEL = 6;

    private LandAround() {}

    /** The middling height, or empty while the map is not at hand. */
    static CompletableFuture<OptionalDouble> ask(ServerLevel level, BlockPos at) {
        if (!(CubicLevel.of(level) instanceof ServerCubeWorld cubes)) return CompletableFuture.completedFuture(OptionalDouble.empty());
        CubeGenerator generator = cubes.generator();
        return CompletableFuture.supplyAsync(() -> {
            try {
                double sum = 0;
                for (int out : OUT) for (int n = 0; n < WAYS; n++) {
                    double angle = 2 * Math.PI * n / WAYS;
                    CubeGenerator.Glimpse land = generator.glimpse(LEVEL, at.getX() + (int) (out * Math.cos(angle)), at.getZ() + (int) (out * Math.sin(angle)), false);
                    if (land == null) return OptionalDouble.empty();
                    sum += Math.max(land.ground(), land.water());
                }
                return OptionalDouble.of(sum / (OUT.length * WAYS));
            } catch (RuntimeException failure) {
                if (generator.missingData(failure)) return OptionalDouble.empty();
                throw failure;
            }
        }, Util.backgroundExecutor());
    }
}
