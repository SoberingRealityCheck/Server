package dev.elysium.combat.mixin;

import dev.elysium.combat.Jab;
import dev.elysium.combat.Spears;
import dev.elysium.combat.Throwing;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin implements Throwing {
    @Unique private boolean elysium$throwing, elysium$wasUsing;

    @Override public boolean elysium$throwing() { return elysium$throwing; }

    /** Sneaking when you raise the spear makes it a throw, until you let go. */
    @Unique
    private void elysium$begin() {
        LivingEntity self = (LivingEntity) (Object) this;
        elysium$throwing = self instanceof Player && self.isShiftKeyDown() && !self.isPassenger() && Spears.is(self.getUseItem());
    }

    @Inject(method = "startUsingItem", at = @At("HEAD"))
    private void elysium$before(InteractionHand hand, CallbackInfo ci) { elysium$wasUsing = ((LivingEntity) (Object) this).isUsingItem(); }

    @Inject(method = "startUsingItem", at = @At("TAIL"))
    private void elysium$after(InteractionHand hand, CallbackInfo ci) {
        if (!elysium$wasUsing) elysium$begin();
        elysium$wasUsing = true;
    }

    /** Other players, as seen here: nothing is sent for this, they are sneaking when it starts. */
    @Inject(method = "onSyncedDataUpdated(Lnet/minecraft/network/syncher/EntityDataAccessor;)V", at = @At("TAIL"))
    private void elysium$seen(EntityDataAccessor<?> accessor, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!(self instanceof Player p) || !p.level().isClientSide() || p.isLocalPlayer()) return;
        boolean using = p.isUsingItem();
        if (using && !elysium$wasUsing) elysium$begin();
        elysium$wasUsing = using;
    }

    /** A player's jab has no dead ground in front of them. The charge keeps the item's own range. */
    @Inject(method = "getAttackRangeWith", at = @At("RETURN"), cancellable = true)
    private void elysium$reach(ItemStack weapon, CallbackInfoReturnable<AttackRange> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof Player && !self.isUsingItem() && Spears.is(weapon)) cir.setReturnValue(Jab.range(cir.getReturnValue()));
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
