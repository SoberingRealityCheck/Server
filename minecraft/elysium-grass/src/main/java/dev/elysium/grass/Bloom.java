package dev.elysium.grass;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which wildflowers are out. The months of each region's flowers are in regions.json, from db/seasons/bloom.yaml. Out of
 * bloom, a flower is drawn as a tuft: green leaves before it opens, a dry stalk after. One two blocks tall keeps its height
 * (Tall). The block stays what it is.
 */
final class Bloom {
    /** Months by which one plant is ahead of or behind its neighbours, so a meadow opens and fades plant by plant. */
    private static final float SPREAD = 0.7F;
    /** Months before opening in which the leaves are up. */
    private static final float LEAVES = 2F;
    /** Months before opening in which a shrub comes into leaf, and months it keeps them. */
    private static final float BUDS = 1.5F, LEAFY = 7.5F;
    /** The middle of the first solar term, 12 February, in months from new year. */
    private static final float FIRST_TERM = 1.36F;
    /** Shrubs that keep their leaves, so losing the flowers would change their shape. */
    private static final Set<Block> SHRUBS = Set.of(Blocks.AZALEA, Blocks.FLOWERING_AZALEA, Blocks.BUSH, Blocks.FIREFLY_BUSH, Blocks.FERN, Blocks.LARGE_FERN,
            Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.SHORT_DRY_GRASS, Blocks.TALL_DRY_GRASS);
    private static final ConcurrentHashMap<Block, String> NAMES = new ConcurrentHashMap<>();

    enum Look { FLOWER, LEAVES, STALK }

    private Bloom() {}

    static boolean flower(BlockState state) {
        return !SHRUBS.contains(state.getBlock()) && (state.is(BlockTags.FLOWERS) || Region.FLOWERS.contains(name(state.getBlock())));
    }

    /** @param root the plant's lower block */
    static Look look(BlockState state, BlockPos root, Holder<Biome> biome) {
        if (!ElysiumGrass.settings.bloom || !ElysiumGrass.settings.grows() || biome == null || !flower(state)) return Look.FLOWER;
        float[][] times = biome.unwrapKey().map(k -> Region.of(k.identifier()).bloom(name(state.getBlock()))).orElse(null);
        if (times == null) return Look.FLOWER;
        float now = now(root.getX(), root.getZ());
        float wait = 12F;
        boolean leafy = false;
        for (float[] time : times) {
            if (time[1] - time[0] >= 12F) return Look.FLOWER;
            float since = ((now - time[0]) % 12F + 12F) % 12F;
            if (since < time[1] - time[0]) return Look.FLOWER;
            wait = Math.min(wait, 12F - since);
            leafy |= (since + BUDS) % 12F < LEAFY;
        }
        if (Tall.is(state) && Tall.shrub(state)) return leafy ? Look.LEAVES : Look.STALK;
        return wait < LEAVES ? Look.LEAVES : Look.STALK;
    }

    /** The time of year in months. */
    static float now() {
        return FIRST_TERM + Seasons.term() / 2F;
    }

    /** The time of year in months for the plant at a place. */
    static float now(int x, int z) {
        return now() + SPREAD * (2F * Meadow.hash(x, z, 1300) - 1F);
    }

    static boolean within(float[] time, float now) {
        return time[1] - time[0] >= 12F || ((now - time[0]) % 12F + 12F) % 12F < time[1] - time[0];
    }

    static String name(Block block) {
        return NAMES.computeIfAbsent(block, b -> BuiltInRegistries.BLOCK.getKey(b).toString());
    }

    static BlockState stalk() {
        return Blocks.SHORT_DRY_GRASS.defaultBlockState();
    }

    static BlockStateModel model(BlockState state) {
        return Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
    }
}
