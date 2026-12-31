import dev.elysium.earth.town.Towns;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Whether the hall in a held tower can be walked, from the street, a block up or three down at a time, to its chests and
 * spawners and up to its battlement:   HallWalk TILES x z [x z ...]   with places in the map cells of the towers, and
 * -Dseed=N. Lists what can't be reached. -Dslice=Y draws a storey: # solid, . reached, o floor not reached, K kept. Needs TownView beside it.
 */
public final class HallWalk {
    static final int SIZE = 224, DEEP = 24, TALL = 88;

    static int at(int x, int y, int z) { return ((y + DEEP) * SIZE + z) * SIZE + x; }

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Towns towns = TownView.towns(a[0]);
        for (int n = 1; n + 1 < a.length; n += 2) for (int[] h : towns.halls(Integer.parseInt(a[n]), Integer.parseInt(a[n + 1]))) walk(towns, h);
        System.exit(0);
    }

    /** @param h middle, ground floor, half its length and its height */
    static void walk(Towns towns, int[] h) {
        int x0 = h[0] - SIZE / 2, y0 = h[1], z0 = h[2] - SIZE / 2;
        BlockState[] all = new BlockState[SIZE * SIZE * (DEEP + TALL)];
        IntStream.range(0, SIZE).parallel().forEach(z -> {
            BlockState[] c = new BlockState[16];
            for (int x = 0; x < SIZE; x++) for (int y = -DEEP; y < TALL; y += 16) {
                Arrays.fill(c, null);
                towns.look(x0 + x, y + y0, z0 + z, c);
                for (int k = 0; k < 16 && y + k < TALL; k++) all[at(x, y + k, z)] = c[k] != null ? c[k] : y + k + y0 <= TownView.GROUND ? Blocks.DIRT.defaultBlockState() : null;
            }
        });
        BitSet solid = new BitSet(all.length), rise = new BitSet(all.length), seen = new BitSet(all.length);
        for (int n = 0; n < all.length; n++) if (all[n] != null && !all[n].isAir()) {
            double high = all[n].getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(net.minecraft.core.Direction.Axis.Y);
            if (high > 0.6) solid.set(n); else if (high > 0.2) rise.set(n);
            if (all[n].is(Blocks.LADDER) || all[n].is(Blocks.VINE)) rise.set(n);
        }
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        for (int i = 0; i < SIZE; i++) for (int[] p : new int[][]{{i, 1}, {1, i}, {i, SIZE - 2}, {SIZE - 2, i}}) {
            int y = 20;
            while (y > -8 && !solid.get(at(p[0], y - 1, p[1]))) y--;
            if (y < 6) queue.add(new int[]{p[0], y, p[1]});
        }
        while (!queue.isEmpty()) {
            int[] p = queue.poll();
            for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = p[0] + w[0], z = p[2] + w[1];
                if (x < 0 || z < 0 || x >= SIZE || z >= SIZE) continue;
                for (int y = Math.min(TALL - 3, p[1] + 1); y >= p[1] - 3 && y > -DEEP + 1; y--) {
                    if (!solid.get(at(x, y - 1, z)) && !rise.get(at(x, y, z)) || solid.get(at(x, y, z)) || solid.get(at(x, y + 1, z))) continue;
                    if (y > p[1] && solid.get(at(p[0], p[1] + 2, p[2])) || y < p[1] && solid.get(at(x, p[1] + 1, z)) || seen.get(at(x, y, z))) continue;
                    seen.set(at(x, y, z));
                    queue.add(new int[]{x, y, z});
                }
            }
        }
        StringBuilder out = new StringBuilder("hall " + h[0] + " " + h[2] + ":");
        for (BlockPos k : towns.kept(h[0], h[2])) out.append(near(seen, k.getX() - x0, k.getY() - y0, k.getZ() - z0) ? " reached " : " NOT REACHED ").append(k.toShortString()).append(';');
        int[] by = new int[TALL];
        for (int z = SIZE / 2 - h[3]; z < SIZE / 2 + h[3]; z++) for (int x = SIZE / 2 - h[3]; x < SIZE / 2 + h[3]; x++) for (int y = 1; y < TALL; y++)
            if (seen.get(at(x, y, z)) && towns.held(x0 + x, z0 + z)) by[y]++;
        out.append(" places reached on the battlement ").append(by[h[4] + 1]).append(", highest ").append(IntStream.range(1, TALL).filter(y -> by[y] > 0).max().orElse(0));
        System.out.println(out);
        int y = Integer.getInteger("slice", -99);
        if (y > -DEEP) for (int z = SIZE / 2 - h[3]; z < SIZE / 2 + h[3]; z++) {
            StringBuilder row = new StringBuilder();
            for (int x = SIZE / 2 - h[3]; x < SIZE / 2 + h[3]; x++) {
                boolean kept = false;
                for (BlockPos k : towns.kept(h[0], h[2])) kept |= k.getX() - x0 == x && k.getZ() - z0 == z && Math.abs(k.getY() - y0 - y) < 2;
                row.append(kept ? 'K' : solid.get(at(x, y, z)) ? '#' : seen.get(at(x, y, z)) ? '.' : solid.get(at(x, y - 1, z)) ? 'o' : ' ');
            }
            System.out.println(row);
        }
    }

    static boolean near(BitSet seen, int x, int y, int z) {
        for (int d = 0; d < 75; d++) if (seen.get(at(x + d % 5 - 2, y + d / 25 - 1, z + d / 5 % 5 - 2))) return true;
        return false;
    }
}
