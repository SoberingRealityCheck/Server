package io.github.pirut.chunks3.mixin;

import io.github.pirut.chunks3.client.FarLeaves;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** See {@link FarLeaves}: no faces between leaves in the cubes far from the camera. */
@Mixin(LeavesBlock.class)
public abstract class LeafFacesMixin {
    @Inject(method = "skipRendering", at = @At("HEAD"), cancellable = true)
    private void chunks3$farLeaves(BlockState state, BlockState beside, Direction face, CallbackInfoReturnable<Boolean> hidden) {
        if (beside.getBlock() instanceof LeavesBlock && FarLeaves.hidden()) hidden.setReturnValue(true);
    }
}
