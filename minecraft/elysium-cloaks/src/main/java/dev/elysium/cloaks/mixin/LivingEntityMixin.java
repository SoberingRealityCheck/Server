package dev.elysium.cloaks.mixin;

import dev.elysium.cloaks.BackSlot;
import dev.elysium.cloaks.Effects;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class LivingEntityMixin {
    /** Elytra fly from the back too, and the same check then wears them out there. */
    @Inject(method = "canGlideUsing", at = @At("HEAD"), cancellable = true)
    private static void elysium$glide(ItemStack stack, EquipmentSlot slot, CallbackInfoReturnable<Boolean> cir) {
        if (slot == BackSlot.SLOT && stack.has(DataComponents.GLIDER) && BackSlot.borrowed(stack)) {
            cir.setReturnValue(!stack.nextDamageWillBreak());
        }
    }

    /** For commands and other mods that ask before they put something there. */
    @Inject(method = "isEquippableInSlot", at = @At("HEAD"), cancellable = true)
    private void elysium$fits(ItemStack stack, EquipmentSlot slot, CallbackInfoReturnable<Boolean> cir) {
        if (slot == BackSlot.SLOT && (Object) this instanceof Player) cir.setReturnValue(BackSlot.fits(stack));
    }

    @Inject(method = "getVisibilityPercent", at = @At("RETURN"), cancellable = true)
    private void elysium$hide(Entity watcher, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(Effects.seen((LivingEntity) (Object) this, cir.getReturnValueD()));
    }
}
