package dev.elysium.kitchen;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;

import java.util.List;

/** A raw skewer carries the dish it will be, and the fire only takes it out. */
final class RoastRecipe {
    static ItemStack raw(ItemStack dish) {
        ItemStack out = new ItemStack(ElysiumKitchen.RAW_SKEWER);
        out.set(ElysiumKitchen.BECOMES, ItemStackTemplate.fromNonEmptyStack(dish));
        out.set(DataComponents.ITEM_NAME, Component.literal("Raw " + dish.getHoverName().getString()));
        // What is on it, as the finished dish has it, and that it isn't finished.
        List<Component> lines = dish.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines();
        out.set(DataComponents.LORE, new ItemLore(List.of(Flavor.line(Component.translatable("tooltip.elysium_kitchen.roast"), 0xaaaaaa), lines.getLast())));
        out.set(DataComponents.CUSTOM_MODEL_DATA, dish.get(DataComponents.CUSTOM_MODEL_DATA));
        return out;
    }

    private static ItemStack done(ItemStack raw, ItemStack otherwise) {
        ItemStackTemplate dish = raw.get(ElysiumKitchen.BECOMES);
        return dish == null ? otherwise : dish.create();
    }

    static final class Campfire extends CampfireCookingRecipe {
        static final RecipeSerializer<CampfireCookingRecipe> SERIALIZER = new RecipeSerializer<>(
                AbstractCookingRecipe.<CampfireCookingRecipe>cookingMapCodec(Campfire::new, 300), AbstractCookingRecipe.<CampfireCookingRecipe>cookingStreamCodec(Campfire::new));
        Campfire(Recipe.CommonInfo c, CookingBookInfo b, Ingredient i, ItemStackTemplate r, float xp, int time) { super(c, b, i, r, xp, time); }
        @Override public ItemStack assemble(SingleRecipeInput in) { return done(in.item(), super.assemble(in)); }
        @Override public RecipeSerializer<CampfireCookingRecipe> getSerializer() { return SERIALIZER; }
    }

    static final class Oven extends SmeltingRecipe {
        static final RecipeSerializer<SmeltingRecipe> SERIALIZER = new RecipeSerializer<>(
                AbstractCookingRecipe.<SmeltingRecipe>cookingMapCodec(Oven::new, 200), AbstractCookingRecipe.<SmeltingRecipe>cookingStreamCodec(Oven::new));
        Oven(Recipe.CommonInfo c, CookingBookInfo b, Ingredient i, ItemStackTemplate r, float xp, int time) { super(c, b, i, r, xp, time); }
        @Override public ItemStack assemble(SingleRecipeInput in) { return done(in.item(), super.assemble(in)); }
        @Override public RecipeSerializer<SmeltingRecipe> getSerializer() { return SERIALIZER; }
    }

    static final class Smoker extends SmokingRecipe {
        static final RecipeSerializer<SmokingRecipe> SERIALIZER = new RecipeSerializer<>(
                AbstractCookingRecipe.<SmokingRecipe>cookingMapCodec(Smoker::new, 100), AbstractCookingRecipe.<SmokingRecipe>cookingStreamCodec(Smoker::new));
        Smoker(Recipe.CommonInfo c, CookingBookInfo b, Ingredient i, ItemStackTemplate r, float xp, int time) { super(c, b, i, r, xp, time); }
        @Override public ItemStack assemble(SingleRecipeInput in) { return done(in.item(), super.assemble(in)); }
        @Override public RecipeSerializer<SmokingRecipe> getSerializer() { return SERIALIZER; }
    }

    private RoastRecipe() {}
}
