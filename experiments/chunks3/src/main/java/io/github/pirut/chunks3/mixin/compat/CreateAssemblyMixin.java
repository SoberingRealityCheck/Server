package io.github.pirut.chunks3.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Create leaves blocks outside the level's build range out of whatever it sets moving. In the cubic level that was
 * everything above the carrier, so no train, piston or bearing could be assembled on high ground. World columns use the
 * cubes' range.
 */
@Pseudo
@Mixin(targets = {"com.zurrtum.create.content.contraptions.Contraption", "com.zurrtum.create.content.contraptions.piston.PistonContraption"}, remap = false)
abstract class CreateAssemblyMixin {
    @WrapOperation(method = {"moveBlock", "addToInitialFrontier"}, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isOutsideBuildHeight(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean chunks3$cubicHeight(Level level, BlockPos pos, Operation<Boolean> original) {
        return CubicLevel.of(level) != null ? !CubeWorld.inRange(pos.getY()) : original.call(level, pos);
    }
}
