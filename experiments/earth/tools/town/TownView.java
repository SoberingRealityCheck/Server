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
 * -Dseed=N picks the world's seed. -Dfar=true draws what lies past 200 m as the game does, in far voxels of 2 to 64 m.
 * The last line says how much of the picture above the horizon is covered: near and far drawing should agree.
 * TILES holds towns/v1/*.etn; y is metres above the ground. One ray per pixel, coloured by the blocks' map colours.
 */
public final class TownView {
    static BlockState LAND;
    static final int GROUND = Integer.getInteger("ground", 0), W = 960, H = 540;

    /** -Dtide=Y floods what lies lower. -Dheights=FILE: "x0 z0 step wide high" and heights row by row, in place of flat ground. */
    /** -Dland=CACHE,URL: the real ground, from a tile service; needs tools/subway's Heights beside it. */
    private static final String REAL = System.getProperty("land");
    private static final dev.elysium.earth.gen.Land land = REAL == null ? null : real();
    private static dev.elysium.earth.gen.Land real() { String[] a = REAL.split(","); return dev.elysium.earth.gen.Heights.open(a[0], a[1]); }
    private static final java.util.concurrent.ConcurrentHashMap<Long, Float> known = new java.util.concurrent.ConcurrentHashMap<>();
    private static double real(double x, double z) {
        // Kept at every fourth metre: the mapped ground is no finer.
        int i = (int) Math.floor(x / 4), j = (int) Math.floor(z / 4);
        double u = x / 4 - i, v = z / 4 - j;
        return (corner(i, j) * (1 - u) + corner(i + 1, j) * u) * (1 - v) + (corner(i, j + 1) * (1 - u) + corner(i + 1, j + 1) * u) * v;
    }
    private static double corner(int i, int j) {
        long key = (long) i << 32 | j & 0xFFFFFFFFL;
        Float had = known.get(key);
        if (had != null) return had;
        for (int tries = 0; ; tries++) try {
            var s = new dev.elysium.earth.gen.Land.Sample();
            land.at(1, i * 4.0, j * 4.0, s);
            known.put(key, (float) s.ground);
            return s.ground;
        } catch (dev.elysium.earth.gen.TileSource.Missing later) {
            if (tries > 300) throw later;
            try { Thread.sleep(500); } catch (InterruptedException stop) { throw new RuntimeException(stop); }
        }
    }

