package dev.elysium.guide.mixin;

import dev.elysium.guide.client.Shutter;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts drawn frames. A slow computer runs several ticks per frame, so a photograph cannot be timed in ticks. */
@Mixin(GameRenderer.class)
public abstract class FrameMixin {
    @Inject(method = "render", at = @At("TAIL"))
    private void elysium_guide$count(DeltaTracker delta, boolean advance, CallbackInfo ci) {
        Shutter.frames++;
    }
}
