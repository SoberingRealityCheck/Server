package dev.elysium.mounts.mixin;

import dev.elysium.mounts.client.Gait;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The view widens with the mount's speed, as it does for a sprint, and by as much as the game's setting for it allows. */
@Mixin(AbstractClientPlayer.class)
abstract class ViewMixin {
    @Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
    private void elysium$widen(boolean firstPerson, float scale, CallbackInfoReturnable<Float> cir) {
        if ((Object) this == Minecraft.getInstance().player && cir.getReturnValue() > 0.5f) cir.setReturnValue(cir.getReturnValue() * Mth.lerp(scale, 1, Gait.widen()));
    }
}
