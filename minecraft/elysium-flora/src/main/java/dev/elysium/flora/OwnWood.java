package dev.elysium.flora;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityType;
import net.fabricmc.fabric.api.object.builder.v1.block.type.BlockSetTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.block.type.WoodTypeBuilder;
import net.fabricmc.fabric.api.registry.CompostableRegistry;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.registry.StrippableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.BoatDispenseItemBehavior;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.entity.vehicle.boat.ChestBoat;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.HangingSignItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SignItem;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CeilingHangingSignBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.TintedParticleLeavesBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.material.MapColor;

/**
 * A whole wood of our own, for trees the pack has no wood for. Behaves as birch does. Pictures, models, drops and recipes come
 * from tools/own_woods.py and tools/wood_art.py. Once released, a block here can never be renamed or removed.
 */
final class OwnWood {
    /** The boats of each wood, for the client to draw. */
    static final Map<String, EntityType<Boat>> BOATS = new LinkedHashMap<>();
    static final Map<String, EntityType<ChestBoat>> CHEST_BOATS = new LinkedHashMap<>();

    private final String wood;
    private final List<Block> building = new ArrayList<>();

    /** second: the name of its decorative planks; tree: the configured feature its sapling grows into. */
    static void register(String wood, String second, String tree, MapColor bark, MapColor planksColor, MapColor doorColor) {
        new OwnWood(wood).all(second, tree, bark, planksColor, doorColor);
    }

    private OwnWood(String wood) {
        this.wood = wood;
    }

    private void all(String second, String tree, MapColor bark, MapColor pale, MapColor painted) {
        BlockSetType set = BlockSetTypeBuilder.copyOf(BlockSetType.BIRCH).register(id(wood));
        WoodType type = WoodTypeBuilder.copyOf(WoodType.BIRCH).register(id(wood), set);

        Block log = block(wood + "_log", RotatedPillarBlock::new, Blocks.BIRCH_LOG, bark, 5, 5);
        Block bole = block(wood + "_wood", RotatedPillarBlock::new, Blocks.BIRCH_WOOD, bark, 5, 5);
        Block strippedLog = block("stripped_" + wood + "_log", RotatedPillarBlock::new, Blocks.STRIPPED_BIRCH_LOG, pale, 5, 5);
        Block strippedBole = block("stripped_" + wood + "_wood", RotatedPillarBlock::new, Blocks.STRIPPED_BIRCH_WOOD, pale, 5, 5);
        StrippableBlockRegistry.register(log, strippedLog);
        StrippableBlockRegistry.register(bole, strippedBole);
        Block thin = ElysiumFlora.thinLog(wood + "_log", Blocks.OAK_LOG, bark);
        Block thinStripped = ElysiumFlora.thinLog("stripped_" + wood + "_log", Blocks.STRIPPED_OAK_LOG, pale);
        ThinLogBlock.STRIPPED.put(thin, thinStripped);
        building.add(thin);
        building.add(thinStripped);

        Block planks = block(wood + "_planks", Block::new, Blocks.BIRCH_PLANKS, pale, 5, 20);
        block(wood + "_" + second, Block::new, Blocks.BIRCH_PLANKS, pale, 5, 20);
        block(wood + "_stairs", p -> new StairBlock(planks.defaultBlockState(), p) {}, Blocks.BIRCH_STAIRS, pale, 5, 20);
        block(wood + "_slab", SlabBlock::new, Blocks.BIRCH_SLAB, pale, 5, 20);
        block(wood + "_fence", FenceBlock::new, Blocks.BIRCH_FENCE, bark, 5, 20);
        block(wood + "_fence_gate", p -> new FenceGateBlock(type, p), Blocks.BIRCH_FENCE_GATE, pale, 5, 20);
        block(wood + "_door", p -> new DoorBlock(set, p) {}, Blocks.BIRCH_DOOR, painted, 0, 0);
        block(wood + "_trapdoor", p -> new TrapDoorBlock(set, p) {}, Blocks.BIRCH_TRAPDOOR, painted, 0, 0);
        block(wood + "_pressure_plate", p -> new PressurePlateBlock(set, p) {}, Blocks.BIRCH_PRESSURE_PLATE, pale, 0, 0);
        block(wood + "_button", p -> new ButtonBlock(set, 30, p) {}, Blocks.BIRCH_BUTTON, null, 0, 0);
        Block shelf = block(wood + "_shelf", ShelfBlock::new, Blocks.BIRCH_SHELF, pale, 30, 20);
        ((FabricBlockEntityType) BlockEntityTypes.SHELF).addValidBlock(shelf);
        List<Block> built = List.copyOf(building);
        signs(type, pale);
        boats();

        Block leaves = block(wood + "_leaves", p -> new TintedParticleLeavesBlock(0.01F, p), Blocks.OAK_LEAVES, null, 30, 60);
        TreeGrower grower = new TreeGrower(ElysiumFlora.MOD_ID + ":" + wood, Optional.empty(),
                Optional.of(ResourceKey.create(Registries.CONFIGURED_FEATURE, id(tree))), Optional.empty());
        Block sapling = block(wood + "_sapling", p -> new SaplingBlock(grower, p) {}, Blocks.BIRCH_SAPLING, null, 0, 0);
        Identifier potted = id("potted_" + wood + "_sapling");
        Registry.register(BuiltInRegistries.BLOCK, potted, new FlowerPotBlock(sapling,
                BlockBehaviour.Properties.ofFullCopy(Blocks.POTTED_BIRCH_SAPLING).setId(ResourceKey.create(Registries.BLOCK, potted))));
        CompostableRegistry.INSTANCE.add(leaves, 0.3F);
        CompostableRegistry.INSTANCE.add(sapling, 0.3F);

        CreativeModeTabEvents.modifyOutputEvent(tab("building_blocks")).register(content ->
                content.insertAfter(Blocks.BIRCH_BUTTON, built.toArray(Block[]::new)));
        CreativeModeTabEvents.modifyOutputEvent(tab("natural_blocks")).register(content -> {
            content.insertAfter(Blocks.BIRCH_LOG, log);
            content.insertAfter(Blocks.BIRCH_LEAVES, leaves);
            content.insertAfter(Blocks.BIRCH_SAPLING, sapling);
        });
    }

