package dev.elysium.earth.mixin.passage;

import dev.elysium.earth.passage.Keeping;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Nothing picks a kept traveller for a target, and whatever was after them gives up. */
@Mixin(LivingEntity.class)
abstract class UntouchableMixin {
    @Inject(method = "canBeSeenByAnyone", at = @At("HEAD"), cancellable = true)
    private void elysium$unseen(CallbackInfoReturnable<Boolean> result) {
        if (Keeping.INSTANCE.holds((LivingEntity) (Object) this)) result.setReturnValue(false);
    }
}
