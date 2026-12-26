package io.github.pirut.chunks3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.pirut.chunks3.client.CrackPositions;
import io.github.pirut.chunks3.client.CubicClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The cubes' block entities join the game's own, and block cracks land at their real height. */
@Mixin(LevelExtractor.class)
abstract class CubicLevelExtractMixin {
    @Shadow private ClientLevel level;
    @Shadow @Final private LevelRenderState levelRenderState;

    /** Beside the call, not inside the method: Sodium cancels that at its head, and the cubes' own were never drawn. */
    @Inject(method = "extract", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleBlockEntities(Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/state/level/LevelRenderState;)V"))
    private void chunks3$blockEntities(DeltaTracker deltaTracker, Camera camera, float partialTick, CallbackInfo info) {
        CubicClient.extractBlockEntities(levelRenderState.blockEntityRenderStates, camera, partialTick);
    }

    @WrapOperation(method = "extractBlockDestroyAnimation", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;of(J)Lnet/minecraft/core/BlockPos;"))
    private BlockPos chunks3$realPosition(long key, Operation<BlockPos> original) {
        BlockPos pos = ((CrackPositions) level).chunks3$crackPosition(key);
        return pos != null ? pos : original.call(key);
    }
}
