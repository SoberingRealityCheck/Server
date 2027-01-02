package dev.elysium.combat;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Names the halberds' wide cut with an enchantment of their own.
 * The power is the item's own: the enchantment only names it, as on Matcha's gear, and never glints. Whatever a player
 * carries is put right once a second, so older pieces get the name, a grindstone can't keep it off, and an anvil can't
 * pass it to another item.
 */
final class Intrinsic {
    private static final Map<String, Predicate<ItemStack>> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("reaping", Spears::halberd);
    }

    private Intrinsic() {}

    static void register() {
        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            for (ServerPlayer p : level.players()) if (p.tickCount % 20 == 0) check(p);
        });
    }

    private static void check(ServerPlayer p) {
        Inventory carried = p.getInventory();
        var all = p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        NAMES.forEach((name, has) -> all.get(ResourceKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(ElysiumCombat.ID, name))).ifPresent(e -> {
            for (int i = 0; i < carried.getContainerSize(); i++) name(carried.getItem(i), e, has);
        }));
    }

    private static void name(ItemStack stack, Holder<Enchantment> e, Predicate<ItemStack> has) {
        if (stack.isEmpty()) return;
        boolean wanted = has.test(stack);
        if (wanted == (EnchantmentHelper.getItemEnchantmentLevel(e, stack) > 0)) return;
        EnchantmentHelper.updateEnchantments(stack, names -> names.set(e, wanted ? 1 : 0));
        if (wanted) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
    }
}
