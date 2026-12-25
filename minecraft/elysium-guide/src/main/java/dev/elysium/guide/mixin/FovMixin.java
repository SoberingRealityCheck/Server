package dev.elysium.guide.mixin;

import dev.elysium.guide.client.Shutter;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Frames the photograph: the spyglass's own zoom is far too tight to show a whole tree. */
@Mixin(AbstractClientPlayer.class)
public abstract class FovMixin {
    @Inject(method = "getFieldOfViewModifier", at = @At("HEAD"), cancellable = true)
    private void elysium_guide$frame(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
        if (Shutter.zoom > 0) cir.setReturnValue(Shutter.zoom);
    }
}
