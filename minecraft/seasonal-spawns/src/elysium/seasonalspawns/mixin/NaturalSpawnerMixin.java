package elysium.seasonalspawns.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import elysium.seasonalspawns.SeasonalSpawns;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * One hook. After the game picks which animal to spawn, ask SeasonalSpawns
 * if it may go ahead. If not, say nothing was picked. The game then ends
 * that spawn attempt and tries again on a later tick.
 *
 * Every animal category (see SeasonalSpawns.covers): land animals, ambient
 * mobs, fish and other water mobs. Monsters never reach the rules.
 *
 * Hack: this targets a private method by name. A Minecraft update that
 * renames or reshapes getRandomSpawnMobAt breaks the mod at startup
 * (defaultRequire = 1 in the mixin config makes it loud, not silent).
 */
@Mixin(NaturalSpawner.class)
abstract class NaturalSpawnerMixin {

    @Inject(method = "getRandomSpawnMobAt", at = @At("RETURN"), cancellable = true)
    private static void elysium$seasonalVeto(
            ServerLevel level, StructureManager structures, ChunkGenerator generator,
            MobCategory category, RandomSource random, BlockPos pos,
            CallbackInfoReturnable<Optional<MobSpawnSettings.SpawnerData>> cir) {
        if (!SeasonalSpawns.covers(category)) {
            return;
        }
        Optional<MobSpawnSettings.SpawnerData> picked = cir.getReturnValue();
        if (picked.isPresent() && !SeasonalSpawns.allows(level, pos, picked.get().type(), category, random)) {
            cir.setReturnValue(Optional.empty());
        }
    }

    /**
     * The game draws a group of minCount to maxCount after picking an animal. Cut both to
     * the patch's group size. The entry itself must not change: the game later checks that
     * the biome's list still holds it.
     */
    @WrapOperation(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;"
            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;"
            + "Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;minCount()I"))
    private static int elysium$smallerMin(
            MobSpawnSettings.SpawnerData data, Operation<Integer> original,
            @Local(argsOnly = true) MobCategory category, @Local(argsOnly = true) ServerLevel level,
            @Local(argsOnly = true) BlockPos start) {
        return SeasonalSpawns.groupSize(level, start, category, original.call(data));
    }

    @WrapOperation(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;"
            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;"
            + "Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;maxCount()I"))
    private static int elysium$smallerMax(
            MobSpawnSettings.SpawnerData data, Operation<Integer> original,
            @Local(argsOnly = true) MobCategory category, @Local(argsOnly = true) ServerLevel level,
            @Local(argsOnly = true) BlockPos start) {
        return SeasonalSpawns.groupSize(level, start, category, original.call(data));
    }

    // ---- animals placed with a new chunk -------------------------------

    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/MobSpawnSettings;getCreatureProbability()F"))
    private static float elysium$quietChunk(
            MobSpawnSettings settings, Operation<Float> original,
            @Local(argsOnly = true) ServerLevelAccessor level, @Local(argsOnly = true) ChunkPos chunk) {
        return SeasonalSpawns.generationChance(level.getLevel(), chunk, original.call(settings));
    }

    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;minCount()I"))
    private static int elysium$smallerGeneratedMin(
            MobSpawnSettings.SpawnerData data, Operation<Integer> original,
            @Local(argsOnly = true) ServerLevelAccessor level, @Local(argsOnly = true) ChunkPos chunk) {
        return SeasonalSpawns.groupSize(
                level.getLevel(), chunk.getMiddleBlockPosition(0), MobCategory.CREATURE, original.call(data));
    }

    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;maxCount()I"))
    private static int elysium$smallerGeneratedMax(
            MobSpawnSettings.SpawnerData data, Operation<Integer> original,
            @Local(argsOnly = true) ServerLevelAccessor level, @Local(argsOnly = true) ChunkPos chunk) {
        return SeasonalSpawns.groupSize(
                level.getLevel(), chunk.getMiddleBlockPosition(0), MobCategory.CREATURE, original.call(data));
    }
}
