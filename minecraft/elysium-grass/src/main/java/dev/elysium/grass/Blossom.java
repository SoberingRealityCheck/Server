package dev.elysium.grass;

import java.util.Map;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.FabricBlockStateModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blossom in a tree's crown, which is a second leaf block. Out of its months (db/seasons/tree_bloom.yaml) it is drawn as the
 * tree's own leaf, taken from the crown around it. The same block with none of those leaves near is another tree, such as
 * one in autumn colours, and stays as it is.
 */
final class Blossom extends WrapperBlockStateModel {
    /** Blocks away that the tree's own leaf is looked for. */
    private static final int REACH = 2;
    /** Blocks along the side of a square that blooms together, about a limb, and months by which one is ahead of or behind the next. */
    private static final int CROWN = 4;
    private static final float SPREAD = 0.25F;

    Blossom(BlockStateModel wrapped) {
        super(wrapped);
    }

    static boolean is(BlockState state) {
        return state.getBlock() instanceof LeavesBlock && Region.BLOSSOMS.contains(Bloom.name(state.getBlock()));
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        Map<String, Region.Tree> trees = trees(state, GrassModel.biome(level, pos));
        BlockState leaf = trees.isEmpty() ? null : leaf(level, pos, trees);
        Region.Tree tree = leaf == null ? null : trees.get(Bloom.name(leaf.getBlock()));
        boolean blooms = tree == null || Bloom.within(tree.months(), Bloom.now()
                + SPREAD * (2F * Meadow.hash(Math.floorDiv(pos.getX(), CROWN), Math.floorDiv(pos.getZ(), CROWN), 1301) - 1F));
        if (tree == null || blooms && tree.show() == null) {
            super.emitQuads(out, level, pos, state, random, cull);
            return;
        }
        BlockState shown = blooms ? block(tree.show()) : leaf;
        BlockTintSource source = blooms ? null : Minecraft.getInstance().getBlockColors().getTintSource(leaf, 0);
        int tint = blooms ? tree.tint() : source == null ? 0xFFFFFF : source.colorInWorld(leaf, level, pos);
        out.pushTransform(quad -> {
            if (!blooms && quad.tintIndex() < 0) return true;
            for (int v = 0; v < 4; v++) quad.color(v, times(quad.color(v), tint));
            quad.tintIndex(-1);
            return true;
        });
        ((FabricBlockStateModel) Bloom.model(shown)).emitQuads(out, level, pos, shown, random, cull);
        out.popTransform();
    }

    /** The region's trees that have this block for blossom, by their own leaf. */
    private static Map<String, Region.Tree> trees(BlockState state, Holder<Biome> biome) {
        if (biome == null || !ElysiumGrass.settings.bloom || !ElysiumGrass.settings.on) return Map.of();
        return biome.unwrapKey().map(k -> Region.of(k.identifier()).blossom(Bloom.name(state.getBlock()))).orElse(Map.of());
    }

    /** The nearest leaf of one of the trees, or null where this is no blossom. */
    private static BlockState leaf(BlockAndTintGetter level, BlockPos pos, Map<String, Region.Tree> trees) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        BlockState found = null;
        int nearest = Integer.MAX_VALUE;
        for (int y = -REACH; y <= REACH; y++) for (int z = -REACH; z <= REACH; z++) for (int x = -REACH; x <= REACH; x++) {
            int far = x * x + y * y + z * z;
            if (far >= nearest) continue;
            BlockState near = level.getBlockState(at.setWithOffset(pos, x, y, z));
            if (!(near.getBlock() instanceof LeavesBlock) || !trees.containsKey(Bloom.name(near.getBlock()))) continue;
            found = near;
            nearest = far;
        }
        return found;
    }

    /** The block for far land to draw, which has no neighbours to ask: no region has two trees with the same blossom. */
    static BlockState far(BlockState state, Holder<Biome> biome) {
        if (!is(state)) return state;
        for (var one : trees(state, biome).entrySet()) {
            Region.Tree tree = one.getValue();
            if (!Bloom.within(tree.months(), Bloom.now())) return block(one.getKey());
            if (tree.show() != null) return block(tree.show());
        }
        return state;
    }

    private static BlockState block(String name) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.parse(name)).defaultBlockState();
    }

    private static int times(int a, int b) {
        int out = a & 0xFF000000;
        for (int s = 0; s < 24; s += 8) out |= ((a >> s & 255) * (b >> s & 255) + 127) / 255 << s;
        return out;
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return null; // drawn by place
    }
}
