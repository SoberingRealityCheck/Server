package dev.elysium.forage.mixin;

import dev.elysium.forage.Thorns;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A scratch does not make a horse rear, which would stop it among the thorns. */
@Mixin(AbstractHorse.class)
abstract class AbstractHorseMixin {
    @Inject(method = "standIfPossible", at = @At("HEAD"), cancellable = true)
    private void elysium$keepOn(CallbackInfo ci) { if (Thorns.scratching) ci.cancel(); }
}
