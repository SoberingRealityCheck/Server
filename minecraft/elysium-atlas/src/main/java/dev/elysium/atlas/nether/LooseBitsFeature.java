package dev.elysium.atlas.nether;

import com.mojang.serialization.Codec;
import java.util.BitSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * elysium_atlas:loose_bits. Runs last, over the chunk and half of each one around it: takes out small pieces that hang in the
 * air on nothing, such as the leaves left when a slag hill cuts into a tree. A piece that reaches the edge of the box looked at
 * counts as held, and so does anything large, wet, or with contents. The chunk decorated last sees what its neighbours cut.
 */
public final class LooseBitsFeature extends Feature<NoneFeatureConfiguration> {
    private static final int LOW = 34, HIGH = HangingRoof.TOP - 6, H = HIGH - LOW, AROUND = 8, W = 16 + 2 * AROUND, LARGE = 400;

    public LooseBitsFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!NetherMap.active()) return false;
        WorldGenLevel level = ctx.level();
        int x0 = (ctx.origin().getX() & ~15) - AROUND, z0 = (ctx.origin().getZ() & ~15) - AROUND, size = W * W * H;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BitSet full = new BitSet(size), held = new BitSet(size);
        for (int z = 0; z < W; z++) for (int x = 0; x < W; x++) for (int y = 0; y < H; y++)
            if (!level.getBlockState(p.set(x0 + x, LOW + y, z0 + z)).isAir()) full.set((y * W + z) * W + x);
        int[] queue = new int[full.cardinality()];
        int end = 0;
        for (int i = full.nextSetBit(0); i >= 0; i = full.nextSetBit(i + 1)) {
            int x = i % W, z = i / W % W, y = i / W / W;
            if (x == 0 || z == 0 || y == 0 || x == W - 1 || z == W - 1 || y == H - 1) { held.set(i); queue[end++] = i; }
        }
        spread(full, held, queue, end);
        for (int i = full.nextSetBit(0); i >= 0; i = full.nextSetBit(i + 1)) {
            if (held.get(i)) continue;
            held.set(i);
            queue[0] = i;
            int n = spread(full, held, queue, 1);
            if (n > LARGE || keeps(level, p, queue, n, x0, z0)) continue;
            for (int k = 0; k < n; k++) level.setBlock(at(p, queue[k], x0, z0), Blocks.AIR.defaultBlockState(), 2);
        }
        return true;
    }

    private static boolean keeps(WorldGenLevel level, BlockPos.MutableBlockPos p, int[] piece, int n, int x0, int z0) {
        for (int k = 0; k < n; k++) {
            BlockState b = level.getBlockState(at(p, piece[k], x0, z0));
            if (b.hasBlockEntity() || !b.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private static BlockPos at(BlockPos.MutableBlockPos p, int i, int x0, int z0) { return p.set(x0 + i % W, LOW + i / W / W, z0 + i / W % W); }

    /** By faces, edges and corners, from the first {@code end} of the queue; how many it holds after. */
    private static int spread(BitSet full, BitSet held, int[] queue, int end) {
        for (int from = 0; from < end; from++) {
            int x = queue[from] % W, z = queue[from] / W % W, y = queue[from] / W / W;
            for (int ny = Math.max(0, y - 1); ny <= Math.min(H - 1, y + 1); ny++)
                for (int nz = Math.max(0, z - 1); nz <= Math.min(W - 1, z + 1); nz++)
                    for (int nx = Math.max(0, x - 1); nx <= Math.min(W - 1, x + 1); nx++) {
                        int n = (ny * W + nz) * W + nx;
                        if (full.get(n) && !held.get(n)) { held.set(n); queue[end++] = n; }
                    }
        }
        return end;
    }
}
