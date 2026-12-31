package dev.elysium.crafting;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Our crafting tables. Each has its own pages of the recipe book (five at most, or their tabs hang below it), and a page belongs to one table. */
public enum Station {
    /** Shown as Engineering Bench; its id keeps the first name, so tables that stand somewhere stay. */
    ENGINEERING("engineering_table", "engineering", List.of("machines", "logistics", "building", "parts", "gadgets"),
            box(0, 10, 0, 16, 12, 16), box(.5, 0, .5, 4.5, 10, 4.5), box(11.5, 0, .5, 15.5, 10, 4.5), box(.5, 0, 11.5, 4.5, 10, 15.5), box(11.5, 0, 11.5, 15.5, 10, 15.5),
            box(2, 4, 1.5, 8, 10, 14), box(8, 2.5, 2, 14, 7, 14), box(5.5, 12, 6, 15.5, 14, 10), box(5.5, 12, 10, 15.5, 16, 13.5), box(1, 12, 1, 4, 15, 5)),
    AVIATION("aviation_station", "aviation", List.of("airships", "flight"),
            box(0, 8, 0, 16, 10, 16), box(.7, 0, .7, 3.3, 8, 15.3), box(12.7, 0, .7, 15.3, 8, 15.3), box(3.3, 2.6, 4, 12.7, 6, 12), box(3, 10, 9.5, 13, 20, 13), box(1, 10, 1.5, 11, 12.5, 5)),
    MECH("mech_workshop", "mechs", List.of("mechs", "mech_gear", "vehicles"),
            box(0, 9, 0, 16, 12, 16), box(1, 0, 1, 15, 9, 15), box(8.5, 12, 8, 14.5, 14.5, 14), box(9.5, 14.5, 6.5, 13.5, 21, 13), box(1.5, 12, 8.5, 6.5, 15, 13.5));

    public final String path, key;
    public final Map<String, RecipeBookCategory> pages = new LinkedHashMap<>();
    public final Map<Direction, VoxelShape> shapes;
    public final MenuType<StationMenu> menu = new MenuType<>((id, inventory) -> new StationMenu(this, id, inventory), FeatureFlags.VANILLA_SET);
    private Block block;
    private Item item;

    Station(String path, String key, List<String> pages, VoxelShape... boxes) {
        this.path = path;
        this.key = key;
        pages.forEach(page -> this.pages.put(page, new RecipeBookCategory()));
        VoxelShape all = Shapes.empty();
        for (VoxelShape box : boxes) all = Shapes.or(all, box);
        shapes = Shapes.rotateHorizontal(all);
    }

    private static VoxelShape box(double x0, double y0, double z0, double x1, double y1, double z1) { return Block.box(x0, y0, z0, x1, y1, z1); }

    /** The table with this page in its book, or null. */
    public static Station of(String page) {
        for (Station station : values()) if (station.pages.containsKey(page)) return station;
        return null;
    }

    public Block block() { return block; }
    public Item item() { return item; }
    public Component title() { return Component.translatable("container.elysium_crafting." + key); }

    void register() {
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, ElysiumCrafting.id(path));
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, ElysiumCrafting.id(path));
        block = Registry.register(BuiltInRegistries.BLOCK, blockKey, new StationBlock(this, BlockBehaviour.Properties.ofFullCopy(Blocks.CRAFTING_TABLE).noOcclusion().setId(blockKey)));
        item = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
        Registry.register(BuiltInRegistries.MENU, ElysiumCrafting.id(key), menu);
        pages.forEach((name, category) -> Registry.register(BuiltInRegistries.RECIPE_BOOK_CATEGORY, ElysiumCrafting.id(name), category));
    }
}
