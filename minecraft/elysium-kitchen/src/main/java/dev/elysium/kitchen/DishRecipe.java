package dev.elysium.kitchen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.UseRemainder;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * One way of cooking, open to anything in the larder: "vessel" goes in once, the rest is up to the cook. The same class shows
 * a named dish in the recipe book ("signature"): that page lists what makes it, and matches the same dish.
 *
 * <p>Recipes are tried in the order of their ids, and these start with zz, so Matcha's own always come first.
 */
record DishRecipe(Method method, Ingredient vessel, List<Ingredient> shown, String signature, ItemStackTemplate result) implements CraftingRecipe {
    private static final Codec<Method> METHOD = Codec.STRING.xmap(s -> Method.valueOf(s.toUpperCase(java.util.Locale.ROOT)), Method::id);
    static final MapCodec<DishRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            METHOD.fieldOf("method").forGetter(DishRecipe::method),
            Ingredient.CODEC.fieldOf("vessel").forGetter(DishRecipe::vessel),
            Ingredient.CODEC.listOf(1, 8).fieldOf("shown").forGetter(DishRecipe::shown),
            Codec.STRING.optionalFieldOf("signature", "").forGetter(DishRecipe::signature),
            ItemStackTemplate.CODEC.fieldOf("result").forGetter(DishRecipe::result)).apply(i, DishRecipe::new));
    static final StreamCodec<RegistryFriendlyByteBuf, DishRecipe> STREAM = StreamCodec.composite(
            ByteBufCodecs.fromCodec(METHOD), DishRecipe::method, Ingredient.CONTENTS_STREAM_CODEC, DishRecipe::vessel,
            Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()), DishRecipe::shown, ByteBufCodecs.STRING_UTF8, DishRecipe::signature,
            ItemStackTemplate.STREAM_CODEC, DishRecipe::result, DishRecipe::new);
    static final RecipeSerializer<DishRecipe> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM);

    /** What is in the grid besides the vessel, or null if it makes no dish. */
    private List<Larder.Food> foods(CraftingInput input) {
        // What sweetens a cake is part of it, and not what it comes in.
        boolean eaten = method == Method.TRAIL_CAKE;
        int more = eaten ? 0 : 1;
        if (input.ingredientCount() < method.least + more || input.ingredientCount() > method.most + more) return null;
        List<Larder.Food> out = new ArrayList<>();
        boolean vessel = false;
        for (ItemStack stack : input.items()) {
            if (stack.isEmpty()) continue;
            if (!vessel && this.vessel.test(stack) && holds(stack)) {
                vessel = true;
                if (!eaten) continue;
            }
            Larder.Food food = method == Method.SKEWER ? Larder.roasted(stack) : Larder.of(stack);
            if (food == null) return null;
            out.add(food);
        }
        return vessel && method.takes(out) ? out : null;
    }

    /** Tea is made in water, not in whatever potion is at hand. */
    private static boolean holds(ItemStack vessel) {
        return !vessel.is(Items.POTION) || vessel.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.WATER);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        List<Larder.Food> foods = foods(input);
        if (foods == null) return false;
        Signature s = Signature.of(method, foods);
        return signature.isEmpty() || s != null && s.id().equals(signature);
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        List<Larder.Food> foods = foods(input);
        if (foods == null) return ItemStack.EMPTY;
        ItemStack dish = method.make(foods, Signature.of(method, foods));
        return method == Method.SKEWER ? RoastRecipe.raw(dish) : dish;
    }

    /** Jars and bottles of jam, milk or chocolate come back empty. The water bottle is what the tea is served in. */
    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> out = CraftingRecipe.super.getRemainingItems(input);
        for (int i = 0; i < out.size(); i++) {
            ItemStack in = input.getItem(i);
            UseRemainder left = in.get(DataComponents.USE_REMAINDER);
            if (out.get(i).isEmpty() && left != null && !in.is(Items.POTION)) out.set(i, left.convertInto().create());
            // Create's tea hands its bottle back in its own code, and only to whoever drinks it.
            else if (out.get(i).isEmpty() && BuiltInRegistries.ITEM.getKey(in.getItem()).toString().equals("create:builders_tea")) out.set(i, new ItemStack(Items.GLASS_BOTTLE));
        }
        return out;
    }

    @Override
    public List<RecipeDisplay> display() {
        List<SlotDisplay> slots = new ArrayList<>(List.of(vessel.display()));
        for (Ingredient i : shown) slots.add(i.display());
        return List.of(new ShapelessCraftingRecipeDisplay(slots, new SlotDisplay.ItemStackSlotDisplay(result), new SlotDisplay.ItemSlotDisplay(Items.CRAFTING_TABLE)));
    }

    @Override
    public PlacementInfo placementInfo() {
        List<Ingredient> all = new ArrayList<>(List.of(vessel));
        all.addAll(shown);
        return PlacementInfo.create(all);
    }

    @Override public boolean showNotification() { return true; }
    @Override public String group() { return ""; }
    @Override public CraftingBookCategory category() { return CraftingBookCategory.MISC; }
    @Override public RecipeSerializer<DishRecipe> getSerializer() { return SERIALIZER; }
}
