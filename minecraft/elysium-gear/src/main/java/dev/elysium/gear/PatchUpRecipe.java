package dev.elysium.gear;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Objects;

/**
 * Two worn pieces of the same kind make one better piece, for items in {@link #ITEMS}.
 * Matcha turns vanilla's version off, because that builds a bare item: Matcha's name, armor and look would be lost.
 * This one starts from a copy of the better piece instead.
 */
public final class PatchUpRecipe extends CustomRecipe {
    public static final TagKey<Item> ITEMS = TagKey.create(Registries.ITEM, ElysiumGear.id("patch_up"));
    private static final PatchUpRecipe INSTANCE = new PatchUpRecipe();
    public static final RecipeSerializer<PatchUpRecipe> SERIALIZER =
            new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));

    static void register() {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, ElysiumGear.id("patch_up"), SERIALIZER);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        if (input.ingredientCount() != 2) return false;
        List<ItemStack> pair = pair(input);
        if (pair.size() != 2) return false;
        ItemStack a = pair.get(0), b = pair.get(1);
        // tattered and sturdy leather are the same item with a different look, and don't mix
        return a.is(ITEMS) && b.is(a.getItem()) && a.isDamageableItem() && b.isDamageableItem()
                && Objects.equals(a.get(DataComponents.ITEM_MODEL), b.get(DataComponents.ITEM_MODEL));
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        List<ItemStack> pair = pair(input);
        if (pair.size() != 2) return ItemStack.EMPTY;
        // a piece from before Matcha's stats has a lower maximum, so the higher one is the base
        boolean swap = pair.get(1).getMaxDamage() > pair.get(0).getMaxDamage();
        ItemStack base = pair.get(swap ? 1 : 0), other = pair.get(swap ? 0 : 1);

        ItemStack result = base.copy();
        int max = base.getMaxDamage();
        int left = max - base.getDamageValue() + other.getMaxDamage() - other.getDamageValue() + max * 5 / 100;
        result.setDamageValue(Math.max(max - left, 0));
        if (!base.has(DataComponents.DYED_COLOR) && other.has(DataComponents.DYED_COLOR))
            result.set(DataComponents.DYED_COLOR, other.get(DataComponents.DYED_COLOR));

        // As in vanilla, added enchantments are lost and curses stay. What both pieces have (Matcha's built-in ones) stays too.
        var mine = EnchantmentHelper.getEnchantmentsForCrafting(base);
        var theirs = EnchantmentHelper.getEnchantmentsForCrafting(other);
        EnchantmentHelper.updateEnchantments(result, all -> {
            for (var e : mine.keySet())
                if (!e.is(EnchantmentTags.CURSE)) all.set(e, Math.min(mine.getLevel(e), theirs.getLevel(e)));
            for (var e : theirs.keySet())
                if (e.is(EnchantmentTags.CURSE)) all.upgrade(e, theirs.getLevel(e));
        });
        return result;
    }

    private static List<ItemStack> pair(CraftingInput input) {
        return input.items().stream().filter(s -> !s.isEmpty()).toList();
    }

    @Override
    public RecipeSerializer<PatchUpRecipe> getSerializer() { return SERIALIZER; }
}
