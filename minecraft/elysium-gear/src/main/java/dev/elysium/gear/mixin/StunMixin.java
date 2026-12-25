package dev.elysium.gear.mixin;

import dev.elysium.gear.Enchantments;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A mob stunned by an EMP does not think, aim or steer. */
@Mixin(Mob.class)
public class StunMixin {
    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void elysium$stunned(CallbackInfo ci) {
        if (Enchantments.isStunned((Mob) (Object) this)) ci.cancel();
    }
}
