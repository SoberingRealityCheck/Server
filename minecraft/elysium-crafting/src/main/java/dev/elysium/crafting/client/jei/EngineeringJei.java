package dev.elysium.crafting.client.jei;

import dev.elysium.crafting.ElysiumCrafting;
import dev.elysium.crafting.Engineering;
import dev.elysium.crafting.EngineeringMenu;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.gui.placement.HorizontalAlignment;
import mezz.jei.api.gui.placement.VerticalAlignment;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeHolderType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.common.Internal;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;

/** JEI (which only operators have) shows our recipes under our table, not under the crafting table where they don't work. */
public final class EngineeringJei implements IModPlugin {
    private static final IRecipeHolderType<CraftingRecipe> TYPE = IRecipeHolderType.create(ElysiumCrafting.id("engineering"));

    @Override public Identifier getPluginUid() { return ElysiumCrafting.id("jei"); }

    @Override public void registerCategories(IRecipeCategoryRegistration to) { to.addRecipeCategories(new Page(to.getJeiHelpers().getGuiHelper())); }

    @Override public void registerRecipes(IRecipeRegistration to) { to.addRecipes(TYPE, ours()); }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration to) { to.addCraftingStation(TYPE, ElysiumCrafting.TABLE); }

    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration to) {
        to.addRecipeTransferHandler(EngineeringMenu.class, ElysiumCrafting.MENU, TYPE, 1, 9, 10, 36);
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime) { runtime.getRecipeManager().hideRecipes(RecipeTypes.CRAFTING, ours()); }

    private static List<RecipeHolder<CraftingRecipe>> ours() {
        return Internal.getClientSyncedRecipes().byType(RecipeType.CRAFTING).stream().filter(Engineering::only).toList();
    }

    private static final class Page extends AbstractRecipeCategory<RecipeHolder<CraftingRecipe>> {
        private final ICraftingGridHelper grid;

        Page(IGuiHelper gui) {
            super(TYPE, Component.translatable("container.elysium_crafting.engineering"), gui.createDrawableItemLike(ElysiumCrafting.TABLE), 116, 54);
            grid = gui.createCraftingGridHelper();
        }

        @Override public void setRecipe(IRecipeLayoutBuilder to, RecipeHolder<CraftingRecipe> recipe, IFocusGroup focus) {
            for (var display : recipe.value().display()) {
                grid.createAndSetOutputs(to, display.result());
                switch (display) {
                    case ShapedCraftingRecipeDisplay d -> grid.createAndSetIngredientsFromDisplays(to, d.ingredients(), d.width(), d.height());
                    case ShapelessCraftingRecipeDisplay d -> grid.createAndSetIngredientsFromDisplays(to, d.ingredients(), 0, 0);
                    default -> {}
                }
                return;
            }
        }

        @Override public void createRecipeExtras(IRecipeExtrasBuilder to, RecipeHolder<CraftingRecipe> recipe, IFocusGroup focus) {
            to.addRecipeArrowWidget().setPosition(61, 0, 55, 54, HorizontalAlignment.LEFT, VerticalAlignment.CENTER);
        }

        @Override public Identifier getIdentifier(RecipeHolder<CraftingRecipe> recipe) { return recipe.id().identifier(); }
    }
}
