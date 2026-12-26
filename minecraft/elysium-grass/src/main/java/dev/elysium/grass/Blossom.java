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
    /** Blocks along the side of a square whose trees bloom together, about a crown. */
    private static final int CROWN = 4;

    Blossom(BlockStateModel wrapped) {
        super(wrapped);
    }

    static boolean is(BlockState state) {
        return state.getBlock() instanceof LeavesBlock && Region.BLOSSOMS.contains(Bloom.name(state.getBlock()));
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cull) {
        BlockState leaf = leaf(level, pos, state);
        if (leaf == null) {
            super.emitQuads(out, level, pos, state, random, cull);
            return;
        }
        BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(leaf, 0);
        int tint = source == null ? 0xFFFFFFFF : source.colorInWorld(leaf, level, pos);
        out.pushTransform(quad -> {
            if (quad.tintIndex() < 0) return true;
            for (int v = 0; v < 4; v++) quad.color(v, times(quad.color(v), tint));
            quad.tintIndex(-1);
            return true;
        });
        ((FabricBlockStateModel) Bloom.model(leaf)).emitQuads(out, level, pos, leaf, random, cull);
        out.popTransform();
    }

    /** The leaf to draw instead, or null while the tree blooms or where this is no blossom. */
    private static BlockState leaf(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        if (!ElysiumGrass.settings.bloom || !ElysiumGrass.settings.on) return null;
        Holder<Biome> biome = GrassModel.biome(level, pos);
        if (biome == null) return null;
        Map<String, float[]> trees = biome.unwrapKey().map(k -> Region.of(k.identifier()).blossom(Bloom.name(state.getBlock()))).orElse(Map.of());
        if (trees.isEmpty()) return null;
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
        if (found == null) return null;
        float now = Bloom.now(Math.floorDiv(pos.getX(), CROWN), Math.floorDiv(pos.getZ(), CROWN));
        return Bloom.within(trees.get(Bloom.name(found.getBlock())), now) ? null : found;
    }

    /** The block for far land to draw, which has no neighbours to ask: no region has two trees with the same blossom. */
    static BlockState far(BlockState state, Holder<Biome> biome) {
        if (!ElysiumGrass.settings.bloom || !ElysiumGrass.settings.on || !is(state)) return state;
        Map<String, float[]> trees = biome.unwrapKey().map(k -> Region.of(k.identifier()).blossom(Bloom.name(state.getBlock()))).orElse(Map.of());
        for (var tree : trees.entrySet()) {
            if (!Bloom.within(tree.getValue(), Bloom.now())) return BuiltInRegistries.BLOCK.getValue(Identifier.parse(tree.getKey())).defaultBlockState();
        }
        return state;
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
