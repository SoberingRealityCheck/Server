package dev.elysium.grass;

import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.FabricBlockStateModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.sprite.Material;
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
    /** Whether a plant in snow is being drawn, whose stand-in out of bloom is another of these and must not sink again. */
    private static final ThreadLocal<boolean[]> WITHIN = ThreadLocal.withInitial(() -> new boolean[1]);

    private final float floor;

    private final List<Drift.Frosted> frosted;

    /** For a plant two blocks tall, what it is drawn as if it is a flower out of bloom. */
    private final Material.Baked[] tall;

    Sway(BlockStateModel wrapped, BlockState state, List<Drift.Frosted> frosted, Material.Baked[] tall) {
        super(wrapped);
        this.tall = tall;
        this.frosted = frosted;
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

    private static boolean mark(MutableQuadView quad, float floor) {
        for (int v = 0; v < 4; v++) quad.color(v, mark(quad.color(v), floor + quad.y(v)));
        return true;
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        BlockPos root = pos.below((int) floor);
        if (GrassModel.bunches(level, root.below(), state)) return;
        boolean[] within = WITHIN.get();
        Drift drift = within[0] ? null : Drift.at(level, root);
        if (drift == null) {
            draw(out, level, pos, state, random, cull, root);
            return;
        }
        if (drift.hides(state)) return;
        within[0] = true;
        out.pushTransform(quad -> drift.settle(quad, state, level, pos, floor, frosted));
        try {
            draw(out, level, pos, state, random, cull, root);
        } finally {
            out.popTransform();
            within[0] = false;
        }
    }

    private void draw(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull, BlockPos root) {
        Bloom.Look look = Bloom.look(state, root, GrassModel.biome(level, root));
        if (look != Bloom.Look.FLOWER && tall != null && Tall.is(state)) {
            out.pushTransform(quad -> mark(quad, floor));
            Tall.draw(out, tall, state, root, look, floor > 0F);
            out.popTransform();
            return;
        }
        if (look != Bloom.Look.FLOWER) {
            if (floor > 0F) return;
            // no tall grass here to stand in for it
            boolean leaves = look == Bloom.Look.LEAVES;
            BlockState tuft = leaves ? Blocks.SHORT_GRASS.defaultBlockState() : Bloom.stalk();
            BlockTintSource source = leaves ? Minecraft.getInstance().getBlockColors().getTintSource(tuft, 0) : null;
            int tint = source == null ? 0xFFFFFFFF : 0xFF000000 | source.colorInWorld(tuft, level, pos);
            out.pushTransform(quad -> {
                for (int v = 0; v < 4; v++) quad.color(v, quad.color(v) & 0xFF000000 | tint & 0xFFFFFF);
                quad.tintIndex(-1);
                return true;
            });
            ((FabricBlockStateModel) Bloom.model(tuft)).emitQuads(out, level, pos, tuft, random, cull);
            out.popTransform();
            return;
        }
        out.pushTransform(quad -> mark(quad, floor));
        super.emitQuads(out, level, pos, state, random, cull);
        out.popTransform();
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        if (state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS) || Bloom.flower(state)) return null; // drawn or not, by place
        if (Drift.at(level, pos.below((int) floor)) != null) return null;
        Object key = super.createGeometryKey(level, pos, state, random);
        return key == null ? null : new Key(key, floor);
    }

    private record Key(Object plant, float floor) {}
}
