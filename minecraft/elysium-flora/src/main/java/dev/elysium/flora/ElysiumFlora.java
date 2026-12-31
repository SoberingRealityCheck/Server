package dev.elysium.flora;

import dev.elysium.flora.worldgen.BranchStubsDecorator;
import dev.elysium.flora.worldgen.ConnectThinLogsDecorator;
import dev.elysium.flora.worldgen.LeafTonesDecorator;
import dev.elysium.flora.worldgen.MultiStemTrunkPlacer;
import dev.elysium.flora.worldgen.TemplateTreeFeature;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.registry.CompostableRegistry;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TintedParticleLeavesBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.levelgen.feature.trunkplacers.TrunkPlacerType;

/**
 * Thin logs (6 px, six-way connected) for the vanilla woods and the flora mods' natural ones, and the tree pieces that build thin-trunk trees:
 * the multi_stem trunk placer, and the connect_thin_logs and branch_stubs tree decorators. Leaf tones: every leaf
 * block gets a `tone` property (LeafTone) that the client turns into a shade of its tint, set by the leaf_tones
 * decorator.
 * Trees themselves are data: data/elysium_flora/worldgen/configured_feature/.
 */
public final class ElysiumFlora implements ModInitializer {
    public static final String MOD_ID = "elysium_flora";

    /** Vanilla woods with their full logs. Pale oak is left out on purpose: it is the pale garden's alone. */
    private static final Block[][] WOODS = {
            {Blocks.OAK_LOG, Blocks.STRIPPED_OAK_LOG},
            {Blocks.SPRUCE_LOG, Blocks.STRIPPED_SPRUCE_LOG},
            {Blocks.BIRCH_LOG, Blocks.STRIPPED_BIRCH_LOG},
            {Blocks.JUNGLE_LOG, Blocks.STRIPPED_JUNGLE_LOG},
            {Blocks.ACACIA_LOG, Blocks.STRIPPED_ACACIA_LOG},
            {Blocks.DARK_OAK_LOG, Blocks.STRIPPED_DARK_OAK_LOG},
            {Blocks.MANGROVE_LOG, Blocks.STRIPPED_MANGROVE_LOG},
            {Blocks.CHERRY_LOG, Blocks.STRIPPED_CHERRY_LOG},
    };

    /**
     * The flora mods' natural woods, each with its colour on a map. Registered where the mod is loaded, but from oak's
     * properties: that mod may start after this one, so its own logs can't be asked for theirs. Textures, recipes and drops
     * come from its logs (tools/gen_assets.py, MOD_WOODS).
     */
    private record ModWood(String mod, String wood, MapColor bark, MapColor stripped) {}
    private static final List<ModWood> MOD_WOODS = List.of(
            new ModWood("biomesoplenty", "pine", MapColor.COLOR_BROWN, MapColor.SAND),
            new ModWood("biomesoplenty", "fir", MapColor.COLOR_BROWN, MapColor.TERRACOTTA_WHITE),
            new ModWood("biomesoplenty", "willow", MapColor.TERRACOTTA_LIGHT_GREEN, MapColor.TERRACOTTA_LIGHT_GREEN),
            new ModWood("biomesoplenty", "mahogany", MapColor.COLOR_BROWN, MapColor.TERRACOTTA_PINK),
            new ModWood("biomesoplenty", "palm", MapColor.PODZOL, MapColor.TERRACOTTA_YELLOW),
            new ModWood("biomesoplenty", "dead", MapColor.STONE, MapColor.STONE),
            new ModWood("wilderwild", "maple", MapColor.COLOR_BROWN, MapColor.SAND),
            new ModWood("wilderwild", "cypress", MapColor.STONE, MapColor.COLOR_LIGHT_GRAY),
            new ModWood("terrestria", "redwood", MapColor.TERRACOTTA_BROWN, MapColor.COLOR_RED),
            new ModWood("terrestria", "hemlock", MapColor.COLOR_BROWN, MapColor.WOOD),
            new ModWood("terrestria", "yucca_palm", MapColor.PODZOL, MapColor.SAND));

    public static TrunkPlacerType<MultiStemTrunkPlacer> MULTI_STEM;
    public static TreeDecoratorType<ConnectThinLogsDecorator> CONNECT;
    public static TreeDecoratorType<BranchStubsDecorator> BRANCH_STUBS;
    public static TreeDecoratorType<LeafTonesDecorator> LEAF_TONES;

