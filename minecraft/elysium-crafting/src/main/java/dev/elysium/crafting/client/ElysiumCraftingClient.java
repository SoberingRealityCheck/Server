package dev.elysium.crafting.client;

import dev.elysium.crafting.Station;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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
    /** For each table the page with everything on it, which the client puts together itself. */
    public static final Map<Station, ExtendedRecipeBookCategory> ALL = new EnumMap<>(Station.class);
    static { for (Station station : Station.values()) ALL.put(station, new ExtendedRecipeBookCategory() {}); }

    @Override public void onInitializeClient() {
        for (Station station : Station.values()) MenuScreens.register(station.menu, StationScreen::new);
    }

    public static List<TabInfo> tabs(Station station) {
        List<TabInfo> tabs = new ArrayList<>();
        tabs.add(new TabInfo(new ItemStack(Items.COMPASS), Optional.empty(), ALL.get(station)));
        station.pages.forEach((name, category) -> tabs.add(new TabInfo(new ItemStack(switch (name) {
            case "machines" -> icon("create:cogwheel", Items.PISTON);
            case "contraptions" -> icon("simulated:physics_assembler", Items.SLIME_BLOCK);
            case "logistics" -> icon("create:andesite_funnel", Items.HOPPER);
            case "building" -> icon("create:copper_shingles", Items.BRICKS);
            case "airships" -> icon("aeronautics:andesite_propeller", Items.FEATHER);
            case "flight" -> icon("simulated:steering_wheel", Items.CLOCK);
            case "mechs" -> icon("create:mechanical_arm", Items.ARMOR_STAND);
            case "mech_gear" -> icon("create:extendo_grip", Items.CROSSBOW);
            case "vehicles" -> icon("offroad:tire", Items.MINECART);
            default -> icon("create:andesite_alloy", Items.IRON_INGOT);
        }), Optional.empty(), category)));
        return tabs;
    }

    private static Item icon(String id, Item otherwise) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElse(otherwise);
    }
}
