package dev.elysium.thermal.mixin;

import dev.elysium.thermal.client.Glide;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The view widens a little with diving speed. */
@Mixin(AbstractClientPlayer.class)
public class ViewMixin {
    @Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
    private void elysium$rush(boolean firstPerson, float scale, CallbackInfoReturnable<Float> cir) {
        float rush = Glide.rush();
        if (rush > 0 && (Object) this == net.minecraft.client.Minecraft.getInstance().player) {
            cir.setReturnValue(cir.getReturnValueF() * (1.0F + 0.15F * rush * scale));
        }
    }
}