    @Override
    public void onInitialize() {
        List<Block[]> made = new ArrayList<>();
        for (Block[] wood : WOODS) {
            Block log = wood[0], strippedLog = wood[1];
            Block thin = thinLog(log);
            Block thinStripped = thinLog(strippedLog);
            ThinLogBlock.STRIPPED.put(thin, thinStripped);
            made.add(new Block[]{strippedLog, thin, thinStripped});
        }
        for (ModWood wood : MOD_WOODS) {
            if (!FabricLoader.getInstance().isModLoaded(wood.mod)) continue;
            Block thin = thinLog(wood.wood + "_log", Blocks.OAK_LOG, wood.bark);
            Block thinStripped = thinLog("stripped_" + wood.wood + "_log", Blocks.STRIPPED_OAK_LOG, wood.stripped);
            ThinLogBlock.STRIPPED.put(thin, thinStripped);
            made.add(new Block[]{made.getLast()[2], thin, thinStripped}); // after the wood before it: this tab lacks the mod's own log
        }
        Block mapleLeaves = mapleLeaves("maple_leaves"), redMapleLeaves = mapleLeaves("red_maple_leaves");
        CreativeModeTabEvents.modifyOutputEvent(
                ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("building_blocks"))).register(content -> {
            for (Block[] m : made) {
                content.insertAfter(m[0], m[1]);
                content.insertAfter(m[1], m[2]);
            }
        });

