package dev.elysium.grass;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Any small plant's own model, with how high each vertex stands noted for the
 * shader. The height goes in the colour's alpha, a tenth of a block a step
 * down from 255, too little to see.
 */
final class Sway extends WrapperBlockStateModel {
    private final float floor;

    Sway(BlockStateModel wrapped, BlockState state) {
        super(wrapped);
        floor = state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER ? 1F : 0F;
    }

    /** Grass, ferns, flowers and the like, from any mod. Not crops, and not lily pads, which are solid. */
    static boolean moves(BlockState state) {
        return state.getBlock() instanceof VegetationBlock && !(state.getBlock() instanceof CropBlock) && !state.blocksMotion() && state.getFluidState().isEmpty();
    }

    /** The colour with a vertex's height above the root in it. */
    static int mark(int colour, float height) {
        return colour & 0xFFFFFF | 255 - Math.clamp(Math.round(height * 10F), 0, 20) << 24;
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        if (GrassModel.bunches(level, pos.below(floor > 0F ? 2 : 1), state)) return;
        out.pushTransform(quad -> {
            for (int v = 0; v < 4; v++) quad.color(v, mark(quad.color(v), floor + quad.y(v)));
            return true;
        });
        super.emitQuads(out, level, pos, state, random, cull);
        out.popTransform();
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        if (state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS)) return null; // drawn or not, by place
        Object key = super.createGeometryKey(level, pos, state, random);
        return key == null ? null : new Key(key, floor);
    }

    private record Key(Object plant, float floor) {}
}
