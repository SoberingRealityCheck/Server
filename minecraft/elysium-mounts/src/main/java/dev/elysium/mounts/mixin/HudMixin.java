package dev.elysium.mounts.mixin;

import dev.elysium.mounts.client.Bags;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** With other players' markers on the same line, the mount's bar still comes up while its wind is short. */
@Mixin(Hud.class)
abstract class HudMixin {
    @Inject(method = "willPrioritizeJumpInfo", at = @At("HEAD"), cancellable = true)
    private void elysium$wind(CallbackInfoReturnable<Boolean> cir) { if (Bags.wind() < 1) cir.setReturnValue(true); }
}
