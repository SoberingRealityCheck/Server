package io.github.pirut.chunks3.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import io.github.pirut.chunks3.client.CubicClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The level is drawn in passes that run after it is set up, and the points they reach carry no camera or matrices:
 * the level's camera and view matrix are kept here as it is set up, for the cubes and far terrain to draw with.
 */
@Mixin(LevelRenderer.class)
abstract class CubicLevelFrameMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void chunks3$frame(GraphicsResourceAllocator allocator, DeltaTracker delta, boolean outline, CameraRenderState camera,
                               Matrix4fc modelView, GpuBufferSlice fog, Vector4f fogColor, boolean sky, CallbackInfo info) {
        CubicClient.LevelFrame.begin(Minecraft.getInstance().gameRenderer.mainCamera(), modelView);
    }
}
