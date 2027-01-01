package dev.elysium.gear;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Names what each piece of Carbon Leather can do with an enchantment of its own.
 * The power is the item's own: the enchantment only names it, as on Matcha's gear, and never glints. Whatever a player
 * carries is put right once a second, so older pieces get the name, a grindstone can't keep it off, and an anvil can't
 * pass it to another item.
 */
final class Intrinsic {
    private static final Map<String, Predicate<ItemStack>> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("fathom", s -> piece(s, EquipmentSlot.HEAD));
        NAMES.put("cliffhanger", s -> piece(s, EquipmentSlot.CHEST));
        NAMES.put("undertow", s -> piece(s, EquipmentSlot.LEGS));
        NAMES.put("sidewinder", s -> piece(s, EquipmentSlot.FEET));
        NAMES.put("ricochet", s -> piece(s, EquipmentSlot.FEET));
    }

    private Intrinsic() {}

    private static boolean piece(ItemStack stack, EquipmentSlot slot) {
        return CarbonLeather.is(stack) && stack.get(DataComponents.EQUIPPABLE).slot() == slot;
    }

    private static boolean stays(Component line) {
        return !line.getString().isEmpty() && !(line.getContents() instanceof TranslatableContents t && t.getKey().startsWith("item.elysium_gear."));
    }

    static void register() {
        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            for (ServerPlayer p : level.players()) if (p.tickCount % 20 == 0) check(p);
        });
    }

    private static void check(ServerPlayer p) {
        Inventory carried = p.getInventory();
        var all = p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        NAMES.forEach((name, has) -> all.get(ResourceKey.create(Registries.ENCHANTMENT, ElysiumGear.id(name))).ifPresent(e -> {
            for (int i = 0; i < carried.getContainerSize(); i++) name(carried.getItem(i), e, has);
        }));
    }

    private static void name(ItemStack stack, Holder<Enchantment> e, Predicate<ItemStack> has) {
        if (stack.isEmpty()) return;
        boolean wanted = has.test(stack);
        if (wanted == (EnchantmentHelper.getItemEnchantmentLevel(e, stack) > 0)) return;
        EnchantmentHelper.updateEnchantments(stack, names -> names.set(e, wanted ? 1 : 0));
        if (wanted) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
            stack.set(DataComponents.RARITY, Rarity.UNCOMMON);      // the game raises it one step for the enchantment: the name keeps its color
            ItemLore lore = stack.get(DataComponents.LORE);                  // older pieces explained themselves here
            if (lore != null) stack.set(DataComponents.LORE, new ItemLore(lore.lines().stream().filter(Intrinsic::stays).toList()));
        }
    }
}
