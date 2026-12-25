package io.github.pirut.chunks3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.pirut.chunks3.client.CrackPositions;
import io.github.pirut.chunks3.client.CubicClient;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The cubes' block entities join the game's own, and block cracks land at their real height. */
@Mixin(LevelExtractor.class)
abstract class CubicLevelExtractMixin {
    @Shadow private ClientLevel level;

    @Inject(method = "extractVisibleBlockEntities", at = @At("TAIL"))
    private void chunks3$blockEntities(Camera camera, float partialTick, LevelRenderState state, CallbackInfo info) {
        CubicClient.extractBlockEntities(state.blockEntityRenderStates, camera, partialTick);
    }

    @WrapOperation(method = "extractBlockDestroyAnimation", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;of(J)Lnet/minecraft/core/BlockPos;"))
    private BlockPos chunks3$realPosition(long key, Operation<BlockPos> original) {
        BlockPos pos = ((CrackPositions) level).chunks3$crackPosition(key);
        return pos != null ? pos : original.call(key);
    }
}
