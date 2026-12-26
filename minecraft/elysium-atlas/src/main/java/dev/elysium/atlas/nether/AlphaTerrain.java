package dev.elysium.atlas.nether;

import java.util.ArrayList;
import java.util.List;

/**
 * The shape of one field of alpha islands, the way the first Minecraft made land: 3D noise sampled on a coarse
 * 4x8x4 lattice and interpolated, two noises with a third choosing between them. Every answer is a pure
 * function of position and the field's salt. No Minecraft classes, so it can be drawn outside the game.
 */
public final class AlphaTerrain {
    public static final int LAVA = 32, ROOF = 118, RIM = 50;

    /** A square bite taken out of the land, on chunk lines: the flat cliff of a chunk that never matched. */
    public record Cut(int x0, int z0, int x1, int z1) {
        boolean holds(int x, int z) { return x >= x0 && x < x1 && z >= z0 && z < z1; }
    }

    public final int x, z, radius;
    public final long salt;
    private final double phase, threshold, lift;
    public final List<Cut> cuts = new ArrayList<>();

    public AlphaTerrain(int x, int z, int radius, long salt) {
        this.x = x; this.z = z; this.radius = radius; this.salt = salt;
        phase = rand(1, 0, 0) * 2 * Math.PI;
        threshold = 0.04 + 0.08 * rand(2, 0, 0);       // how broken up this field is
        lift = -6 + 12 * rand(3, 0, 0);                // how high it rides
        int n = 2 + (int) (rand(4, 0, 0) * 4);
        for (int k = 0; k < n; k++) {
            double a = rand(5, k, 0) * 2 * Math.PI, r = radius * 0.75 * Math.sqrt(rand(6, k, 0));
            int cx = (x + (int) (r * Math.cos(a))) & ~15, cz = (z + (int) (r * Math.sin(a))) & ~15;
            int across = rand(7, k, 0) < 0.7 ? 16 : 32, along = 32 + 16 * (int) (rand(8, k, 0) * 2);
            boolean east = rand(9, k, 0) < 0.5;
            cuts.add(new Cut(cx, cz, cx + (east ? along : across), cz + (east ? across : along)));
        }
    }

    /** Distance from the centre, 1 at the wavy outline. */
    public double depth(int bx, int bz) {
        double dx = bx - x, dz = bz - z, r = Math.sqrt(dx * dx + dz * dz), a = Math.atan2(dz, dx);
        return r / (radius * (1 + 0.10 * Math.sin(3 * a + phase) + 0.06 * Math.sin(8 * a - 2 * phase)));
    }

    /** The first block of the painted sky in a column; only meaningful inside the outline. */
    public int ceiling(int bx, int bz) {
        double d = Math.min(1, depth(bx, bz));
        return (int) Math.round(RIM + (ROOF - RIM) * Math.sqrt(1 - d * d * d * d));
    }

    /** Density at a lattice point: solid where above zero. */
    private double lattice(int bx, int by, int bz) {
        // a slow warp keeps neighbouring islands from sharing one size of bulge
        double grain = 0.75 + 0.9 * clamp(value(43, bx / 130.0, 0, bz / 130.0) + 0.5, 0, 1);
        double sx = 36.0 * grain, sy = 19.0 * grain;
        // measured from the field's centre: the changing grain would tear large coordinates into rings
        double px = (bx - x) / sx, py = by / sy, pz = (bz - z) / sx;
        double low = fbm(11, px, py, pz), high = fbm(23, px, py, pz);
        double pick = clamp(value(37, bx / 60.0, by / 40.0, bz / 60.0) * 4.0 + 0.5, 0, 1);
        double v = low + (high - low) * pick;
        double t = threshold;
        double floor = 46 + lift, top = 92 + lift;
        if (by < floor) {
            // here and there the land comes down to the lava as a shore
            double shore = clamp(value(41, bx / 56.0, 0, bz / 56.0) * 4.0 - 0.3, 0, 1);
            t += (floor - by) / 16.0 * (1 - 0.9 * shore);
            v += 0.12 * shore;
        }
        if (by > top) t += (by - top) / 20.0;
        double d = depth(bx, bz);
        if (d > 0.74) t += (d - 0.74) * 4.0;
        t += Math.max(0, by - (ceiling(bx, bz) - 20)) / 8.0;     // headroom under the sky
        return v - t;
    }

