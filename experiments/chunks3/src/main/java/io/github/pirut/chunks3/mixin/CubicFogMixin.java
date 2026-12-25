package io.github.pirut.chunks3.mixin;

import io.github.pirut.chunks3.client.CubicClient;
import io.github.pirut.chunks3.client.Gl;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Terrain fog is pushed out to the far terrain's reach and deep water darkens (see {@link CubicClient#fog} and
 * {@link CubicClient#waterFogLight}), and what the game draws with is kept for the far terrain's shaders.
 */
@Mixin(FogRenderer.class)
abstract class CubicFogMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void chunks3$fog(Camera camera, int renderDistance, DeltaTracker delta, float darken, ClientLevel level,
                             CallbackInfoReturnable<FogData> info) {
        FogData data = info.getReturnValue();
        float light = CubicClient.waterFogLight(camera);
        if (light != 1.0F) data.color.set(data.color.x * light, data.color.y * light, data.color.z * light, data.color.w);
        float[] fog = CubicClient.fog(camera.getFluidInCamera(), camera, data.renderDistanceEnd, renderDistance * 16.0F);
        if (fog != null) {
            data.renderDistanceStart = fog[0];
            data.renderDistanceEnd = fog[1];
            data.environmentalStart = Math.max(data.environmentalStart, fog[0]);
            data.environmentalEnd = Math.max(data.environmentalEnd, fog[1]);
        }
        Gl.FogState.set(data.environmentalStart, data.environmentalEnd, data.renderDistanceStart, data.renderDistanceEnd,
                data.color.x, data.color.y, data.color.z, data.color.w);
    }
}
