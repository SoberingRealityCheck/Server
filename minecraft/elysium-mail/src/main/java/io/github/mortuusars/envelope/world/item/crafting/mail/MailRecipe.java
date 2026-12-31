package io.github.mortuusars.envelope.world.item.crafting.mail;

import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.core.NonNullList;
import java.util.List;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.item.component.PackageContents;
import io.github.mortuusars.envelope.world.mail.address.type.ServiceAddress;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

public interface MailRecipe extends Recipe<MailRecipeInput> {
    ServiceAddress getAddress();

    @Override
    default @NotNull RecipeType<MailRecipe> getType() {
        return Envelope.RecipeTypes.MAILING.get();
    }

    @Override
    default boolean isSpecial() {
        return true;
    }

    /**
     * Whether the crafting should only be done one time per delivery.<br>
     * Some recipes (and their side effects) could get out of control when multiple is allowed (like letter broadcasting).
     */
    default boolean isOneCraftPerDelivery() {
        return false;
    }

    default Optional<Component> getInfo() {
        return Optional.empty();
    }

    /** What the recipe makes, for display. */
    ItemStack getResultItem();

    List<Ingredient> getIngredients();

    @Override
    default boolean showNotification() {
        return false;
    }

    @Override
    default String group() {
        return "";
    }

    @Override
    default @NotNull PlacementInfo placementInfo() {
        return PlacementInfo.create(getIngredients());
    }

    @Override
    default @NotNull RecipeBookCategory recipeBookCategory() {
        return RecipeBookCategories.CRAFTING_MISC;
    }

    default NonNullList<ItemStack> getRemainingItems(MailRecipeInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        for (int slot = 0; slot < remaining.size(); slot++) {
            ItemStackTemplate remainder = input.getItem(slot).getItem().getCraftingRemainder();
            if (remainder != null) {
                remaining.set(slot, remainder.create());
            }
        }
        return remaining;
    }

    default float getExperience() {
        return 0f;
    }

    default int getExperiencePoints() {
        float xp = getExperience();
        int points = Mth.floor(xp);
        float remainder = Mth.frac(xp);
        if (remainder != 0.0F && Math.random() < remainder) {
            points++;
        }
        return points;
    }

    // --

    @Override
    default boolean matches(MailRecipeInput input, Level level) {
        if (input.ingredientCount() != getIngredients().size()) {
            return false;
        }
        return input.size() == 1 && getIngredients().size() == 1
              ? getIngredients().getFirst().test(input.getItem(0))
              : input.stackedContents().canCraft(this, null);
    }

    /**
     * Regular result assemble method. Does not mutate world state. Can be called as many times as needed.
     */
    @Override
    default @NotNull ItemStack assemble(MailRecipeInput input) {
        return getResultItem().copy();
    }

    /**
     * Special assemble method, that allows performing extra actions, that could potentially mutate the world state.<br>
     * - This method should be called only once per craft, when the crafting is guaranteed.<br>
     * - Should return the same item "shape" (type, count), as {@link MailRecipe#assemble(MailRecipeInput)},
     * to make sure the crafting works properly. Components can be different.
     */
    default @NotNull ItemStack assembleWithSideEffects(MailRecipeInput input) {
        return assemble(input);
    }
}
