package io.github.pirut.chunks3.mixin;

import io.github.pirut.chunks3.client.CubicClient;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Keeps the projection the level is drawn with, view bobbing and all, for the far terrain's own shaders. */
@Mixin(GameRenderer.class)
abstract class CubicProjectionMixin {
    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"))
    private Matrix4f chunks3$projection(Matrix4f projection) {
        CubicClient.LevelFrame.projection(projection);
        return projection;
    }
}