    private void signs(WoodType type, MapColor color) {
        Block sign = plain(wood + "_sign", p -> new StandingSignBlock(type, p), Blocks.BIRCH_SIGN, color, null);
        Block wall = plain(wood + "_wall_sign", p -> new WallSignBlock(type, p), Blocks.BIRCH_WALL_SIGN, color, sign);
        Block hanging = plain(wood + "_hanging_sign", p -> new CeilingHangingSignBlock(type, p), Blocks.BIRCH_HANGING_SIGN, color, null);
        Block wallHanging = plain(wood + "_wall_hanging_sign", p -> new WallHangingSignBlock(type, p), Blocks.BIRCH_WALL_HANGING_SIGN, color, hanging);
        ((FabricBlockEntityType) BlockEntityTypes.SIGN).addValidBlock(sign);
        ((FabricBlockEntityType) BlockEntityTypes.SIGN).addValidBlock(wall);
        ((FabricBlockEntityType) BlockEntityTypes.HANGING_SIGN).addValidBlock(hanging);
        ((FabricBlockEntityType) BlockEntityTypes.HANGING_SIGN).addValidBlock(wallHanging);
        Item signItem = item(wood + "_sign", p -> new SignItem(sign, wall, p), new Item.Properties().stacksTo(16).useBlockDescriptionPrefix());
        Item hangingItem = item(wood + "_hanging_sign", p -> new HangingSignItem(hanging, wallHanging, p), new Item.Properties().stacksTo(16).useBlockDescriptionPrefix());
        CreativeModeTabEvents.modifyOutputEvent(tab("functional_blocks")).register(content -> content.insertAfter(Items.BIRCH_HANGING_SIGN, signItem, hangingItem));
    }

    private void boats() {
        Item[] items = new Item[2];
        EntityType<Boat> boat = boat(wood + "_boat", (t, level) -> new Boat(t, level, () -> items[0]));
        EntityType<ChestBoat> chest = boat(wood + "_chest_boat", (t, level) -> new ChestBoat(t, level, () -> items[1]));
        items[0] = item(wood + "_boat", p -> new BoatItem(boat, p), new Item.Properties().stacksTo(1));
        items[1] = item(wood + "_chest_boat", p -> new BoatItem(chest, p), new Item.Properties().stacksTo(1));
        DispenserBlock.registerBehavior(items[0], new BoatDispenseItemBehavior(boat));
        DispenserBlock.registerBehavior(items[1], new BoatDispenseItemBehavior(chest));
        BOATS.put(wood, boat);
        CHEST_BOATS.put(wood, chest);
        CreativeModeTabEvents.modifyOutputEvent(tab("tools_and_utilities")).register(content -> content.insertAfter(Items.BIRCH_CHEST_BOAT, items));
    }

    private static <T extends Entity> EntityType<T> boat(String name, EntityType.EntityFactory<T> make) {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, id(name),
                EntityType.Builder.of(make, MobCategory.MISC).noLootTable().sized(1.375F, 0.5625F).eyeHeight(0.5625F).clientTrackingRange(10).build(key));
    }

    /** A block without an item of its own; a wall form drops and is named as the standing one. */
    private static Block plain(String name, Function<BlockBehaviour.Properties, Block> make, Block like, MapColor color, Block standing) {
        BlockBehaviour.Properties p = BlockBehaviour.Properties.ofFullCopy(like).setId(ResourceKey.create(Registries.BLOCK, id(name))).mapColor(color);
        if (standing != null) p.overrideLootTable(standing.getLootTable()).overrideDescription(standing.getDescriptionId());
        return Registry.register(BuiltInRegistries.BLOCK, id(name), make.apply(p));
    }

    private static Item item(String name, Function<Item.Properties, Item> make, Item.Properties p) {
        return Registry.register(BuiltInRegistries.ITEM, id(name), make.apply(p.setId(ResourceKey.create(Registries.ITEM, id(name)))));
    }

    private Block block(String name, Function<BlockBehaviour.Properties, Block> make, Block like, MapColor color, int ignite, int burn) {
        Identifier id = id(name);
        BlockBehaviour.Properties p = BlockBehaviour.Properties.ofFullCopy(like).setId(ResourceKey.create(Registries.BLOCK, id));
        if (color != null) p.mapColor(color);
        Block block = Registry.register(BuiltInRegistries.BLOCK, id, make.apply(p));
        Item.Properties item = new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix();
        if (block instanceof ShelfBlock) item.component(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        Registry.register(BuiltInRegistries.ITEM, id, block instanceof DoorBlock ? new DoubleHighBlockItem(block, item) : new BlockItem(block, item));
        if (ignite > 0) FlammableBlockRegistry.getDefaultInstance().add(block, ignite, burn);
        building.add(block);
        return block;
    }

    private static ResourceKey<net.minecraft.world.item.CreativeModeTab> tab(String name) {
        return ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace(name));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ElysiumFlora.MOD_ID, path);
    }
}
