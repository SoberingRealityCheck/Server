package dev.elysium.gear;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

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
    /** In step with tools/gen_data.py: raise both when a recipe's numbers change, and the pieces players own follow. */
    private static final int VERSION = 2;
    private static final Map<EquipmentSlot, String> PIECES = Map.of(EquipmentSlot.HEAD, "mask", EquipmentSlot.CHEST, "pauldron",
            EquipmentSlot.LEGS, "trousers", EquipmentSlot.FEET, "boots");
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

    /**
     * Brings a piece made by an older recipe up to today's: uses, step, names. Wear, dye, trim and enchantments stay, as when
     * smithing. Then the enchantments waiting on a new piece take hold, each as Matcha does it: the higher level wins.
     */
    private static void update(ItemStack stack, MinecraftServer server) {
        if (!CarbonLeather.is(stack)) return;
        if (stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getIntOr("elysium_version", 1) < VERSION) {
            String piece = PIECES.get(stack.get(DataComponents.EQUIPPABLE).slot());
            server.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, ElysiumGear.id("carbon_leather_" + piece))).ifPresent(r -> {
                if (r.value() instanceof SmithingTransformRecipe smithing)
                    stack.applyComponents(smithing.assemble(new SmithingRecipeInput(ItemStack.EMPTY, new ItemStack(stack.getItem()), ItemStack.EMPTY)).getComponentsPatch());
            });
        }
        ItemEnchantments waiting = stack.remove(DataComponents.STORED_ENCHANTMENTS);
        if (waiting != null) EnchantmentHelper.updateEnchantments(stack, now -> waiting.entrySet().forEach(e -> now.upgrade(e.getKey(), e.getIntValue())));
    }

    static void register() {
        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            for (ServerPlayer p : level.players()) if (p.tickCount % 20 == 0) check(p);
        });
    }

    private static void check(ServerPlayer p) {
        Inventory carried = p.getInventory();
        for (int i = 0; i < carried.getContainerSize(); i++) update(carried.getItem(i), p.level().getServer());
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
    }
}
