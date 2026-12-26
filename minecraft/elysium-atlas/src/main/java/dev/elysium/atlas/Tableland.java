package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Canyon-and-mesa country as flat rock levels: a broad bench, gorges cut into it along real drainage, and mesas in
 * one or two tiers standing on it. Every level follows the same beds across a whole view, which is what reads as
 * layered land from far off. Settings are a region's "tableland" block; [lo, hi] values are drawn from the world seed.
 *
 * Levels are measured from a smoothed copy of the atlas ground, so the country still rises and falls with the map.
 */
final class Tableland {
    record Settings(double drop, double tier1, double tier2, double gorge, double inner, double basin, double mesa,
                    double width) {}

    /** What the drainage exemplar reads at a point: height above its nearest channel, in relief units. */
    interface Drainage { double at(double x, double z); }

    private static final int NODE = 256, SPREAD = 192;

    private static BlockState block(String name) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:" + name)).defaultBlockState();
    }

    private static final BlockState SMOOTH_SANDSTONE = block("smooth_sandstone"), SANDSTONE = block("sandstone"),
            BROWN_TERRACOTTA = block("brown_terracotta"), TERRACOTTA = block("terracotta"), RED_TERRACOTTA = block("red_terracotta"),
            ORANGE_TERRACOTTA = block("orange_terracotta"), RED_SANDSTONE = block("red_sandstone"),
            RED_SAND = block("red_sand"), COARSE_DIRT = block("coarse_dirt");
    private final Atlas atlas;
    private final ConcurrentHashMap<Long, Float> nodes = new ConcurrentHashMap<>();

    Tableland(Atlas atlas) { this.atlas = atlas; }

    static Settings parse(JsonObject o) {
        if (o == null) return null;
        return new Settings(draw(o, "drop", 8, 14, 1), draw(o, "tier1", 34, 56, 2), draw(o, "tier2", 24, 42, 3),
                draw(o, "gorge", 24, 36, 4), draw(o, "inner", 14, 26, 5), draw(o, "basin", 1500, 2200, 6),
                draw(o, "mesa", 420, 600, 7), draw(o, "width", 0.22, 0.3, 8));
    }

    private static double draw(JsonObject o, String key, double lo, double hi, int salt) {
        if (o.has(key) && o.get(key).isJsonArray()) {
            JsonArray a = o.getAsJsonArray(key);
            lo = a.get(0).getAsDouble();
            hi = a.get(1).getAsDouble();
        } else if (o.has(key)) return o.get(key).getAsDouble();
        return lo + (hi - lo) * AtlasLevel.noise(salt, 7, seed(200));
    }

    /** The level of the broad bench: everything else is measured from it. */
    double bench(Settings s, double x, double z) {
        double u = x / NODE, v = z / NODE;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fu = smooth(u - i), fv = smooth(v - j);
        double base = lerp(lerp(node(i, j), node(i + 1, j), fu), lerp(node(i, j + 1), node(i + 1, j + 1), fu), fv);
        return base - s.drop;
    }

    private double node(int i, int j) {
        long key = (long) i << 32 ^ (j & 0xffffffffL);
        Float known = nodes.get(key);
        if (known != null) return known;
        double sum = 0, weights = 0;
        for (int a = -3; a <= 3; a++)
            for (int b = -3; b <= 3; b++) {
                double w = 1.0 / (1 + a * a + b * b);
                sum += w * atlas.heightOrOcean(i * (double) NODE + a * SPREAD, j * (double) NODE + b * SPREAD);
                weights += w;
            }
        if (nodes.size() > 100_000) nodes.clear();
        nodes.put(key, (float) (sum / weights));
        return sum / weights;
    }

    /** The ground of the tableland at a column. "stream" is the distance to the nearest baked river or creek. */
    double height(Settings s, double x, double z, double stream, Drainage water) {
        double bench = bench(s, x, z);
        // ragged in plan, at two sizes: alcoves and buttresses instead of round blobs
        double wx = x + 55 * noise(x, z, 240, 201) + 16 * noise(x, z, 55, 202) + 5 * noise(x, z, 17, 203);
        double wz = z + 55 * noise(x, z, 240, 204) + 16 * noise(x, z, 55, 205) + 5 * noise(x, z, 17, 206);
        double ground = bench + 1.6 * noise(x, z, 140, 207);

        // mesas: clustered, with wide open basins between the clusters
        double open = smooth((unit(x, z, s.basin, 208) - 0.3) / 0.4);
        double field = 0.75 * noise(wx, wz, s.mesa, 209) + 0.35 * noise(wx, wz, s.mesa * 0.36, 210);
        double q = (field - lerp(0.15, 1.15, open)) * s.mesa * 0.3;             // blocks inside (+) or outside (-) the cliff
        double mesa = tier(q, s.tier1) + tier(q - 0.22 * s.mesa, s.tier2);
        if (mesa > 0) ground += mesa;

        // gorges: a sheer rim, a ledge, then a narrower inner gorge; a second, larger network makes the trunk canyons
        if (q < -30) {
            // gorges die out towards baked water, which keeps its level: cut on both sides it would run along a causeway
            double away = smooth((-30 - q) / 20) * smooth((stream - 40) / 130);
            double near = water.at(wx, wz), trunk = water.at(wx / 2.6 + 9000, wz / 2.6 - 7000);
            double cut = Math.max(gorge(s, near, s.width * 0.8, 0.6), gorge(s, trunk, s.width, 1));
            ground -= cut * away;
        }
        return ground;
    }

    /** A talus slope up to the foot of a sheer cliff, then flat on top. */
    private static double tier(double q, double height) {
        return height * (0.32 * clamp((q + 26) / 26) + 0.68 * clamp(q / 3.5));
    }

    private static double gorge(Settings s, double m, double width, double scale) {
        double wall = clamp((width - m) / 0.012), talus = clamp((width * 0.8 - m) / (width * 0.35));
        double inner = clamp((width * 0.3 - m) / 0.012);
        return scale * (s.gorge * (0.62 * wall + 0.38 * talus) + s.inner * inner);
    }

    /**
     * The rock bed at altitude y, in the colours of the Jemez and Abiquiu country: orange-red sandstone cliffs over
     * red-brown slopes, stretches of tan ledge along the gorge rims and a cream cap under each mesa top. "above" is y measured
     * from the bench.
     */
    BlockState rock(Settings s, double x, double z, int y) {
        double above = y - bench(s, x, z) + 0.8 * noise(x, z, 60, 211);
        // thick beds of strongly different shades, so the layers still read from far off; the order starts where the seed says
        int bed = Math.floorMod((int) Math.floor(above / 4.0) + (int) Math.floorMod(Atlas.worldSeed, 6L), 6);
        if (above >= -3.5 && above < 2.5) {   // mostly red ledges; pale stone only in stretches, never a white outline
            if (noise(x, z, 150, 217) + 0.4 * noise(x, z, 24, 218) < 0.9) return above < -1.5 ? RED_TERRACOTTA : RED_SANDSTONE;
            return above < -1.5 ? SANDSTONE : SMOOTH_SANDSTONE;
        }
        if (above < -3.5) return bed == 0 || bed == 3 ? BROWN_TERRACOTTA : bed == 2 ? TERRACOTTA : RED_TERRACOTTA;
        if (above < s.tier1 * 0.32) return bed % 2 == 0 ? TERRACOTTA : RED_TERRACOTTA;
        if (cap(above, s.tier1) || cap(above, s.tier1 + s.tier2)) return SMOOTH_SANDSTONE;
        return bed == 1 || bed == 4 ? RED_TERRACOTTA : bed == 5 ? ORANGE_TERRACOTTA : RED_SANDSTONE;
    }

    /**
     * What level ground on the tableland is made of: red earth and bare rock in drifting patches. Null leaves the
     * biome's own soil on more than half of it, where the dry grass, sage and juniper grow.
     */
    BlockState earth(double x, double z) {
        double n = noise(x, z, 46, 212) + 0.5 * noise(x, z, 13, 213);
        if (n > -0.15) return null;
        double m = noise(x, z, 90, 215) + 0.5 * noise(x, z, 17, 216);
        return m > 1.1 ? RED_SAND : m > -0.4 ? TERRACOTTA : COARSE_DIRT;   // muted reds and tans, so the cliffs stand out
    }

    /** How far above the bench the tallest mesa top stands. */
    double top(Settings s) { return s.tier1 + s.tier2; }

    private static boolean cap(double above, double top) { return above >= top - 3 && above < top + 2; }

    private static double noise(double x, double z, double wavelength, int salt) {
        return (AtlasLevel.noise(x / wavelength, z / wavelength, seed(salt)) - 0.5) * 4.2;
    }

    private static double unit(double x, double z, double wavelength, int salt) {
        return clamp(0.5 + 0.3 * noise(x, z, wavelength, salt));
    }

    private static int seed(int salt) {
        return (int) (((Atlas.worldSeed + salt) * 0x9E3779B97F4A7C15L) >>> 32);
    }

    private static double clamp(double t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
    private static double smooth(double t) { t = clamp(t); return t * t * (3 - 2 * t); }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
}