        Block sagebrush = shrub("sagebrush"), rabbitbrush = shrub("rabbitbrush"), palmetto = shrub("palmetto"), redEarth = ground("red_earth", Blocks.COARSE_DIRT, MapColor.TERRACOTTA_ORANGE), redRock = ground("red_rock", Blocks.TERRACOTTA, MapColor.TERRACOTTA_ORANGE),
                desertEarth = ground("desert_earth", Blocks.COARSE_DIRT, MapColor.WOOD), stonyDesert = ground("stony_desert", Blocks.COARSE_DIRT, MapColor.DIRT), saltCrust = ground("salt_crust", Blocks.SAND, MapColor.SAND),
                weatheredGranite = ground("weathered_granite", Blocks.GRANITE, MapColor.SAND),
                graniteSand = ground("granite_sand", Blocks.COARSE_DIRT, MapColor.SAND), paleGranite = ground("pale_granite", Blocks.GRANITE, MapColor.SAND);
        CreativeModeTabEvents.modifyOutputEvent(
                ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("natural_blocks"))).register(content -> {
            content.insertAfter(Blocks.CHERRY_LEAVES, mapleLeaves, redMapleLeaves);
            content.accept(sagebrush);
            content.accept(rabbitbrush);
            content.insertAfter(Blocks.COARSE_DIRT, redEarth);
            content.insertAfter(Blocks.COARSE_DIRT, desertEarth);
            content.insertAfter(Blocks.COARSE_DIRT, saltCrust);
            content.insertAfter(Blocks.GRANITE, weatheredGranite);
            content.insertAfter(Blocks.GRANITE, paleGranite);
            content.insertAfter(Blocks.COARSE_DIRT, graniteSand);
            content.insertAfter(Blocks.COARSE_DIRT, stonyDesert);
            content.insertAfter(Blocks.TERRACOTTA, redRock);
        });

        OwnWood.register("aspen", "latillas", "quaking_aspen", MapColor.SAND, MapColor.SAND, MapColor.COLOR_CYAN);
        OwnWood.register("larch", "fretwork", "small_larch", MapColor.TERRACOTTA_BROWN, MapColor.COLOR_ORANGE, MapColor.COLOR_GREEN);
        OwnWood.register("elm", "lattice", "small_elm", MapColor.COLOR_BROWN, MapColor.TERRACOTTA_YELLOW, MapColor.COLOR_RED);
        OwnWood.register("beech", "carving", "small_beech", MapColor.STONE, MapColor.TERRACOTTA_WHITE, MapColor.COLOR_BROWN);

        MULTI_STEM = Registry.register(BuiltInRegistries.TRUNK_PLACER_TYPE, id("multi_stem"),
                make(TrunkPlacerType.class, MultiStemTrunkPlacer.CODEC));
        CONNECT = Registry.register(BuiltInRegistries.TREE_DECORATOR_TYPE, id("connect_thin_logs"),
                make(TreeDecoratorType.class, ConnectThinLogsDecorator.CODEC));
        BRANCH_STUBS = Registry.register(BuiltInRegistries.TREE_DECORATOR_TYPE, id("branch_stubs"),
                make(TreeDecoratorType.class, BranchStubsDecorator.CODEC));
        LEAF_TONES = Registry.register(BuiltInRegistries.TREE_DECORATOR_TYPE, id("leaf_tones"),
                make(TreeDecoratorType.class, LeafTonesDecorator.CODEC));
        Registry.register(BuiltInRegistries.FEATURE, id("template_tree"), new TemplateTreeFeature());
    }

    /** Maple leaves the atlas can tint, green in summer; falling leaves take the same tint. The flora mods' maples are red, orange or yellow all year. */
    private static Block mapleLeaves(String name) {
        Identifier id = id(name);
        Block block = Registry.register(BuiltInRegistries.BLOCK, id, new TintedParticleLeavesBlock(0.01F,
                BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_LEAVES).setId(ResourceKey.create(Registries.BLOCK, id))));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block,
                new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        FlammableBlockRegistry.getDefaultInstance().add(block, 30, 60);
        CompostableRegistry.INSTANCE.add(block, 0.3F);
        return block;
    }

    private static Block shrub(String name) {
        Identifier id = id(name);
        Block block = Registry.register(BuiltInRegistries.BLOCK, id, new SagebrushBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.DEAD_BUSH)
                .offsetType(BlockBehaviour.OffsetType.XZ).setId(ResourceKey.create(Registries.BLOCK, id))));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block,
                new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        FlammableBlockRegistry.getDefaultInstance().add(block, 60, 100);
        return block;
    }

    /**
     * Ground of the red desert, like the block it copies. Red earth copies coarse dirt: plants and trees grow on it, and grass
     * does not spread over it. Red rock copies terracotta, which is too tan for red cliffs, and red terracotta too scarlet.
     * Desert earth is the tan gravel of the Mojave, where every vanilla block reads pink, orange or lemon. Salt crust is a dry lake bed.
     * Weathered granite is the tan rock of desert boulder piles; vanilla granite is pink.
     */
    private static Block ground(String name, Block like, MapColor map) {
        Identifier id = id(name);
        Block block = Registry.register(BuiltInRegistries.BLOCK, id, new Block(BlockBehaviour.Properties.ofFullCopy(like)
                .mapColor(map).setId(ResourceKey.create(Registries.BLOCK, id))));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block,
                new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        return block;
    }

    /** thin_<log path>, e.g. minecraft:stripped_oak_log -> elysium_flora:thin_stripped_oak_log. */
    private static Block thinLog(Block log) {
        return thinLog(BuiltInRegistries.BLOCK.getKey(log).getPath(), log, log.defaultMapColor());
    }

    static Block thinLog(String name, Block like, MapColor map) {
        Identifier id = id("thin_" + name);
        Block block = Registry.register(BuiltInRegistries.BLOCK, id, new ThinLogBlock(
                BlockBehaviour.Properties.ofFullCopy(like)
                        .mapColor(map) // the log's own map colour reads its AXIS, which thin logs lack
                        .noOcclusion().setId(ResourceKey.create(Registries.BLOCK, id))));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block,
                new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));
        FlammableBlockRegistry.getDefaultInstance().add(block, 5, 5);
        return block;
    }

    /**
     * new T(codec) for TrunkPlacerType / TreeDecoratorType. Their constructors are private in the game jar and
     * opened by Fabric API's transitive access wideners at run time; build.sh compiles against the plain jar,
     * so construct by reflection rather than widening the compile classpath.
     */
    @SuppressWarnings("unchecked")
    private static <T> T make(Class<?> type, com.mojang.serialization.MapCodec<?> codec) {
        try {
            var ctor = type.getDeclaredConstructor(com.mojang.serialization.MapCodec.class);
            ctor.setAccessible(true);
            return (T) ctor.newInstance(codec);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot construct " + type.getName(), e);
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
