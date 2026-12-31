package dev.elysium.cloaks;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.equipment.Equippable;

import java.util.List;

public final class CloakItem extends Item {
    public final Cut cut;

    public CloakItem(Cut cut, Properties properties) {
        super(properties.stacksTo(1)
                .component(DataComponents.EQUIPPABLE, Equippable.builder(BackSlot.SLOT)
                        .setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER).setDamageOnHurt(false).build())
                .component(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.elysium_cloaks." + cut.id + ".lore")
                        .withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false))))));
        this.cut = cut;
    }

    /** What this wearer has on, or null. */
    public static Cut worn(LivingEntity wearer) { return cut(BackSlot.get(wearer)); }

    public static Cut cut(ItemStack stack) { return stack.getItem() instanceof CloakItem c ? c.cut : null; }

    public int color(ItemStack stack) { return DyedItemColor.getOrDefault(stack, cut.undyed) & 0xFFFFFF; }

    /** Pieces from the creative menu, which have no weave of their own yet, take one from their colour. */
    public static int weave(ItemStack stack) { return stack.getOrDefault(ElysiumCloaks.WEAVE, 0); }

    public static boolean hoodUp(ItemStack stack) { return cut(stack) == Cut.CLOAK && !stack.getOrDefault(ElysiumCloaks.HOOD_DOWN, false); }

    /** Right-clicking a cloak in an inventory, worn or not, with nothing on the cursor lowers or raises its hood. */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess cursor) {
        if (cut != Cut.CLOAK || action != ClickAction.SECONDARY || !other.isEmpty() || !slot.allowModification(player)) return false;
        if (hoodUp(stack)) stack.set(ElysiumCloaks.HOOD_DOWN, true);
        else stack.remove(ElysiumCloaks.HOOD_DOWN);
        player.playSound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.6F, 1.2F);
        slot.setChanged();
        return true;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity holder, EquipmentSlot slot) {
        if (!stack.has(ElysiumCloaks.WEAVE)) stack.set(ElysiumCloaks.WEAVE, 1 + level.getRandom().nextInt(1 << 20));
    }
}
