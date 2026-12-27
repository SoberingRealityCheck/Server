package dev.elysium.earth.gen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/**
 * Finds what hangs on nothing in something built: every block from which no chain of touching blocks leads to the rock
 * round it. Blocks touch when their shapes do, so a chain does not hold up what stands beside it, a carpet lies on what
 * is under it, and a lever needs the face it is fixed to.
 */
final class Loose {
    interface Place { BlockState at(int x, int y, int z); }

    private record Pair(BlockState a, BlockState b, Direction d) {}
    private static final ConcurrentHashMap<Pair, Boolean> TOUCHING = new ConcurrentHashMap<>();
    private static final Direction[] SIDES = Direction.values();

    static long key(int x, int y, int z) { return BlockPos.asLong(x, y, z); }

    private static boolean solid(BlockState s) { return s != null && !s.isAir() && !(s.getBlock() instanceof LiquidBlock); }

    /** The one side a block needs holding on, or null where any will do. */
    private static Direction held(BlockState s) {
        if (s.getBlock() instanceof LadderBlock) return s.getValue(LadderBlock.FACING).getOpposite();
        if (s.hasProperty(BlockStateProperties.ATTACH_FACE)) {
            AttachFace face = s.getValue(BlockStateProperties.ATTACH_FACE);
            return face == AttachFace.FLOOR ? Direction.DOWN : face == AttachFace.CEILING ? Direction.UP : s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        }
        return s.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(Direction.Axis.Y) < 0.26 && !s.hasProperty(BlockStateProperties.OPEN) ? Direction.DOWN : null;
    }

    /** Whether b, next to a in direction d, touches it, and either could hold the other. */
    private static boolean touch(BlockState a, BlockState b, Direction d) {
        if (a.canOcclude() && b.canOcclude() && a.isSolidRender() && b.isSolidRender()) return true;
        return TOUCHING.computeIfAbsent(new Pair(a, b, d), p -> {
            Direction ha = held(a), hb = held(b);
            if (ha != null && ha != d || hb != null && hb != d.getOpposite()) return false;
            for (AABB i : a.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) for (AABB j : b.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs())
                if (i.inflate(0.02).intersects(j.move(d.getStepX(), d.getStepY(), d.getStepZ()))) return true;
            return false;
        });
    }

    /** The groups of loose blocks in a box, bounds included. Whatever touches a null, or the box's edge, is held. */
    static List<List<int[]>> groups(int x0, int y0, int z0, int x1, int y1, int z1, Place place) {
        int nx = x1 - x0 + 1, ny = y1 - y0 + 1, nz = z1 - z0 + 1;
        BlockState[] all = new BlockState[nx * ny * nz];
        IntStream.range(0, ny).parallel().forEach(j -> { for (int k = 0; k < nz; k++) for (int i = 0; i < nx; i++) all[(j * nz + k) * nx + i] = place.at(x0 + i, y0 + j, z0 + k); });
        boolean[] seen = new boolean[all.length];
        int[] open = new int[all.length];
        int end = 0;
        for (int n = 0; n < all.length; n++) if (solid(all[n])) {
            int i = n % nx, k = n / nx % nz, j = n / nx / nz;
            boolean held = i == 0 || j == 0 || k == 0 || i == nx - 1 || j == ny - 1 || k == nz - 1;
            if (!held) held = all[n - 1] == null || all[n + 1] == null || all[n - nx] == null || all[n + nx] == null || all[n - nx * nz] == null || all[n + nx * nz] == null;
            if (held) { seen[n] = true; open[end++] = n; }
        }
        spread(all, seen, open, 0, end, nx, ny, nz);
        List<List<int[]>> out = new ArrayList<>();
        for (int n = 0; n < all.length; n++) if (!seen[n] && solid(all[n])) {
            seen[n] = true;
            open[0] = n;
            int count = spread(all, seen, open, 0, 1, nx, ny, nz);
            List<int[]> group = new ArrayList<>();
            for (int q = 0; q < count; q++) group.add(new int[]{x0 + open[q] % nx, y0 + open[q] / nx / nz, z0 + open[q] / nx % nz});
            out.add(group);
        }
        return out;
    }

    private static int spread(BlockState[] all, boolean[] seen, int[] open, int at, int end, int nx, int ny, int nz) {
        while (at < end) {
            int n = open[at++], i = n % nx, k = n / nx % nz, j = n / nx / nz;
            for (Direction d : SIDES) {
                int a = i + d.getStepX(), b = j + d.getStepY(), c = k + d.getStepZ();
                if (a < 0 || b < 0 || c < 0 || a >= nx || b >= ny || c >= nz) continue;
                int m = (b * nz + c) * nx + a;
                if (seen[m] || !solid(all[m]) || !touch(all[n], all[m], d)) continue;
                seen[m] = true;
                open[end++] = m;
            }
        }
        return end;
    }

    static Set<Long> keys(List<List<int[]>> groups) {
        Set<Long> out = new HashSet<>();
        for (List<int[]> g : groups) for (int[] p : g) out.add(key(p[0], p[1], p[2]));
        return out;
    }
}
