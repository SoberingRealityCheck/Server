package dev.elysium.cloaks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.elysium.cloaks.BackSlot;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Using an elytra or a glider in the hand puts it on the back, so a chestplate stays on. */
@Mixin(Equippable.class)
public class EquippableMixin {
    @ModifyExpressionValue(method = "swapWithEquipmentSlot", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/item/equipment/Equippable;slot:Lnet/minecraft/world/entity/EquipmentSlot;"))
    private EquipmentSlot elysium$back(EquipmentSlot slot, @Local(argsOnly = true) ItemStack inHand, @Share("to") LocalRef<EquipmentSlot> to) {
        // decided once: by the time the slot is filled the stack in the hand is already empty
        if (to.get() == null) to.set(BackSlot.borrowed(inHand) ? BackSlot.SLOT : slot);
        return to.get();
    }
}
