package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.earth.compat.Limits;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Creatures that appear near sea level: measure from the water where they are. */
@Pseudo
@Mixin(targets = {
        "net.minecraft.world.entity.animal.fish.WaterAnimal",
        "com.github.eterdelta.crittersandcompanions.entity.BugEntity",
        "com.github.eterdelta.crittersandcompanions.entity.DragonflyEntity",
        "com.github.eterdelta.crittersandcompanions.entity.LeafInsectEntity",
        "com.github.eterdelta.crittersandcompanions.entity.OtterEntity",
        "com.faboslav.friendsandfoes.common.entity.BarnacleEntity",
        "com.crispytwig.naturalist.world.entity.animal.clam.Clam",
        "com.crispytwig.naturalist.world.entity.animal.fish.Anglerfish",
        "com.crispytwig.naturalist.world.entity.animal.fish.Blobfish",
        "com.crispytwig.naturalist.world.entity.animal.fish.Piranha",
        "com.crispytwig.naturalist.world.entity.animal.giantisopod.GiantIsopod",
        "com.crispytwig.naturalist.world.entity.animal.starfish.Starfish",
        "net.frozenblock.wilderwild.entity.Crab",
        "net.frozenblock.wilderwild.entity.Jellyfish",
        "net.frozenblock.wilderwild.entity.Tumbleweed"}, remap = false)
abstract class SeaLevelMixin {
    @WrapOperation(method = "name=/SpawnRules|isValidSpawnDepth|isGlowSquidWater/", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelAccessor;getSeaLevel()I"))
    private static int earth$sea(LevelAccessor level, Operation<Integer> original, @Local(argsOnly = true) BlockPos pos) {
        return Limits.seaLevel(level, pos, original.call(level));
    }
    @WrapOperation(method = "name=/SpawnRules|isValidSpawnDepth|isGlowSquidWater/", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ServerLevelAccessor;getSeaLevel()I"))
    private static int earth$spawnSea(ServerLevelAccessor level, Operation<Integer> original, @Local(argsOnly = true) BlockPos pos) {
        return Limits.seaLevel(level, pos, original.call(level));
    }
    @WrapOperation(method = "name=/SpawnRules|isValidSpawnDepth|isGlowSquidWater/", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getSeaLevel()I"))
    private static int earth$serverSea(ServerLevel level, Operation<Integer> original, @Local(argsOnly = true) BlockPos pos) {
        return Limits.seaLevel(level, pos, original.call(level));
    }
}
