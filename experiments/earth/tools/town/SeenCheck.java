import dev.elysium.earth.town.Towns;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a town makes of the cube columns people have been in, and of those round them, without the game:
 *   SeenCheck TILES OUT.txt
 * -Dvisited=FILE lists the columns, "x z" a line; -Dround=N adds those up to N columns off (default 4); -Dseed=N; -Dland=CACHE,URL
 * the real ground. One line in OUT for each column with anything of a town: x, z, 1 if it was visited, the lowest and highest
 * block, how many blocks, and a sum of what and where they are. Run it with two builds of the generator and compare the
 * files: lines of visited columns must be the same. Needs TownView beside it, and tools/subway's Heights.
 */
public final class SeenCheck {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Towns towns = TownView.towns(a[0]);
        int round = Integer.getInteger("round", 4);
        java.util.Set<Long> all = new java.util.TreeSet<>();
        for (long c : TownView.VISITED) for (int dz = -round; dz <= round; dz++) for (int dx = -round; dx <= round; dx++) all.add((c >> 32) + dx << 32 | (int) c + dz & 0xFFFFFFFFL);
        List<Long> columns = new ArrayList<>(all);
        String[] out = new String[columns.size()];
        IntStream.range(0, out.length).parallel().forEach(n -> out[n] = column(towns, (int) (columns.get(n) >> 32), (int) (long) columns.get(n)));
        Files.write(Path.of(a[1]), Arrays.stream(out).filter(java.util.Objects::nonNull).toList());
        System.out.println(out.length + " columns, " + Arrays.stream(out).filter(java.util.Objects::nonNull).count() + " with something of a town");
        System.exit(0);
    }

    private static String column(Towns towns, int cx, int cz) {
        for (int tries = 0; ; tries++) try {
            int x0 = cx << 4, z0 = cz << 4, top = towns.top(x0, z0, x0 + 15, z0 + 15);
            if (top == Towns.NOTHING) return null;
            int ground = Integer.MAX_VALUE, low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, count = 0;
            for (int k = 0; k < 4; k++) ground = Math.min(ground, (int) TownView.height(x0 + k % 2 * 15, z0 + k / 2 * 15));
            long sum = 0;
            BlockState[] c = new BlockState[16];
            for (int y0 = Math.min(ground, top) - 48 >> 4 << 4; y0 <= top; y0 += 16) for (int z = z0; z < z0 + 16; z++) for (int x = x0; x < x0 + 16; x++) {
                Arrays.fill(c, null);
                towns.look(x, y0, z, c);
                for (int y = 0; y < 16; y++) if (c[y] != null) {
                    low = Math.min(low, y0 + y); high = Math.max(high, y0 + y); count++;
                    sum += it.unimi.dsi.fastutil.HashCommon.mix(c[y].toString().hashCode() * 31L + (((long) (y0 + y) << 8 | (z & 15) << 4 | x & 15)));
                }
            }
            return count == 0 ? null : x0 + " " + z0 + " " + (TownView.VISITED.contains((long) cx << 32 | cz & 0xFFFFFFFFL) ? 1 : 0) + " " + low + " " + high + " " + count + " " + Long.toHexString(sum);
        } catch (dev.elysium.earth.gen.TileSource.Missing later) {
            if (tries > 200) throw later;
            try { Thread.sleep(500); } catch (InterruptedException stop) { throw new RuntimeException(stop); }
        }
    }
}
