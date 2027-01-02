package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.Set;

/** elysium_atlas:great_roots. Writes this chunk's columns of a {@link RootSystem} and dresses the ground under it. */
public final class GreatRootsFeature extends Feature<NoneFeatureConfiguration> {
    public GreatRootsFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    private static final ResourceKey<LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/great_roots"));
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!NetherMap.active()) return false;
        WorldGenLevel level = ctx.level();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        byte[] column = new byte[RootSystem.HEIGHT];
        boolean any = false;
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                RootSystem roots = GreatRoots.get().at(x, z);
                if (roots == null || roots.open(x, z) <= 0.4) {
                    HangingLand.column(level, p, x, z, true);
                    if (NetherLand.get().fade(NetherLand.Kind.ROOTS, x, z, 50) > hash(x >> 1, z >> 1, 7)) ground(level, p, x, z);
                }
                if (roots == null) continue;
                any = true;
                if (roots.open(x, z) > 0.4) {
                    ground(level, p, x, z);
                    ceiling(level, p, HangingRoof.at(x, z), x, z);
                }
            }
        for (RootSystem roots : GreatRoots.get().reaching(x0 + 8, z0 + 8)) any |= grow(level, p, roots, column, x0, z0);
        return any;
    }

    /** The wood itself, which stops at no border; the frozen line and the cities are left clear. */
    private static boolean grow(WorldGenLevel level, BlockPos.MutableBlockPos p, RootSystem roots, byte[] column, int x0, int z0) {
        boolean any = false;
        for (int z = z0; z < z0 + 16; z++)
            for (int x = x0; x < x0 + 16; x++) {
                if (IceLine.get().nearest(x, z) != null || HangingCities.get().at(x, z) != null) continue;
                if (!roots.column(x, z, column)) continue;
                any = true;
                for (int y = RootSystem.HEIGHT - 1; y > 0; y--) {          // top down: vines need what they hang from
                    byte m = column[y];
                    if (m == RootSystem.NONE) continue;
                    p.set(x, y, z);
                    BlockState there = level.getBlockState(p);
                    if (KEEP.contains(there.getBlock())) continue;
                    if (m == RootSystem.CHEST) {
                        level.setBlock(p, Blocks.CHEST.defaultBlockState(), 2);
                        RandomizableContainer.setBlockEntityLootTable(level, RandomSource.create(p.asLong()), p.immutable(), LOOT);
                    } else if (m >= RootSystem.VINE && m <= RootSystem.VINE_TIP_LIT) {
                        if (there.isAir()) level.setBlock(p, vine(m), 2);
                    } else if (m == RootSystem.THREAD) {
                        level.setBlock(p, Blocks.HANGING_ROOTS.defaultBlockState(), 2);
                    } else {
                        level.setBlock(p, state(m), 2);
                    }
                }
            }
        return any;
    }

    private static BlockState state(byte m) {
        return switch (m) {
            case RootSystem.BARK -> GreatRootsBlocks.ROOT.defaultBlockState();
            case RootSystem.PALE -> GreatRootsBlocks.HEART.defaultBlockState();
            case RootSystem.RESIN -> Blocks.RESIN_BLOCK.defaultBlockState();
            case RootSystem.AMBER -> Blocks.SHROOMLIGHT.defaultBlockState();
            case RootSystem.MOSS -> Blocks.NETHER_WART_BLOCK.defaultBlockState();
            case RootSystem.SHELF -> Blocks.BROWN_MUSHROOM_BLOCK.defaultBlockState();
            default -> Blocks.AIR.defaultBlockState();
        };
    }

    private static BlockState vine(byte m) {
        boolean berries = m == RootSystem.VINE_LIT || m == RootSystem.VINE_TIP_LIT;
        BlockState s = m == RootSystem.VINE_TIP || m == RootSystem.VINE_TIP_LIT
                ? Blocks.CAVE_VINES.defaultBlockState().setValue(GrowingPlantHeadBlock.AGE, 25)    // grown: it stays this long
                : Blocks.CAVE_VINES_PLANT.defaultBlockState();
        return s.setValue(CaveVines.BERRIES, berries);
    }

    /** Leaf litter and mould over the dry ground, in patches. */
    private static void ground(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z) {
        NetherMap map = NetherMap.get();
        double g = map.ground(x, z);
        if (g < 0.5) return;
        int y = (int) Math.ceil(map.floor(x, z, g)) - 1;
        if (y < NetherMap.LAVA_Y || !level.getBlockState(p.set(x, y + 1, z)).isAir()) return;
        BlockState there = level.getBlockState(p.set(x, y, z));
        if (there.isAir() || KEEP.contains(there.getBlock()) || !there.getFluidState().isEmpty()) return;
        double r = hash(x, z, 1);
        double patch = NetherLand.patch(x, z, 26, 200) + (r - 0.5) * 0.8;
        boolean warped = HangingLand.warped(x, z, r, true);          // the kind of wood that hangs over it
        Block top = patch > 0.2 ? warped ? Blocks.WARPED_NYLIUM : Blocks.CRIMSON_NYLIUM
                : patch > -0.5 ? Blocks.NETHERRACK : patch > -0.9 ? GreatRootsBlocks.ROOT : Blocks.SOUL_SOIL;
        level.setBlock(p, top.defaultBlockState(), 2);
        for (int d = 1; d <= 2; d++)
            if (!KEEP.contains(level.getBlockState(p.set(x, y - d, z)).getBlock())) level.setBlock(p, Blocks.NETHERRACK.defaultBlockState(), 2);
        double plant = hash(x, z, 2);
        p.set(x, y + 1, z);
        if (patch <= 0.2) return;
        if (plant < 0.012) level.setBlock(p, (warped ? Blocks.WARPED_FUNGUS : Blocks.CRIMSON_FUNGUS).defaultBlockState(), 2);
        else if (plant < 0.14) level.setBlock(p, (warped ? Blocks.WARPED_ROOTS : Blocks.CRIMSON_ROOTS).defaultBlockState(), 2);
        else if (warped && plant < 0.2) level.setBlock(p, Blocks.NETHER_SPROUTS.defaultBlockState(), 2);
    }

    /** The rock overhead is bound with roots: mould, hanging threads and clusters of glowing fungus. */
    private static void ceiling(WorldGenLevel level, BlockPos.MutableBlockPos p, int roof, int x, int z) {
        for (int y = roof - 4; y < Math.min(RootSystem.HEIGHT - 1, roof + 10); y++) {
            BlockState there = level.getBlockState(p.set(x, y, z));
            if (there.isAir()) continue;
            if (KEEP.contains(there.getBlock()) || there.is(GreatRootsBlocks.ROOT) || there.is(GreatRootsBlocks.HEART) || !level.getBlockState(p.set(x, y - 1, z)).isAir()) return;
            double patch = NetherLand.patch(x, z, 21, 202) + (hash(x, z, 3) - 0.5);
            double knot = hash(Math.floorDiv(x, 5), Math.floorDiv(z, 5), 4);
            boolean glow = knot < 0.07 && hash(x, z, 5) < 0.45;
            Block skin = glow ? Blocks.SHROOMLIGHT : patch > 0.3 ? GreatRootsBlocks.ROOT : patch > -1.1 ? Blocks.NETHERRACK : Blocks.SOUL_SOIL;
            level.setBlock(p.set(x, y, z), skin.defaultBlockState(), 2);
            if (skin == Blocks.NETHERRACK && hash(x, z, 6) < 0.15) level.setBlock(p.set(x, y - 1, z), HangingLand.vine(true), 2);
            return;
        }
    }

    private static double hash(int x, int z, int salt) {
        return (StarCaverns.mix(x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L) >>> 11) * 0x1.0p-53;
    }
}
