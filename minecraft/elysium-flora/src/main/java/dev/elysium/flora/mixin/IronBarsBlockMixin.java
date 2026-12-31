package dev.elysium.flora.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.flora.ThinLogBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Bars and glass panes meet a thin log that already reaches out to them. */
@Mixin(IronBarsBlock.class)
abstract class IronBarsBlockMixin {
    @WrapOperation(method = "updateShape", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/IronBarsBlock;attachsTo(Lnet/minecraft/world/level/block/state/BlockState;Z)Z"))
    private boolean elysium$thinLog(IronBarsBlock self, BlockState neighbour, boolean sturdy, Operation<Boolean> original,
                                    @Local(argsOnly = true) Direction toward) {
        return ThinLogBlock.reaches(neighbour, toward.getOpposite()) || original.call(self, neighbour, sturdy);
    }
}
