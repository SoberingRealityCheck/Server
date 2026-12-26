package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.earth.compat.Limits;
import io.github.pirut.chunks3.CubeWorld;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Biomes O' Plenty's bigger trees find no room for themselves above Y 254, whatever the level's height. */
@Pseudo
@Mixin(targets = {
        "biomesoplenty.worldgen.feature.tree.BayouTreeFeature",
        "biomesoplenty.worldgen.feature.tree.CypressTreeFeature",
        "biomesoplenty.worldgen.feature.tree.EmpyrealTreeFeature",
        "biomesoplenty.worldgen.feature.tree.PalmTreeFeature",
        "biomesoplenty.worldgen.feature.tree.RedwoodTreeFeature",
        "biomesoplenty.worldgen.feature.tree.TaigaTreeFeature",
        "biomesoplenty.worldgen.feature.tree.UmbranTreeFeature"}, remap = false)
abstract class TreeSpaceMixin {
    @ModifyExpressionValue(method = "checkSpace", at = @At(value = "CONSTANT", args = "intValue=255"))
    private int earth$top(int vanilla, @Local(argsOnly = true) LevelAccessor level) {
        return Limits.cubic(level) ? CubeWorld.VANILLA_TOP : vanilla;
    }
}
