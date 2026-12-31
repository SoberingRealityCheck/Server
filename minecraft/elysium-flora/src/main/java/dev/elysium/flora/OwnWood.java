package dev.elysium.flora;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.type.BlockSetTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.block.type.WoodTypeBuilder;
import net.fabricmc.fabric.api.registry.CompostableRegistry;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.registry.StrippableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TintedParticleLeavesBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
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
        List<Block> built = List.copyOf(building);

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

    private Block block(String name, Function<BlockBehaviour.Properties, Block> make, Block like, MapColor color, int ignite, int burn) {
        Identifier id = id(name);
        BlockBehaviour.Properties p = BlockBehaviour.Properties.ofFullCopy(like).setId(ResourceKey.create(Registries.BLOCK, id));
        if (color != null) p.mapColor(color);
        Block block = Registry.register(BuiltInRegistries.BLOCK, id, make.apply(p));
        Item.Properties item = new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix();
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
