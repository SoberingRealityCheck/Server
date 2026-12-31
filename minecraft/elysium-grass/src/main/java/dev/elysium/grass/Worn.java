package dev.elysium.grass;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Grass that feet have worn. The Roads More Travelled swaps a walked-on grass block for one of its own, which goes through
 * five stages, each with more earth showing, before it turns to dirt. The tufts thin out and stay lower with it.
 */
final class Worn {
    private static final Identifier NAME = Identifier.fromNamespaceAndPath("trmt", "eroded_grass_block");
    /**
     * Cover left at each stage, and how high the grass stands. Closed grass is drawn with fewer tufts than its cover calls for
     * (Settings.closed), so of the tufts of a full field about 0.75, 0.5, 0.3, 0.14 and 0.06 are left.
     */
    private static final float[] LEFT = {0.58F, 0.36F, 0.21F, 0.10F, 0.04F}, HEIGHT = {0.80F, 0.62F, 0.48F, 0.38F, 0.32F};
    /** Share of the top that is earth. */
    private static final float[] EARTH = {0.09F, 0.24F, 0.38F, 0.59F, 0.77F};
    /** Stages by which one block is ahead of or behind its own, so that a path has no steps in it. */
    private static final float SPREAD = 0.45F;
    /** The last stage that still reads as grass from afar, being more than half green. */
    private static final int GREEN = 2;

    private static volatile Block block;
    private static volatile IntegerProperty stage;

    private Worn() {}

    /** The grass block, whole or worn. */
    static boolean ground(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || is(state);
    }

    static boolean is(BlockState state) {
        Block worn = block;
        if (worn == null) {
            // without that mod, one that no grass is ever asked about
            worn = BuiltInRegistries.BLOCK.getOptional(NAME).orElse(Blocks.AIR);
            stage = worn.getStateDefinition().getProperty("stage") instanceof IntegerProperty found ? found : null;
            block = worn; // last, since chunks are built on several threads
        }
        return worn != Blocks.AIR && state.is(worn);
    }

    /** 0, just walked on, to 4, nearly bare. */
    private static int stage(BlockState state) {
        return stage == null ? 0 : Math.clamp(state.getValue(stage), 0, LEFT.length - 1);
    }

    /** The field's grass as it grows on this block. */
    static Meadow trodden(Meadow m, BlockState state, int x, int z) {
        float at = stage(state) + SPREAD * (2F * Meadow.hash(x, z, 1500) - 1F);
        return m.trodden(along(LEFT, at), along(HEIGHT, at));
    }

    /** Share of the top that is earth. */
    static float earth(BlockState state) {
        return EARTH[stage(state)];
    }

    /** What far land shows, which has one colour a block: grass until the earth takes over. */
    static BlockState far(BlockState state) {
        return is(state) && stage(state) <= GREEN ? Blocks.GRASS_BLOCK.defaultBlockState() : state;
    }

    private static float along(float[] by, float at) {
        float on = Math.clamp(at, 0F, by.length - 1F);
        int i = Math.min((int) on, by.length - 2);
        return Meadow.lerp(by[i], by[i + 1], on - i);
    }
}
