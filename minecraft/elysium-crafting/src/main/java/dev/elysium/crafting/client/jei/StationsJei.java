package dev.elysium.crafting.client.jei;

import dev.elysium.crafting.ElysiumCrafting;
import dev.elysium.crafting.Engineering;
import dev.elysium.crafting.Station;
import dev.elysium.crafting.StationMenu;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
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
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;

/** JEI (which only operators have) shows our recipes under the table that makes them, not under the crafting table where they don't work. */
public final class StationsJei implements IModPlugin {
    private static final Map<Station, IRecipeHolderType<CraftingRecipe>> TYPES = new EnumMap<>(Station.class);
    static { for (Station station : Station.values()) TYPES.put(station, IRecipeHolderType.create(ElysiumCrafting.id(station.key))); }

    @Override public Identifier getPluginUid() { return ElysiumCrafting.id("jei"); }

    @Override public void registerCategories(IRecipeCategoryRegistration to) {
        TYPES.keySet().forEach(station -> to.addRecipeCategories(new Page(station, to.getJeiHelpers().getGuiHelper())));
    }

    @Override public void registerRecipes(IRecipeRegistration to) { TYPES.forEach((station, type) -> to.addRecipes(type, made(r -> Engineering.only(r) && Engineering.station(r) == station))); }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration to) { TYPES.forEach((station, type) -> to.addCraftingStation(type, station.block())); }

    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration to) {
        TYPES.forEach((station, type) -> to.addRecipeTransferHandler(StationMenu.class, station.menu, type, 1, 9, 10, 36));
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime) { runtime.getRecipeManager().hideRecipes(RecipeTypes.CRAFTING, made(Engineering::only)); }

    private static List<RecipeHolder<CraftingRecipe>> made(Predicate<RecipeHolder<CraftingRecipe>> which) {
        return Internal.getClientSyncedRecipes().byType(RecipeType.CRAFTING).stream().filter(which).toList();
    }

    private static final class Page extends AbstractRecipeCategory<RecipeHolder<CraftingRecipe>> {
        private final ICraftingGridHelper grid;

        Page(Station station, IGuiHelper gui) {
            super(TYPES.get(station), station.title(), gui.createDrawableItemLike(station.block()), 116, 54);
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
