package dev.elysium.cloaks;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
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
                        .withStyle(s -> s.withColor(ChatFormatting.WHITE).withItalic(false)), Component.empty()))));
        this.cut = cut;
    }

    /** What this wearer has on, or null. */
    public static Cut worn(LivingEntity wearer) { return cut(BackSlot.get(wearer)); }

    public static Cut cut(ItemStack stack) { return stack.getItem() instanceof CloakItem c ? c.cut : null; }

    public int color(ItemStack stack) { return DyedItemColor.getOrDefault(stack, cut.undyed) & 0xFFFFFF; }

    public static boolean hoodUp(ItemStack stack) { return cut(stack) == Cut.CLOAK && !stack.getOrDefault(ElysiumCloaks.HOOD_DOWN, false); }

    /** Raises or lowers the hood of the cloak they are wearing. */
    public static void hood(Player player, boolean up) {
        ItemStack stack = BackSlot.get(player);
        if (cut(stack) != Cut.CLOAK || hoodUp(stack) == up) return;
        if (up) stack.remove(ElysiumCloaks.HOOD_DOWN);
        else stack.set(ElysiumCloaks.HOOD_DOWN, true);
        player.playSound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.6F, 1.2F);
    }
}
