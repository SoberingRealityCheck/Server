package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.Set;

/**
 * elysium_atlas:folded_ground. The overworld as the Nether copied it: meadow, woods and cottages, right in
 * shape, rolled over on themselves. The shape is FoldShape's; this turns it into blocks, a chunk at a time.
 */
public final class FoldedGroundFeature extends Feature<NoneFeatureConfiguration> {
    public FoldedGroundFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    private static final ResourceKey<LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/folded_ground"));
    private static final Set<Block> KEEP = Set.of(Blocks.BEDROCK, Blocks.NETHER_BRICKS, Blocks.NETHER_BRICK_FENCE,
            Blocks.NETHER_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CHEST, Blocks.SPAWNER, Blocks.OBSIDIAN, Blocks.NETHER_PORTAL);

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!Atlas.active()) return false;
        WorldGenLevel level = ctx.level();
        int x0 = ctx.origin().getX() & ~15, z0 = ctx.origin().getZ() & ~15;
        FoldShape shape = null;
        for (int c = 0; c < 9 && shape == null; c++) shape = FoldedGrounds.get().at(x0 + c % 3 * 15 / 2, z0 + c / 3 * 15 / 2);
        if (shape == null) return false;

        byte[][] columns = shape.chunk(x0, z0);
        BlockState[] states = states();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int j = 0; j < 16; j++)
            for (int i = 0; i < 16; i++) {
                byte[] col = columns[j * 16 + i];
                if (col == null) continue;
                int x = x0 + i, z = z0 + j, ceil = shape.ceiling(x, z);
                for (int y = FoldShape.Y0; y <= FoldShape.Y1; y++) {
                    byte m = col[y - FoldShape.Y0];
                    p.set(x, y, z);
                    if (m == FoldShape.AIR) {
                        if (y < ceil && !level.getBlockState(p).isAir()) set(level, p, Blocks.AIR.defaultBlockState());
                        continue;
                    }
                    set(level, p, states[m]);
                    if (m == FoldShape.CHEST) RandomizableContainer.setBlockEntityLootTable(level, ctx.random(), p, LOOT);
                    else if (m == FoldShape.FENCE) level.getChunk(p).markPosForPostProcessing(p);
                }
            }
        flock(level, ctx.random(), columns, x0, z0);
        return true;
    }

    /** Now and then a few sheep on the lowest meadow: the copy has animals, too. */
    private static void flock(WorldGenLevel level, RandomSource random, byte[][] columns, int x0, int z0) {
        if (random.nextInt(14) != 0) return;
        int cx = 3 + random.nextInt(10), cz = 3 + random.nextInt(10);
        for (int n = 2 + random.nextInt(3); n > 0; n--) {
            int i = cx + random.nextInt(5) - 2, j = cz + random.nextInt(5) - 2;
            byte[] col = columns[j * 16 + i];
            if (col == null) continue;
            for (int k = 1; k < 30; k++) {
                if (col[k - 1] != FoldShape.GRASS || col[k] == FoldShape.STONE || col[k + 1] != FoldShape.AIR) continue;
                Sheep sheep = EntityTypes.SHEEP.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
                if (sheep == null) break;
                sheep.snapTo(x0 + i + 0.5, FoldShape.Y0 + k, z0 + j + 0.5, random.nextFloat() * 360, 0);
                sheep.finalizeSpawn(level, level.getCurrentDifficultyAt(sheep.blockPosition()), EntitySpawnReason.STRUCTURE, null);
                sheep.setPersistenceRequired();
                level.addFreshEntity(sheep);
                break;
            }
        }
    }

    private static BlockState[] states() {
        BlockState[] s = new BlockState[64];
        s[FoldShape.GRASS] = Blocks.GRASS_BLOCK.defaultBlockState();
        s[FoldShape.MOSS] = Blocks.MOSS_BLOCK.defaultBlockState();
        s[FoldShape.DIRT] = Blocks.DIRT.defaultBlockState();
        s[FoldShape.PATH] = Blocks.COARSE_DIRT.defaultBlockState();
        s[FoldShape.STONE] = Blocks.STONE.defaultBlockState();
        s[FoldShape.GRANITE] = Blocks.GRANITE.defaultBlockState();
        s[FoldShape.CALCITE] = Blocks.CALCITE.defaultBlockState();
        s[FoldShape.ANDESITE] = Blocks.ANDESITE.defaultBlockState();
        s[FoldShape.TUFF] = Blocks.TUFF.defaultBlockState();
        s[FoldShape.ROOTED] = Blocks.ROOTED_DIRT.defaultBlockState();
        s[FoldShape.GOLD] = Blocks.NETHER_GOLD_ORE.defaultBlockState();
        s[FoldShape.QUARTZ] = Blocks.NETHER_QUARTZ_ORE.defaultBlockState();
        s[FoldShape.RAW_GOLD] = Blocks.RAW_GOLD_BLOCK.defaultBlockState();
        s[FoldShape.GLOWSTONE] = Blocks.GLOWSTONE.defaultBlockState();
        Direction.Axis[] axes = {Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z};
        for (int k = 0; k < 3; k++) {
            s[FoldShape.LOG_X + k] = Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, axes[k]);
            s[FoldShape.BIRCH_X + k] = Blocks.BIRCH_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, axes[k]);
        }
        s[FoldShape.LEAVES] = leaves(Blocks.OAK_LEAVES);
        s[FoldShape.BIRCH_LEAVES] = leaves(Blocks.BIRCH_LEAVES);
        s[FoldShape.AZALEA] = leaves(Blocks.AZALEA_LEAVES);
        s[FoldShape.FLOWERING] = leaves(Blocks.FLOWERING_AZALEA_LEAVES);
        s[FoldShape.PLANKS] = Blocks.OAK_PLANKS.defaultBlockState();
        s[FoldShape.ROOF] = Blocks.SPRUCE_PLANKS.defaultBlockState();
        s[FoldShape.CHEST] = Blocks.CHEST.defaultBlockState();
        s[FoldShape.LAMP] = Blocks.OCHRE_FROGLIGHT.defaultBlockState();
        s[FoldShape.FENCE] = Blocks.OAK_FENCE.defaultBlockState();
        s[FoldShape.TUFT] = Blocks.SHORT_GRASS.defaultBlockState();
        s[FoldShape.FERN] = Blocks.FERN.defaultBlockState();
        s[FoldShape.DANDELION] = Blocks.DANDELION.defaultBlockState();
        s[FoldShape.DAISY] = Blocks.OXEYE_DAISY.defaultBlockState();
        s[FoldShape.CORNFLOWER] = Blocks.CORNFLOWER.defaultBlockState();
        s[FoldShape.CARPET] = Blocks.MOSS_CARPET.defaultBlockState();
        s[FoldShape.HANG_ROOTS] = Blocks.HANGING_ROOTS.defaultBlockState();
        s[FoldShape.CAVE_VINE] = Blocks.CAVE_VINES_PLANT.defaultBlockState();
        s[FoldShape.CAVE_VINE_BERRIES] = Blocks.CAVE_VINES_PLANT.defaultBlockState().setValue(BlockStateProperties.BERRIES, true);
        s[FoldShape.CAVE_TIP] = Blocks.CAVE_VINES.defaultBlockState();
        s[FoldShape.CAVE_TIP_BERRIES] = Blocks.CAVE_VINES.defaultBlockState().setValue(BlockStateProperties.BERRIES, true);
        s[FoldShape.VINE_NORTH] = Blocks.VINE.defaultBlockState().setValue(BlockStateProperties.NORTH, true);
        s[FoldShape.VINE_SOUTH] = Blocks.VINE.defaultBlockState().setValue(BlockStateProperties.SOUTH, true);
        s[FoldShape.VINE_EAST] = Blocks.VINE.defaultBlockState().setValue(BlockStateProperties.EAST, true);
        s[FoldShape.VINE_WEST] = Blocks.VINE.defaultBlockState().setValue(BlockStateProperties.WEST, true);
        s[FoldShape.SPORE_BLOSSOM] = Blocks.SPORE_BLOSSOM.defaultBlockState();
        return s;
    }

    private static BlockState leaves(Block b) {
        return b.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
    }

    private static void set(WorldGenLevel level, BlockPos p, BlockState s) {
        if (!KEEP.contains(level.getBlockState(p).getBlock())) level.setBlock(p, s, 2);
    }
}
