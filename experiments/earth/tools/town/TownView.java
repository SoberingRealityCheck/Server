import dev.elysium.earth.gen.TileSource;
import dev.elysium.earth.town.Towns;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pictures of a town without the game, on flat ground, in a few seconds:
 *   TownView TILES OUT.png x z y yaw pitch [fov]
 *   TownView TILES - x z      lists stashes, guarded towers and a spot in each kind of tunnel nearby
 * TILES holds towns/v1/*.etn; y is metres above the ground. One ray per pixel, coloured by the blocks' map colours.
 */
public final class TownView {
    static final int GROUND = 0, W = 960, H = 540;

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Towns towns = new Towns(new TileSource.Folder(Path.of(a[0])), new Towns.Land() {
            public double ground(int level, double x, double z) { return GROUND; }
            public double smooth(double x, double z) { return GROUND; }
            public int surfaceY(int x, int z) { return GROUND; }
            public int waterY(int x, int z) { return Integer.MIN_VALUE; }
            public boolean wet(double x, double z) { return Boolean.getBoolean("wet"); }
            public boolean desert(int level, double x, double z) { return Boolean.getBoolean("desert"); }
            public double growth(int level, double x, double z) { return Boolean.getBoolean("desert") ? 0.12 : 0.7; }
        }, 1);
        int x0 = Integer.parseInt(a[2]), z0 = Integer.parseInt(a[3]);
        if (a.length == 4) { report(towns, x0, z0); return; }
        double y0 = Double.parseDouble(a[4]), yaw = Math.toRadians(Double.parseDouble(a[5])), pitch = Math.toRadians(Double.parseDouble(a[6])), tan = Math.tan(Math.toRadians(a.length > 7 ? Double.parseDouble(a[7]) : 70) / 2);
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double ux = rz * fy, uy = rx * fz - rz * fx, uz = -rx * fy;
        if (uy < 0) { ux = -ux; uy = -uy; uz = -uz; }
        double upX = ux, upY = uy, upZ = uz;
        int reach = Integer.getInteger("reach", 900);
        Cubes cubes = new Cubes(towns);
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        long start = System.nanoTime();
        IntStream.range(0, H).parallel().forEach(py -> {
            for (int px = 0; px < W; px++) {
                double sx = (px + 0.5 - W / 2.0) / (W / 2.0) * tan, sy = (H / 2.0 - py - 0.5) / (W / 2.0) * tan;
                double dx = fx + rx * sx + upX * sy, dy = fy + upY * sy, dz = fz + rz * sx + upZ * sy, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
                image.setRGB(px, py, cubes.trace(x0 + 0.5, GROUND + y0, z0 + 0.5, dx / l, dy / l, dz / l, reach));
            }
        });
        ImageIO.write(image, "png", new java.io.File(a[1]));
        System.out.printf("%s: %.1f s, %d cubes of 16, mean %.2f ms each%n", a[1], (System.nanoTime() - start) / 1e9, cubes.made.size(), cubes.nanos.sum() / 1e6 / Math.max(1, cubes.made.size()));
    }

    static void report(Towns towns, int x0, int z0) throws Exception {
        java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
        System.out.println(String.format("inside a town: %.2f (1 is its edge, 0 open country)", towns.inside(x0, z0)));
        for (int j = -2; j <= 2; j++) for (int i = -2; i <= 2; i++) {
            int x = x0 + i * 2048, z = z0 + j * 2048;
            for (var p : towns.stashes(x, z)) System.out.println("stash " + p.toShortString() + " in " + towns.describe(p));
            while (towns.guarded(x, z).isEmpty() && kinds.merge("wait " + x + " " + z, 1, Integer::sum) < 20) Thread.sleep(20);
            for (int[] g : towns.guarded(x, z)) System.out.println("guarded " + java.util.Arrays.toString(g) + " " + towns.describe(new net.minecraft.core.BlockPos(g[0], g[1], g[2])));
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int z = z0 - 700; z < z0 + 700; z += 1) for (int x = x0 - 700; x < x0 + 700; x += 1) {
            String under = towns.under(x, z);
            if (!under.isEmpty()) { kinds.merge(under.split(" ")[0], 1, Integer::sum); if (seen.add(under.split(" ")[0] + (x >> 9) + "," + (z >> 9)) && seen.size() < 30) System.out.println(under + " at " + x + " " + z); }
        }
        for (int z = z0 - 700; z < z0 + 700; z += 7) for (int x = x0 - 700; x < x0 + 700; x += 7) {
            String house = towns.describe(new net.minecraft.core.BlockPos(x, 0, z));
            if (!house.isEmpty() && !house.contains("FOOTINGS") && kinds.merge("wait " + house.split(" of ")[0], 1, Integer::sum) % 60 == 1) System.out.println("house " + x + " " + z + ": " + house);
        }
        kinds.keySet().removeIf(k -> k.startsWith("wait"));
        System.out.println(kinds);
    }

    static final class Cubes {
        final Towns towns;
        final java.util.concurrent.ConcurrentHashMap<Long, int[]> made = new java.util.concurrent.ConcurrentHashMap<>();
        final java.util.concurrent.ConcurrentHashMap<Long, Integer> tops = new java.util.concurrent.ConcurrentHashMap<>();
        final java.util.concurrent.atomic.LongAdder nanos = new java.util.concurrent.atomic.LongAdder();
        static final int[] NONE = new int[0];
        Cubes(Towns towns) { this.towns = towns; }

        /** Colours of a cube's blocks; 0 is empty. */
        int[] cube(int cx, int cy, int cz) {
            int top = tops.computeIfAbsent((long) cx << 32 | cz & 0xFFFFFFFFL, k -> Math.max(GROUND, towns.top(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)));
            if (cy << 4 > top || cy < -4) return NONE;
            return made.computeIfAbsent(((long) cx & 0x3FFFFFF) << 38 | ((long) cz & 0x3FFFFFF) << 12 | cy & 0xFFF, k -> {
                long t = System.nanoTime();
                int[] out = new int[4096];
                BlockState[] c = new BlockState[16];
                for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    java.util.Arrays.fill(c, null);
                    towns.look((cx << 4) + x, cy << 4, (cz << 4) + z, c);
                    for (int y = 0; y < 16; y++) {
                        BlockState s = c[y];
                        if (s == null && (cy << 4) + y <= GROUND) {
                            s = (cy << 4) + y == GROUND ? towns.cover((cx << 4) + x, (cz << 4) + z, 1, Boolean.getBoolean("desert")) : Blocks.DIRT.defaultBlockState();
                            if (s == null) s = Blocks.GRASS_BLOCK.defaultBlockState();
                        }
                        out[(y * 16 + z) * 16 + x] = s == null || s.isAir() ? 0 : colour(s);
                    }
                }
                nanos.add(System.nanoTime() - t);
                return out;
            });
        }

        static int colour(BlockState s) {
            int c = s.getBlock().defaultMapColor().col;
            return c == 0 ? 0xFF9FB0B8 : 0xFF000000 | c;
        }

        int trace(double ox, double oy, double oz, double dx, double dy, double dz, double reach) {
            int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz), face = 1;
            int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
            double ax = Math.abs(1 / dx), ay = Math.abs(1 / dy), az = Math.abs(1 / dz);
            double tx = (dx > 0 ? x + 1 - ox : ox - x) * ax, ty = (dy > 0 ? y + 1 - oy : oy - y) * ay, tz = (dz > 0 ? z + 1 - oz : oz - z) * az, t = 0;
            int px = Integer.MIN_VALUE, py = 0, pz = 0;
            int[] cube = NONE;
            while (t < reach) {
                if (x >> 4 != px || y >> 4 != py || z >> 4 != pz) { px = x >> 4; py = y >> 4; pz = z >> 4; cube = cube(px, py, pz); }
                int c = cube.length == 0 ? 0 : cube[((y & 15) * 16 + (z & 15)) * 16 + (x & 15)];
                if (c != 0) {
                    double light = face == 1 ? sy < 0 ? 1.0 : 0.45 : face == 0 ? 0.62 : 0.8, fog = Math.pow(t / reach, 1.6) * 0.8;
                    int out = 0;
                    for (int n = 0; n < 24; n += 8) out |= (int) ((c >> n & 255) * light * (1 - fog) + (0xBFD0DE >> n & 255) * fog) << n;
                    return out;
                }
                if (tx < ty && tx < tz) { t = tx; tx += ax; x += sx; face = 0; }
                else if (ty < tz) { t = ty; ty += ay; y += sy; face = 1; if (y < -60 || dy > 0 && y > 600) break; }
                else { t = tz; tz += az; z += sz; face = 2; }
            }
            return 0xBFD0DE;
        }
    }
}
