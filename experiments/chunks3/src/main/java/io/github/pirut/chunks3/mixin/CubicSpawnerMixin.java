package io.github.pirut.chunks3.mixin;

import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla picks spawn heights from the carrier chunk's 16-block column. In a cubic level, pick
 * them in the loaded band around the nearest player instead; the rest of the spawn checks
 * (light, ground, collisions, mob caps) run unchanged through the cube-backed Level.
 */
@Mixin(NaturalSpawner.class)
abstract class CubicSpawnerMixin {
    @Inject(method = "spawnCategoryForChunk", at = @At("HEAD"), cancellable = true)
    private static void chunks3$spawnAtTrueHeight(MobCategory category, ServerLevel level, LevelChunk chunk,
                                                        NaturalSpawner.SpawnPredicate filter, NaturalSpawner.AfterSpawnCallback callback,
                                                        CallbackInfo info) {
        if (!(CubicLevel.of(level) instanceof ServerCubeWorld cubes)) return;
        info.cancel();
        BlockPos pos = cubes.spawnCandidate(chunk.getPos(), level.getRandom());
        // Vanilla gives up on a place inside solid blocks, but looks for them in the carrier chunk, which has none. Without
        // this every place under the ground went through three rounds of choosing a creature: half the server's tick at night.
        if (pos != null && !level.getBlockState(pos).isRedstoneConductor(level, pos)) NaturalSpawner.spawnCategoryForPosition(category, level, chunk, pos, filter, callback);
    }

    /**
     * A pack spreads from the place picked for it into cubes nobody has asked the light of yet, which read as dark
     * whatever lamps stand there. No creature starts where the light is not known.
     */
    @Inject(method = "isRightDistanceToPlayerAndSpawnPoint", at = @At("RETURN"), cancellable = true)
    private static void chunks3$onlyInKnownLight(ServerLevel level, net.minecraft.world.level.chunk.ChunkAccess chunk, BlockPos.MutableBlockPos pos,
                                                 double distance, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> info) {
        if (info.getReturnValueZ() && CubicLevel.of(level) instanceof ServerCubeWorld cubes && !cubes.lightSettled(pos)) info.setReturnValue(false);
    }
}
