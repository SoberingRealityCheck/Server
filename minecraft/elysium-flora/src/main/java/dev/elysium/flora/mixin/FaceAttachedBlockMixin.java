package dev.elysium.flora.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.flora.ThinLogBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Buttons, levers and bells hold on to any side of a thin log. */
@Mixin(FaceAttachedHorizontalDirectionalBlock.class)
abstract class FaceAttachedBlockMixin {
    @WrapOperation(method = "canAttach", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;isFaceSturdy(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z"))
    private static boolean elysium$thinLog(BlockState on, BlockGetter level, BlockPos pos, Direction face, Operation<Boolean> original) {
        return ThinLogBlock.is(on) || original.call(on, level, pos, face);
    }
}