    /** Solid flags for one column, index 0 at the lava surface (y = LAVA). */
    public boolean[] column(int bx, int bz, Cache cache) {
        boolean[] out = new boolean[ROOF - LAVA];
        if (depth(bx, bz) >= 1) return out;
        for (Cut c : cuts) if (c.holds(bx, bz)) return out;
        int i = Math.floorDiv(bx, 4), k = Math.floorDiv(bz, 4);
        double fx = (bx - i * 4) / 4.0, fz = (bz - k * 4) / 4.0;
        double[] a = cache.get(i, k), b = cache.get(i + 1, k), c = cache.get(i, k + 1), d = cache.get(i + 1, k + 1);
        for (int y = LAVA; y < ROOF; y++) {
            int j = (y - LAVA) / 8;
            double fy = (y - LAVA - j * 8) / 8.0;
            double lo = (a[j] * (1 - fx) + b[j] * fx) * (1 - fz) + (c[j] * (1 - fx) + d[j] * fx) * fz;
            double hi = (a[j + 1] * (1 - fx) + b[j + 1] * fx) * (1 - fz) + (c[j + 1] * (1 - fx) + d[j + 1] * fx) * fz;
            out[y - LAVA] = lo + (hi - lo) * fy > 0;
        }
        return out;
    }

    /** Lattice columns already worked out; one per caller, not shared between threads. */
    public final class Cache {
        private final java.util.HashMap<Long, double[]> map = new java.util.HashMap<>();

        double[] get(int i, int k) {
            return map.computeIfAbsent((long) i << 32 ^ (k & 0xffffffffL), key -> {
                double[] col = new double[(ROOF - LAVA) / 8 + 2];
                for (int j = 0; j < col.length; j++) col[j] = lattice(i * 4, LAVA + j * 8, k * 4);
                return col;
            });
        }
    }

    /** 0..1, fixed for this field and these three numbers. */
    public double rand(int a, int b, int c) {
        return (StarCaverns.mix(salt ^ a * 0x9E3779B97F4A7C15L ^ StarCaverns.mix(b * 0xC2B2AE3D27D4EB4FL ^ c * 0x165667B19E3779F9L)) >>> 11) * 0x1.0p-53;
    }

    /** Smooth noise in -0.5..0.5. */
    public double value(int which, double px, double py, double pz) {
        int i = (int) Math.floor(px), j = (int) Math.floor(py), k = (int) Math.floor(pz);
        double fx = ease(px - i), fy = ease(py - j), fz = ease(pz - k);
        double v = 0;
        for (int n = 0; n < 8; n++) {
            int di = n & 1, dj = n >> 1 & 1, dk = n >> 2;
            v += rand(which, i + di, (j + dj) * 4099 + (k + dk) * 1000003)
                    * (di == 1 ? fx : 1 - fx) * (dj == 1 ? fy : 1 - fy) * (dk == 1 ? fz : 1 - fz);
        }
        return v - 0.5;
    }

    private double fbm(int which, double px, double py, double pz) {
        return value(which, px, py, pz) + 0.5 * value(which + 1, px * 2.1, py * 2.1, pz * 2.1)
                + 0.28 * value(which + 2, px * 4.3, py * 4.3, pz * 4.3);
    }

    private static double ease(double t) { return t * t * (3 - 2 * t); }
    private static double clamp(double v, double lo, double hi) { return v < lo ? lo : v > hi ? hi : v; }
}