    static float[] heights; static int hx, hz, hs, hw, hh;
    static double height(double x, double z) {
        if (land != null) return real(x, z);
        if (heights == null) return GROUND;
        double u = Math.clamp((x - hx) / hs, 0, hw - 1.001), v = Math.clamp((z - hz) / hs, 0, hh - 1.001);
        int i = (int) u, j = (int) v, n = j * hw + i;
        return (heights[n] * (1 - u + i) + heights[n + 1] * (u - i)) * (1 - v + j) + (heights[n + hw] * (1 - u + i) + heights[n + hw + 1] * (u - i)) * (v - j);
    }
    static int surface(Towns t, int x, int z) { int f = t == null ? Towns.NOTHING : t.floor(x, z); return f != Towns.NOTHING ? f : (int) Math.floor(height(x + 0.5, z + 0.5)); }
    static Towns made;
    /** -Dvisited=FILE: cube columns, "x z" a line, that people had been in before there was any new kind of thing. */
    static final java.util.Set<Long> VISITED = new java.util.HashSet<>();
    static {
        if (System.getProperty("visited") != null) try {
            for (String line : java.nio.file.Files.readAllLines(Path.of(System.getProperty("visited")))) { String[] w = line.split(" "); VISITED.add(Long.parseLong(w[0]) << 32 | Integer.parseInt(w[1]) & 0xFFFFFFFFL); }
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    /** The towns of a folder of tiles, standing on flat ground. */
    static Towns towns(String tiles) {
        if (System.getProperty("heights") != null) try (var in = new java.util.Scanner(new java.io.BufferedInputStream(new java.io.FileInputStream(System.getProperty("heights"))))) {
            hx = in.nextInt(); hz = in.nextInt(); hs = in.nextInt(); hw = in.nextInt(); hh = in.nextInt();
            float[] all = new float[hw * hh];
            for (int n = 0; n < all.length; n++) all[n] = Float.parseFloat(in.next());
            heights = all;
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        return made = new Towns(new TileSource.Folder(Path.of(tiles)), new Towns.Land() {
            public double ground(int level, double x, double z) { return height(x, z); }
            public double smooth(double x, double z) { return height(x, z); }
            public int surfaceY(int x, int z) { return surface(made, x, z); }
            public int waterY(int x, int z) { int tide = Integer.getInteger("tide", Integer.MIN_VALUE); return (heights != null || land != null) && surface(made, x, z) >= tide ? Integer.MIN_VALUE : tide; }
            public boolean older(String kind, double x, double z, int reach) {
                for (int cz = (int) z - reach >> 4; cz <= (int) z + reach >> 4; cz++) for (int cx = (int) x - reach >> 4; cx <= (int) x + reach >> 4; cx++) if (VISITED.contains((long) cx << 32 | cz & 0xFFFFFFFFL)) return true;
                return false;
            }
            public boolean wet(double x, double z) { return Boolean.getBoolean("wet"); }
            public int tide(double x, double z) { return Integer.getInteger("tide", Integer.MIN_VALUE); }
            public dev.elysium.earth.town.Decay decay(double x, double z) { double[] at = dev.elysium.earth.WorldFrame.toLonLat(x, z); return dev.elysium.earth.town.Decay.at(at[0], at[1]); }
            public dev.elysium.earth.town.Flora flora(int level, double x, double z) {
                BlockState soil = soil(level, x, z), leaf = Blocks.OAK_LEAVES.defaultBlockState();
                return new dev.elysium.earth.town.Flora(soil == null ? Blocks.GRASS_BLOCK.defaultBlockState() : soil, soil == null ? Blocks.COARSE_DIRT.defaultBlockState() : soil, new BlockState[]{leaf});
            }
            public BlockState soil(int level, double x, double z) { return decay(x, z).dust() > 0.45 ? Blocks.SAND.defaultBlockState() : null; }
        }, Long.getLong("seed", 1));
    }

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Towns towns = towns(a[0]);
        int x0 = Integer.parseInt(a[2]), z0 = Integer.parseInt(a[3]);
        double[] at = dev.elysium.earth.WorldFrame.toLonLat(x0, z0);
        dev.elysium.earth.town.Decay decay = dev.elysium.earth.town.Decay.at(at[0], at[1]);
        LAND = (decay.dust() > 0.45 ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState();
        System.out.println(decay);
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
                image.setRGB(px, py, cubes.look(x0 + 0.5, GROUND + y0, z0 + 0.5, dx / l, dy / l, dz / l, reach, dy > 0));
            }
        });
        ImageIO.write(image, "png", new java.io.File(a[1]));
        System.out.printf("%s: %.1f s, %d cubes of 16, mean %.2f ms each, %.1f%% covered above the horizon%n", a[1], (System.nanoTime() - start) / 1e9, cubes.made.size(), cubes.nanos.sum() / 1e6 / Math.max(1, cubes.made.size()), 100.0 * cubes.covered.sum() / Math.max(1, cubes.above.sum()));
    }

