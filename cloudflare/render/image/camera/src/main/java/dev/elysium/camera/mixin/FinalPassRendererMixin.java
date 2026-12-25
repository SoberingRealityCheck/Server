package dev.elysium.camera.mixin;

import dev.elysium.camera.ElysiumCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips Iris's full-screen passes while terrain is still loading or meshing: nobody sees those frames, and on a CPU renderer they are most of the cost. */
@Mixin(targets = "net.irisshaders.iris.pipeline.FinalPassRenderer", remap = false)
public class FinalPassRendererMixin {
    @Inject(method = "renderFinalPass", at = @At("HEAD"), cancellable = true, remap = false)
    private void elysium$skipWhileMeshing(CallbackInfo ci) {
        if (ElysiumCamera.skipFullScreenPasses) ci.cancel();
    }
}
