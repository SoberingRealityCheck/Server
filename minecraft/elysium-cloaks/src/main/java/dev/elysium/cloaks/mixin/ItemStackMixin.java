package dev.elysium.cloaks.mixin;

import dev.elysium.cloaks.BackSlot;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BiConsumer;

/**
 * Matcha's better elytra give a little armour or speed, but only from the chest slot. They keep it on the back, under a name
 * of its own so that it adds to the chestplate's instead of replacing it.
 */
@Mixin(ItemStack.class)
public class ItemStackMixin {
    @Inject(method = "forEachModifier(Lnet/minecraft/world/entity/EquipmentSlot;Ljava/util/function/BiConsumer;)V", at = @At("TAIL"))
    private void elysium$keep(EquipmentSlot slot, BiConsumer<Holder<Attribute>, AttributeModifier> consumer, CallbackInfo ci) {
        ItemStack self = (ItemStack) (Object) this;
        if (slot != BackSlot.SLOT || !BackSlot.borrowed(self)) return;
        for (ItemAttributeModifiers.Entry e : self.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
            if (e.slot().test(EquipmentSlot.CHEST) && !e.slot().test(slot)) {
                AttributeModifier m = e.modifier();
                consumer.accept(e.attribute(), new AttributeModifier(m.id().withSuffix("_on_back"), m.amount(), m.operation()));
            }
        }
    }
}
