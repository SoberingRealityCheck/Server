package dev.elysium.camera.mixin;

import dev.elysium.camera.ElysiumCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands the camera Distant Horizons' generation queues (one per dimension), so it can wait until the far terrain exists. */
@Mixin(targets = "com.seibel.distanthorizons.core.generation.queues.WorldGenerationQueue", remap = false)
public class WorldGenerationQueueMixin {
    @Inject(method = "startAndSetTargetPos", at = @At("HEAD"), remap = false)
    private void elysium$remember(CallbackInfo ci) {
        ElysiumCamera.dhQueues.add(this);
    }
}
