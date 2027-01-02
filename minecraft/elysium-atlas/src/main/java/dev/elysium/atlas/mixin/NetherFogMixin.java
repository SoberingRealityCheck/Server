package dev.elysium.atlas.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * In the tall, open Nether one sees as far as chunks are drawn. So its fog is thin nearby, for a view of the land overhead,
 * and closes where the last chunks end, or roof and lava would stop at a hard line.
 */
@Mixin(AtmosphericFogEnvironment.class)
public class NetherFogMixin {
    @Inject(method = "setupFog", at = @At("TAIL"))
    private void elysium$netherFog(FogData fog, Camera camera, ClientLevel level, float drawn, DeltaTracker time, CallbackInfo info) {
        if (level.dimension() != Level.NETHER) return;
        fog.environmentalEnd = Math.min(fog.environmentalEnd, drawn * 0.97F);
        fog.environmentalStart = Math.clamp(fog.environmentalEnd * 0.3F, fog.environmentalStart, Math.max(fog.environmentalStart, fog.environmentalEnd * 0.6F));
    }
}
