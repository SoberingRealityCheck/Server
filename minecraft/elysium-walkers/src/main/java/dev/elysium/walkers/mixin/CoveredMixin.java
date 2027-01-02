package dev.elysium.walkers.mixin;

import dev.elysium.walkers.Soft;
import dev.ryanhcode.sable.physics.chunk.VoxelNeighborhoodState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sable skips blocks that full blocks cover on all sides. Soft ones don't cover: what is behind them can be reached. */
@Mixin(value = VoxelNeighborhoodState.class, remap = false)
abstract class CoveredMixin {
    @Inject(method = "isFullBlock", at = @At("HEAD"), cancellable = true, remap = false)
    private static void elysium_walkers$soft(BlockGetter level, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> full) {
        if (Soft.is(state)) full.setReturnValue(false);
    }
}
