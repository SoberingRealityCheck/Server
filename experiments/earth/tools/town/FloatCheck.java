import dev.elysium.earth.town.Towns;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blocks of a town that nothing holds up, found without the game, on flat ground:
 *   FloatCheck TILES x z [x z ...]
 * -Dseed=N picks the world's seed, -Dsize=N the square's side (default 256), -Ddeep=N how far below the ground it looks (24; 48 for the subways). A block floats when no chain of blocks that
 * touch by their faces leads from it to the ground or out of the square. A plant floats when what it stands or hangs on is
 * missing. Needs TownView beside it, for its flat land.
 */
public final class FloatCheck {
    static final int DEEP = Integer.getInteger("deep", 24), SIZE = Integer.getInteger("size", 256);

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Towns towns = TownView.towns(a[0]);
        for (int n = 1; n + 1 < a.length; n += 2) check(towns, Integer.parseInt(a[n]) - SIZE / 2, Integer.parseInt(a[n + 1]) - SIZE / 2);
    }

    static String name(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(); }

    static boolean solid(BlockState s) { return s != null && !s.isAir() && s.getFluidState().isEmpty() && !plant(s); }

    static boolean plant(BlockState s) { return s.canBeReplaced() || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.DEAD_BUSH) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.HANGING_ROOTS); }

    static void check(Towns towns, int x0, int z0) {
        int high = 16 * (2 + (Math.max(TownView.GROUND, towns.top(x0, z0, x0 + SIZE - 1, z0 + SIZE - 1)) - TownView.GROUND) / 16), tall = high + DEEP, layer = SIZE * SIZE;
        BlockState[] all = new BlockState[layer * tall];
        IntStream.range(0, SIZE).parallel().forEach(z -> {
            BlockState[] c = new BlockState[16];
            for (int x = 0; x < SIZE; x++) for (int y0 = -DEEP; y0 < high; y0 += 16) {
                Arrays.fill(c, null);
                towns.look(x0 + x, TownView.GROUND + y0, z0 + z, c);
                for (int y = 0; y < 16 && y0 + y < high; y++) all[((y0 + y + DEEP) * SIZE + z) * SIZE + x] = c[y] != null ? c[y] : y0 + y <= 0 ? Blocks.DIRT.defaultBlockState() : null;
            }
        });
        int[] group = new int[all.length];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        int[] steps = {1, -1, SIZE, -SIZE, layer, -layer};
        for (int n = 0; n < all.length; n++) {
            int x = n % SIZE, z = n / SIZE % SIZE;
            if ((x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1 || n < layer) && solid(all[n])) { group[n] = 1; queue.add(n); }
        }
        spread(all, group, queue, steps, 1, null);
        List<int[]> loose = new ArrayList<>();
        Map<String, Integer> made = new TreeMap<>();
        int blocks = 0, built = 0;
        for (int n = (DEEP + 1) * layer; n < all.length; n++) if (solid(all[n])) built++;
        for (int n = 0; n < all.length; n++) if (group[n] == 0 && solid(all[n])) {
            group[n] = 2;
            queue.add(n);
            int size = spread(all, group, queue, steps, 2, made);
            loose.add(new int[]{size, n});
            blocks += size;
        }
        loose.sort((p, q) -> q[0] - p[0]);
        Map<String, Integer> bare = new TreeMap<>();
        Map<String, String> where = new TreeMap<>();
        int plants = 0;
        for (int n = layer; n < all.length; n++) {
            BlockState s = all[n];
            if (s == null || s.isAir() || !s.getFluidState().isEmpty() || !plant(s)) continue;
            plants++;
            boolean held = false;
            if (s.is(Blocks.VINE)) {
                BlockState over = n + layer < all.length ? all[n + layer] : null;
                for (Direction d : Direction.Plane.HORIZONTAL) if (s.getValue(VineBlock.getPropertyForFace(d))) {
                    int m = n + d.getStepX() + d.getStepZ() * SIZE;
                    int x = n % SIZE + d.getStepX(), z = n / SIZE % SIZE + d.getStepZ();
                    held |= x < 0 || z < 0 || x >= SIZE || z >= SIZE || sturdy(all[m], d.getOpposite()) || over != null && over.is(Blocks.VINE) && over.getValue(VineBlock.getPropertyForFace(d));
                }
            } else if (s.is(Blocks.HANGING_ROOTS)) held = n + layer < all.length && sturdy(all[n + layer], Direction.DOWN);
            else if (s.is(Blocks.GLOW_LICHEN)) {
                held = true;
                for (Direction d : Direction.values()) if (s.getValue(net.minecraft.world.level.block.MultifaceBlock.getFaceProperty(d))) {
                    int m = n + d.getStepX() + d.getStepZ() * SIZE + d.getStepY() * layer, x = n % SIZE + d.getStepX(), z = n / SIZE % SIZE + d.getStepZ();
                    held &= x < 0 || z < 0 || x >= SIZE || z >= SIZE || m >= all.length || sturdy(all[m], d.getOpposite());
                }
            }
            else held = sturdy(all[n - layer], Direction.UP) && group[n - layer] == 1;
            if (held) continue;
            String key = name(s) + " on " + (all[n - layer] == null ? "nothing" : name(all[n - layer]));
            bare.merge(key, 1, Integer::sum);
            where.putIfAbsent(key, at(n, x0, z0));
        }
        System.out.printf("== %d %d seed %d: %d of %d blocks float, in %d pieces; %d of %d plants unheld%n", x0 + SIZE / 2, z0 + SIZE / 2, Long.getLong("seed", 1), blocks, built, loose.size(), bare.values().stream().mapToInt(i -> i).sum(), plants);
        System.out.println("   of " + top(made));
        bare.forEach((k, v) -> System.out.println("   " + v + " " + k + ", as at " + where.get(k)));
        for (int[] l : loose.subList(0, Math.min(Integer.getInteger("show", 6), loose.size()))) {
            int x = x0 + l[1] % SIZE, z = z0 + l[1] / SIZE % SIZE;
            // How close it comes to something that stands, straight below any of its blocks.
            int near = 999, under = l[1];
            for (int n = layer; n < all.length; n++) if (group[n] == 2 && !solid(all[n - layer])) {
                int m = n - layer;
                while (m >= layer && group[m] == 0) m -= layer;
                if (group[m] == 1 && (n - m) / layer < near) { near = (n - m) / layer; under = m; }
            }
            if (l == loose.get(0)) System.out.println("   nearest to something that stands: " + near + " above " + name(all[under]) + " " + at(under, x0, z0) + " " + towns.describe(new BlockPos(x0 + under % SIZE, 0, z0 + under / SIZE % SIZE)));
            System.out.println("   " + l[0] + " from " + name(all[l[1]]) + " " + at(l[1], x0, z0) + " " + towns.describe(new BlockPos(x, 0, z)));
        }
    }

    static boolean sturdy(BlockState s, Direction side) { return s != null && s.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, side); }

    static String at(int n, int x0, int z0) { return (x0 + n % SIZE) + " " + (n / (SIZE * SIZE) - DEEP + TownView.GROUND) + " " + (z0 + n / SIZE % SIZE); }

    static String top(Map<String, Integer> made) {
        StringBuilder b = new StringBuilder();
        made.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(12).forEach(e -> b.append(e.getValue()).append(' ').append(e.getKey()).append(", "));
        return b.toString();
    }

    static int spread(BlockState[] all, int[] group, ArrayDeque<Integer> queue, int[] steps, int mark, Map<String, Integer> made) {
        int size = 0;
        while (!queue.isEmpty()) {
            int n = queue.poll(), x = n % SIZE, z = n / SIZE % SIZE;
            size++;
            if (made != null) made.merge(name(all[n]), 1, Integer::sum);
            for (int k = 0; k < 6; k++) {
                if (k == 0 && x == SIZE - 1 || k == 1 && x == 0 || k == 2 && z == SIZE - 1 || k == 3 && z == 0) continue;
                int m = n + steps[k];
                if (m < 0 || m >= all.length || group[m] != 0 || !solid(all[m])) continue;
                group[m] = mark;
                queue.add(m);
            }
        }
        return size;
    }
}
