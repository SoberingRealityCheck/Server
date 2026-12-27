package elysium.seasonalspawns.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import elysium.seasonalspawns.HerdSpawns;
import elysium.seasonalspawns.SeasonalSpawns;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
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
        if (picked.isPresent()) {
            cir.setReturnValue(SeasonalSpawns.pick(level, pos, category, picked.get(), random));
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
        return SeasonalSpawns.groupSize(level, start, data, category, original.call(data));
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
        return SeasonalSpawns.groupSize(level, start, data, category, original.call(data));
    }

    // ---- animals placed with a new chunk -------------------------------

    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/MobSpawnSettings;getCreatureProbability()F"))
    private static float elysium$herdHere(
            MobSpawnSettings settings, Operation<Float> original, @Local(argsOnly = true) ServerLevelAccessor level,
            @Local(argsOnly = true) Holder<Biome> biome, @Local(argsOnly = true) ChunkPos chunk) {
        return SeasonalSpawns.generationChance(level.getLevel(), biome, chunk, original.call(settings));
    }

    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/random/WeightedList;getRandom(Lnet/minecraft/util/RandomSource;)Ljava/util/Optional;"))
    private static Optional<MobSpawnSettings.SpawnerData> elysium$herdAnimal(
            WeightedList<MobSpawnSettings.SpawnerData> list, RandomSource random,
            Operation<Optional<MobSpawnSettings.SpawnerData>> original, @Local(argsOnly = true) ServerLevelAccessor level,
            @Local(argsOnly = true) Holder<Biome> biome, @Local(argsOnly = true) ChunkPos chunk) {
        return HerdSpawns.generated(level.getLevel(), biome, chunk, () -> original.call(list, random));
    }

    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;minCount()I"))
    private static int elysium$generatedMin(
            MobSpawnSettings.SpawnerData data, Operation<Integer> original, @Local(argsOnly = true) ServerLevelAccessor level,
            @Local(argsOnly = true) Holder<Biome> biome, @Local(argsOnly = true) ChunkPos chunk) {
        return SeasonalSpawns.generatedGroup(level.getLevel(), biome, chunk, data, original.call(data));
    }

    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;maxCount()I"))
    private static int elysium$generatedMax(
            MobSpawnSettings.SpawnerData data, Operation<Integer> original, @Local(argsOnly = true) ServerLevelAccessor level,
            @Local(argsOnly = true) Holder<Biome> biome, @Local(argsOnly = true) ChunkPos chunk) {
        return SeasonalSpawns.generatedGroup(level.getLevel(), biome, chunk, data, original.call(data));
    }

    /** Woods are too dark for the game's rule on new land, so a herd there would be one animal in a gap. */
    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/SpawnPlacements;checkSpawnRules(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/ServerLevelAccessor;Lnet/minecraft/world/entity/EntitySpawnReason;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)Z"))
    private static boolean elysium$herdInShade(
            EntityType<?> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random,
            Operation<Boolean> original) {
        return original.call(type, level, reason, pos, random) || HerdSpawns.standsHere(level, type, pos);
    }

    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ServerLevelAccessor;addFreshEntityWithPassengers(Lnet/minecraft/world/entity/Entity;)V"))
    private static void elysium$generatedPlaced(ServerLevelAccessor level, Entity animal, Operation<Void> original) {
        HerdSpawns.placing(level.getLevel(), animal);
        original.call(level, animal);
    }

    @WrapOperation(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;"
            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;"
            + "Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntityWithPassengers(Lnet/minecraft/world/entity/Entity;)V"))
    private static void elysium$placed(ServerLevel level, Entity animal, Operation<Void> original) {
        HerdSpawns.placing(level, animal);
        original.call(level, animal);
    }
}
