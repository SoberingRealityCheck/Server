package dev.elysium.crafting.client;

import dev.elysium.crafting.ElysiumCrafting;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent.TabInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.ExtendedRecipeBookCategory;

public final class ElysiumCraftingClient implements ClientModInitializer {
    /** The page with everything on it, which the client puts together itself. */
    public static final ExtendedRecipeBookCategory ALL = new ExtendedRecipeBookCategory() {};

    @Override public void onInitializeClient() {
        MenuScreens.register(ElysiumCrafting.MENU, EngineeringScreen::new);
    }

    public static List<TabInfo> tabs() {
        List<TabInfo> tabs = new ArrayList<>();
        tabs.add(new TabInfo(new ItemStack(Items.COMPASS), Optional.empty(), ALL));
        ElysiumCrafting.TABS.forEach((name, category) -> tabs.add(new TabInfo(new ItemStack(switch (name) {
            case "machines" -> icon("create:cogwheel", Items.PISTON);
            case "logistics" -> icon("create:andesite_funnel", Items.HOPPER);
            case "building" -> icon("create:copper_shingles", Items.BRICKS);
            case "airships" -> icon("aeronautics:andesite_propeller", Items.FEATHER);
            default -> icon("create:andesite_alloy", Items.IRON_INGOT);
        }), Optional.empty(), category)));
        return tabs;
    }

    private static Item icon(String id, Item otherwise) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElse(otherwise);
    }
}
