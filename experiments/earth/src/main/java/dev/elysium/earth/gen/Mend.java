package dev.elysium.earth.gen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Sees to what {@link Loose} finds in something built. A lamp's chain is run up to the ceiling. A timber, a flight of steps
 * or any larger piece that only a corner, or a short gap, parts from the rest is joined to it with its own material. Crumbs
 * are taken away.
 */
final class Mend {
    interface Put { void set(int x, int y, int z, BlockState state); }

    /** How far up a chain looks for something to hang from. */
    private static final int CHAIN = 24;
    private static final int[][] WAYS = {{0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};

    /**
     * Mends everything in a box, bounds included, where null is ground or the unknown, which holds.
     *
     * @param crumb pieces of up to so many blocks are taken away rather than joined
     * @param gap the widest gap to bridge, in blocks
     * @param spared blocks that hang in the air on purpose, and hold what they touch
     * @return how many blocks were changed
     */
    static int all(int x0, int y0, int z0, int x1, int y1, int z1, int crumb, int gap, Predicate<BlockState> spared, Loose.Place place, Put put) {
        int changed = 0;
        for (int round = 0; round < 4; round++) {
            List<List<int[]>> loose = Loose.groups(x0 - 1, y0 - 1, z0 - 1, x1 + 1, y1 + 1, z1 + 1, place);
            Set<Long> free = Loose.keys(loose);
            int before = changed;
            for (List<int[]> piece : loose) {
                if (piece.stream().anyMatch(p -> { BlockState s = place.at(p[0], p[1], p[2]); return spared.test(s) || s.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() || wet(place.at(p[0], p[1] - 1, p[2])); })) continue;
                int hung = hang(piece, free, place, put);
                if (hung == 0 && piece.size() > crumb) hung = bridge(piece, free, gap, place, put);
                if (hung == 0) {
                    for (int[] p : piece) put.set(p[0], p[1], p[2], Blocks.AIR.defaultBlockState());
                    hung = piece.size();
                }
                changed += hung;
            }
            if (changed == before) break;
        }
        return changed;
    }

    private static boolean wet(BlockState s) { return s != null && !s.getFluidState().isEmpty(); }
    private static boolean open(BlockState s) { return s != null && s.isAir(); }
    private static boolean firm(BlockState s) { return s == null || s.isSolidRender(); }

    /** Lengthens an upright chain at the top of a piece until it meets something firm. */
    private static int hang(List<int[]> piece, Set<Long> free, Loose.Place place, Put put) {
        for (int[] p : piece) {
            BlockState chain = place.at(p[0], p[1], p[2]);
            if (!(chain.getBlock() instanceof ChainBlock) || chain.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y || !open(place.at(p[0], p[1] + 1, p[2]))) continue;
            int up = 1;
            while (up <= CHAIN && open(place.at(p[0], p[1] + up, p[2]))) up++;
            if (up > CHAIN || !firm(place.at(p[0], p[1] + up, p[2])) || free.contains(Loose.key(p[0], p[1] + up, p[2]))) continue;
            for (int k = 1; k < up; k++) put.set(p[0], p[1] + k, p[2], chain);
            return up - 1;
        }
        return 0;
    }

    /** Fills the shortest way through open air to something held. It keeps clear of the two blocks over any floor if it can. */
    private static int bridge(List<int[]> piece, Set<Long> free, int gap, Loose.Place place, Put put) {
        BlockState with = null;
        Map<BlockState, Integer> made = new HashMap<>();
        for (int[] p : piece) {
            BlockState s = place.at(p[0], p[1], p[2]);
            if (s.isSolidRender() && !s.hasBlockEntity() && (made.merge(s, 1, Integer::sum) > made.getOrDefault(with, 0) || with == null)) with = s;
        }
        if (with == null) return 0;
        for (int pass = 0; pass < 2; pass++) {
            Map<Long, int[]> from = new HashMap<>();
            Set<Long> own = new HashSet<>();
            ArrayDeque<int[]> queue = new ArrayDeque<>();
            for (int[] p : piece) {
                own.add(Loose.key(p[0], p[1], p[2]));
                if (place.at(p[0], p[1], p[2]).isSolidRender()) queue.add(new int[]{p[0], p[1], p[2], 0});
            }
            while (!queue.isEmpty()) {
                int[] p = queue.poll();
                for (int[] w : WAYS) {
                    int x = p[0] + w[0], y = p[1] + w[1], z = p[2] + w[2];
                    long key = Loose.key(x, y, z);
                    if (own.contains(key) || from.containsKey(key)) continue;
                    BlockState s = place.at(x, y, z);
                    if (firm(s) && !free.contains(key)) {
                        List<int[]> way = new ArrayList<>();
                        for (int[] q = p; q[3] > 0; q = from.get(Loose.key(q[0], q[1], q[2]))) way.add(q);
                        for (int[] q : way) put.set(q[0], q[1], q[2], with);
                        return way.size();
                    }
                    if (!open(s) || p[3] >= gap || pass == 0 && (floor(place, x, y - 1, z) || floor(place, x, y - 2, z))) continue;
                    from.put(key, p);
                    queue.add(new int[]{x, y, z, p[3] + 1});
                }
            }
        }
        return 0;
    }

    private static boolean floor(Loose.Place place, int x, int y, int z) { return firm(place.at(x, y, z)); }

    private Mend() {}
}
