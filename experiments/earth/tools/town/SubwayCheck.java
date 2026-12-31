import dev.elysium.earth.town.Towns;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Whether the subway stations near a place can be walked from the street, a block up or three down at a time:
 *   SubwayCheck TILES x z REACH      -Dground=N as in TownView; needs TownView beside it
 * For each station: which exits lead down from the street to a platform by themselves, with every other one shut.
 * -Dslice=H draws the first station's level H above its bed: # solid, . reached, o floor not reached.
 */
public final class SubwayCheck {
    static final int SIZE = 256, TALL = 48;
    static int at(int x, int y, int z) { return (y * SIZE + z) * SIZE + x; }

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Towns towns = TownView.towns(a[0]);
        long t = System.nanoTime();
        var all = towns.subways(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        System.out.printf("%d stations drawn in %.1f s%n", all.size(), (System.nanoTime() - t) / 1e9);
        int bad = 0; int[] by = new int[8]; int[] kinds = new int[3];
        for (String s : all) {
            Matcher m = Pattern.compile("at (-?\\d+) (-?\\d+) (-?\\d+) axis").matcher(s);
            m.find();
            int x0 = Integer.parseInt(m.group(1)) - SIZE / 2, y0 = Integer.parseInt(m.group(2)) - 2, z0 = Integer.parseInt(m.group(3)) - SIZE / 2;
            BitSet solid = new BitSet(), rise = new BitSet();
            BlockState[] b = new BlockState[SIZE * SIZE * TALL];
            IntStream.range(0, SIZE).parallel().forEach(z -> { BlockState[] c = new BlockState[16]; for (int x = 0; x < SIZE; x++) for (int y = 0, g = TownView.surface(towns, x0 + x, z0 + z); y < TALL; y += 16) { Arrays.fill(c, null); towns.look(x0 + x, y0 + y, z0 + z, c); for (int k = 0; k < 16; k++) b[at(x, y + k, z)] = c[k] != null ? c[k] : y0 + y + k <= g ? Blocks.DIRT.defaultBlockState() : null; } });
            for (int n = 0; n < b.length; n++) if (b[n] != null && !b[n].isAir()) {
                var shape = b[n].getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                double high = shape.isEmpty() ? 0 : shape.max(net.minecraft.core.Direction.Axis.Y);
                // A full block can be stepped onto; a fence or wall can't.
                if (high > 0.2) solid.set(n);
                if (high > 1) rise.set(n);
            }
            StringBuilder out = new StringBuilder(s.split("\n")[0]).append(':');
            Matcher e = Pattern.compile("exit (-?\\d+), (-?\\d+), (-?\\d+) (\\w+) steps (\\d+) (\\w+)( ground)?( choked)?").matcher(s);
            int open = 0, listed = 0;
            BitSet seen = null, ever = new BitSet();
            while (e.find()) {
                listed++;
                int dx = e.group(4).equals("east") ? 1 : e.group(4).equals("west") ? -1 : 0, dz = e.group(4).equals("south") ? 1 : e.group(4).equals("north") ? -1 : 0, steps = Integer.parseInt(e.group(5));
                kinds[e.group(6).startsWith("side") ? 0 : e.group(6).startsWith("build") ? 1 : 2]++;
                int mx = Integer.parseInt(e.group(1)) + dx * (steps + 1) - x0, mz = Integer.parseInt(e.group(3)) + dz * (steps + 1) - z0, my = Integer.parseInt(e.group(2)) + steps - y0;
                // Down only: nothing above the street counts, so one exit can't borrow another.
                seen = new BitSet();
                ArrayDeque<int[]> queue = new ArrayDeque<>();
                queue.add(new int[]{mx, my, mz}); seen.set(at(mx, my, mz));
                boolean first = !solid.get(at(mx, my, mz)) && !solid.get(at(mx, my + 1, mz)) && solid.get(at(mx, my - 1, mz)), platform = false;
                while (first && !queue.isEmpty()) {
                    int[] p = queue.poll();
                    for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int x = p[0] + w[0], z = p[2] + w[1];
                        if (x < 1 || z < 1 || x >= SIZE - 1 || z >= SIZE - 1) continue;
                        for (int y = p[1] + 1; y >= p[1] - 3 && y > 1; y--) {
                            if (y >= my && Math.hypot(x - mx, z - mz) > 3 || !solid.get(at(x, y - 1, z)) || rise.get(at(x, y - 1, z)) || solid.get(at(x, y, z)) || solid.get(at(x, y + 1, z))) continue;
                            if (y > p[1] && solid.get(at(p[0], p[1] + 2, p[2])) || y < p[1] && solid.get(at(x, p[1] + 1, z)) || seen.get(at(x, y, z))) continue;
                            seen.set(at(x, y, z));
                            queue.add(new int[]{x, y, z});
                        }
                    }
                }
                ever.or(seen);
                int reached = 0;
                for (int z = SIZE / 2 - 45; z < SIZE / 2 + 45; z++) for (int x = SIZE / 2 - 45; x < SIZE / 2 + 45; x++) if (seen.get(at(x, 2 + 4, z))) reached++;
                platform = reached > 60;
                if (platform) open++;
                out.append("\n   ").append(e.group()).append(platform ? "  OPEN to " + reached : first ? "  shut" : "  MOUTH BLOCKED");
            }
            by[Math.min(7, open)]++;
            if (open < 2) bad++;
            System.out.println(out + "\n   " + open + " of " + listed + " open");
            int h = Integer.getInteger("slice", -99);
            if (h > -9) { for (int z = 0; z < SIZE; z++) { StringBuilder row = new StringBuilder(); for (int x = 0; x < SIZE; x++) { int n = at(x, h + 2, z); BlockState st = b[n]; row.append(ever.get(n) ? '.' : solid.get(n) ? st.is(Blocks.DIRT) ? ' ' : '#' : solid.get(n - SIZE * SIZE) ? 'o' : '~'); } if (!row.toString().isBlank()) System.out.println(row.toString().stripTrailing()); } break; }
        }
        System.out.println("stations by open exits " + Arrays.toString(by) + ", with fewer than two: " + bad + "; exits on sidewalks, in buildings, on open ground " + Arrays.toString(kinds));
        System.exit(0);
    }
}
