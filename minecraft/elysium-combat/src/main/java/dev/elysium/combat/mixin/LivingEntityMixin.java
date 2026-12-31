package dev.elysium.combat.mixin;

import dev.elysium.combat.Jab;
import dev.elysium.combat.Spears;
import dev.elysium.combat.Sweep;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    /** A player's jab has no dead ground in front of them. The charge keeps the item's own range. */
    @Inject(method = "getAttackRangeWith", at = @At("RETURN"), cancellable = true)
    private void elysium$reach(ItemStack weapon, CallbackInfoReturnable<AttackRange> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof Player && !self.isUsingItem() && Spears.is(weapon)) cir.setReturnValue(Jab.range(cir.getReturnValue()));
    }

    /** A sweep keeps its feet: Lunge is for the stab. */
    @Inject(method = "postPiercingAttack", at = @At("HEAD"), cancellable = true)
    private void elysium$stand(CallbackInfo ci) {
        if ((LivingEntity) (Object) this instanceof Player p && Sweep.striking(p)) ci.cancel();
    }

    /** The jab's motion never outlasts its cooldown, now that players jab faster than the item says. */
    @Inject(method = "getCurrentSwingDuration", at = @At("RETURN"), cancellable = true)
    private void elysium$swing(CallbackInfoReturnable<Integer> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof Player p && Spears.is(p.getMainHandItem())) {
            cir.setReturnValue(Math.max(1, Math.min(cir.getReturnValue(), (int) p.getCurrentItemAttackStrengthDelay())));
        }
    }
}
