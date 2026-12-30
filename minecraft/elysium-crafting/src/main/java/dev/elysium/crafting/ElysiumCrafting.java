package dev.elysium.crafting;

import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ElysiumCrafting implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("elysium_crafting");

    /** The recipe book's pages at the Engineering Table, top to bottom. */
    public static final Map<String, RecipeBookCategory> TABS = new LinkedHashMap<>();
    static {
        for (String tab : new String[]{"machines", "logistics", "building", "airships", "parts"}) TABS.put(tab, new RecipeBookCategory());
    }

    public static EngineeringTable TABLE;
    public static Item TABLE_ITEM;
    public static final MenuType<EngineeringMenu> MENU = new MenuType<>(EngineeringMenu::new, FeatureFlags.VANILLA_SET);

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_crafting", path); }

    @Override public void onInitialize() {
        ResourceKey<Block> block = ResourceKey.create(Registries.BLOCK, id("engineering_table"));
        ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, id("engineering_table"));
        TABLE = Registry.register(BuiltInRegistries.BLOCK, block, new EngineeringTable(BlockBehaviour.Properties.ofFullCopy(Blocks.CRAFTING_TABLE).noOcclusion().setId(block)));
        TABLE_ITEM = Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(TABLE, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
        Registry.register(BuiltInRegistries.MENU, id("engineering"), MENU);
        TABS.forEach((name, category) -> Registry.register(BuiltInRegistries.RECIPE_BOOK_CATEGORY, id(name), category));
        Engineering.load();
    }
}
