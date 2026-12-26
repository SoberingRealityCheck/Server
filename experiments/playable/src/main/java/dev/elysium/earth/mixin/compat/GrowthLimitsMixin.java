package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.earth.compat.Limits;
import io.github.pirut.chunks3.CubeWorld;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Trees grown from saplings, and where birds may appear: the same limits, asked of the level's other faces. */
@Pseudo
@Mixin(targets = {
        "dev.birdsandflocks.variant.fabric.mc26_2.bird.Birds",
        "biomesoplenty.worldgen.feature.tree.BasicTreeFeature",
        "biomesoplenty.worldgen.feature.tree.BayouTreeFeature",
        "biomesoplenty.worldgen.feature.tree.BushTreeFeature",
        "biomesoplenty.worldgen.feature.tree.CypressTreeFeature",
        "biomesoplenty.worldgen.feature.tree.EmpyrealTreeFeature",
        "biomesoplenty.worldgen.feature.tree.MagicTreeFeature",
        "biomesoplenty.worldgen.feature.tree.MahoganyTreeFeature",
        "biomesoplenty.worldgen.feature.tree.PalmTreeFeature",
        "biomesoplenty.worldgen.feature.tree.PineTreeFeature",
        "biomesoplenty.worldgen.feature.tree.RedwoodTreeFeature",
        "biomesoplenty.worldgen.feature.tree.TaigaTreeFeature",
        "biomesoplenty.worldgen.feature.tree.TwigletTreeFeature",
        "biomesoplenty.worldgen.feature.tree.UmbranTreeFeature"}, remap = false)
abstract class GrowthLimitsMixin {
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/WorldGenLevel;getMinY()I"))
    private static int earth$bottom(WorldGenLevel level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.MIN_Y : original.call(level); }
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/WorldGenLevel;getMaxY()I"))
    private static int earth$top(WorldGenLevel level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.VANILLA_TOP : original.call(level); }
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ServerLevelAccessor;getMinY()I"))
    private static int earth$spawnBottom(ServerLevelAccessor level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.MIN_Y : original.call(level); }
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ServerLevelAccessor;getMaxY()I"))
    private static int earth$spawnTop(ServerLevelAccessor level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.VANILLA_TOP : original.call(level); }
}
