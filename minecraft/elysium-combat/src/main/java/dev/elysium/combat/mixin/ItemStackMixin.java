package dev.elysium.combat.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.elysium.combat.Spears;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.KineticWeapon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Held back for a throw, the point is behind you: running into things does nothing. */
@Mixin(ItemStack.class)
public class ItemStackMixin {
    @WrapWithCondition(method = "onUseTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/component/KineticWeapon;damageEntities(Lnet/minecraft/world/item/ItemStack;ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V"))
    private boolean elysium$charge(KineticWeapon weapon, ItemStack stack, int left, LivingEntity holder, EquipmentSlot slot) {
        return !Spears.throwing(holder);
    }
}
