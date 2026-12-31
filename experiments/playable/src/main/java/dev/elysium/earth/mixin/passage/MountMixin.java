package dev.elysium.earth.mixin.passage;

import dev.elysium.earth.passage.Keeping;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mounts and boats are as safe as their riders. */
@Mixin(Entity.class)
abstract class MountMixin {
    @Inject(method = "isInvulnerableToBase", at = @At("HEAD"), cancellable = true)
    private void elysium$safe(DamageSource source, CallbackInfoReturnable<Boolean> result) {
        if (Keeping.INSTANCE.holds((Entity) (Object) this)) result.setReturnValue(true);
    }
}
