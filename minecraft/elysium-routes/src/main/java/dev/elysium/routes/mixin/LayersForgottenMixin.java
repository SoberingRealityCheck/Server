package dev.elysium.routes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Create Fly throws away what it drew last when the view is set up anew (another view distance, a shader switched on) but keeps the count of it, and the
 * next frame falls over the missing things. The count goes with them.
 */
@Pseudo
@Mixin(targets = "com.zurrtum.create.client.catnip.render.EntityBlockMultipleLayer", remap = false)
public abstract class LayersForgottenMixin {
    @Shadow private static int index;

    @Inject(method = "clear", at = @At("TAIL"))
    private static void elysium$count(CallbackInfo done) { index = 0; }
}