    static void report(Towns towns, int x0, int z0) throws Exception {
        java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
        towns.holds(x0, z0).forEach(System.out::println);
        if (Boolean.getBoolean("holds")) return;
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
        java.util.Set<String> lying = new java.util.TreeSet<>();
        for (int z = z0 - 2500; z < z0 + 2500; z += 9) for (int x = x0 - 2500; x < x0 + 2500; x += 9) { String d = towns.describe(new net.minecraft.core.BlockPos(x, 0, z)); if (d.startsWith("wreck")) lying.add(d); }
        lying.forEach(System.out::println);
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
            int top = tops.computeIfAbsent((long) cx << 32 | cz & 0xFFFFFFFFL, k -> Math.max(heights == null && land == null ? GROUND : 60, towns.top(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)));
            if (cy << 4 > top || cy < (GROUND >> 4) - 5) return NONE;
            return made.computeIfAbsent(((long) cx & 0x3FFFFFF) << 38 | ((long) cz & 0x3FFFFFF) << 12 | cy & 0xFFF, k -> {
                long t = System.nanoTime();
                int[] out = new int[4096];
                BlockState[] c = new BlockState[16];
                for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    int ground = surface(towns, (cx << 4) + x, (cz << 4) + z);
                    java.util.Arrays.fill(c, null);
                    towns.look((cx << 4) + x, cy << 4, (cz << 4) + z, c);
                    for (int y = 0; y < 16; y++) {
                        BlockState s = c[y];
                        if (s == null && (cy << 4) + y <= ground) {
                            s = (cy << 4) + y == ground ? towns.cover((cx << 4) + x, (cz << 4) + z, 1, false) : Blocks.DIRT.defaultBlockState();
                            if (s == null) s = LAND;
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

        final java.util.concurrent.atomic.LongAdder covered = new java.util.concurrent.atomic.LongAdder(), above = new java.util.concurrent.atomic.LongAdder();
        final java.util.concurrent.ConcurrentHashMap<Long, int[]> columns = new java.util.concurrent.ConcurrentHashMap<>();
        static final boolean FAR = Boolean.getBoolean("far");
        static final int SKY = 0xBFD0DE, NEAR = 200;

        int look(double ox, double oy, double oz, double dx, double dy, double dz, double reach, boolean up) {
            int c = 0;
            if (!FAR) c = trace(ox, oy, oz, dx, dy, dz, 0, reach, reach, 1);
            else {
                double from = 0, flat = Math.max(Math.abs(dx), Math.abs(dz)) + 1e-9;
                for (int v = 1; v <= 64 && c == 0 && from < reach; v *= 2) {
                    double to = Math.min(reach, (v == 1 ? NEAR : 352.0 * v) / flat);
                    c = trace(ox, oy, oz, dx, dy, dz, from, to, reach, v);
                    from = to;
                }
            }
            if (up) { above.increment(); if (c != 0) covered.increment(); }
            return c == 0 ? SKY : c;
        }

        /** Colours of a far column's voxels, from one section below the ground up, 16 x 16 each layer. */
        int[] column(int v, int cx, int cz) {
            return columns.computeIfAbsent((long) Integer.numberOfTrailingZeros(v) << 56 | ((long) cx & 0xFFFFFFF) << 28 | (long) cz & 0xFFFFFFF, k -> {
                int w = 16 * v, high = (int) Math.ceil(900.0 / w) * 16, y0 = -w;
                int[] out = new int[high * 256];
                BlockState grass = LAND;
                for (int n = 0; n < 16 * 256; n++) out[n] = colour(grass);
                towns.far(Integer.numberOfTrailingZeros(v), cx * w, y0, cz * w, high, (vx, vy, vz, s) -> { if (vx >= 0 && vz >= 0 && vx < 16 && vz < 16 && vy >= 0 && vy < high) out[(vy * 16 + vz) * 16 + vx] = s.isAir() ? 0 : colour(s); });
                return out;
            });
        }

        /** The colour a ray meets between two distances, or 0. */
        int trace(double ox, double oy, double oz, double dx, double dy, double dz, double from, double to, double reach, int v) {
            ox = (ox + dx * from) / v; oy = (oy + dy * from) / v; oz = (oz + dz * from) / v;
            double end = (to - from) / v;
            int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz), face = 1;
            int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
            double ax = Math.abs(1 / dx), ay = Math.abs(1 / dy), az = Math.abs(1 / dz);
            double tx = (dx > 0 ? x + 1 - ox : ox - x) * ax, ty = (dy > 0 ? y + 1 - oy : oy - y) * ay, tz = (dz > 0 ? z + 1 - oz : oz - z) * az, t = 0;
            int px = Integer.MIN_VALUE, py = 0, pz = 0;
            int[] cube = NONE;
            while (t < end) {
                if (x >> 4 != px || v == 1 && y >> 4 != py || z >> 4 != pz) { px = x >> 4; py = y >> 4; pz = z >> 4; cube = v == 1 ? cube(px, py, pz) : column(v, px, pz); }
                int at = ((v == 1 ? y & 15 : y + 16) * 16 + (z & 15)) * 16 + (x & 15), c = at < 0 || at >= cube.length ? 0 : cube[at];
                if (c != 0) {
                    double light = face == 1 ? sy < 0 ? 1.0 : 0.45 : face == 0 ? 0.62 : 0.8, fog = Math.pow((from + t * v) / reach, 1.6) * 0.8;
                    int out = 0xFF000000;
                    for (int n = 0; n < 24; n += 8) out |= (int) ((c >> n & 255) * light * (1 - fog) + (SKY >> n & 255) * fog) << n;
                    return out;
                }
                if (tx < ty && tx < tz) { t = tx; tx += ax; x += sx; face = 0; }
                else if (ty < tz) { t = ty; ty += ay; y += sy; face = 1; if (y * v < -60 || dy > 0 && y * v > 800) break; }
                else { t = tz; tz += az; z += sz; face = 2; }
            }
            return 0;
        }
    }
}
