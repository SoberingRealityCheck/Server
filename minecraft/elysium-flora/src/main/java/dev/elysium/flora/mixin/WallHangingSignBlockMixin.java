package dev.elysium.flora.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.flora.ThinLogBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Hanging signs reach out sideways from a thin log. */
@Mixin(WallHangingSignBlock.class)
abstract class WallHangingSignBlockMixin {
    @WrapOperation(method = "canAttachTo", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;isFaceSturdy(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/level/block/SupportType;)Z"))
    private boolean elysium$thinLog(BlockState on, BlockGetter level, BlockPos pos, Direction face, SupportType type, Operation<Boolean> original) {
        return ThinLogBlock.is(on) || original.call(on, level, pos, face, type);
    }
}
