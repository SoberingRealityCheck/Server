package dev.elysium.atlas.mixin;

import com.mojang.blaze3d.opengl.GlStateManager;
import dev.elysium.atlas.client.FlameLight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands the flames to whichever shader program is bound. */
@Mixin(GlStateManager.class)
public abstract class FlameLightMixin {
    @Inject(method = "_glUseProgram", at = @At("TAIL"), remap = false)
    private static void elysium$flames(int program, CallbackInfo info) { FlameLight.onUse(program); }

    @Inject(method = "glDeleteProgram", at = @At("HEAD"), remap = false)
    private static void elysium$forget(int program, CallbackInfo info) { FlameLight.forget(program); }
}
