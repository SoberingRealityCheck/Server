package dev.elysium.teton;

/** Small deterministic value noise shared by the placeholder and the material rules. */
final class TerrainNoise {
    private TerrainNoise() {}

    private static double lattice(int x, int z, int seed) {
        int h = x * 0x27d4eb2d ^ z * 0x165667b1 ^ seed * 0x9e3779b9;
        h = (h ^ (h >>> 15)) * 0x85ebca6b;
        h = (h ^ (h >>> 13)) * 0xc2b2ae35;
        h ^= h >>> 16;
        return (h >>> 1) * (1.0 / Integer.MAX_VALUE) * 2 - 1;
    }

    /** Smooth noise in [-1, 1] with unit feature spacing. */
    static double value(double x, double z, int seed) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = lattice(ix, iz, seed), b = lattice(ix + 1, iz, seed);
        double c = lattice(ix, iz + 1, seed), d = lattice(ix + 1, iz + 1, seed);
        double top = a + (b - a) * fx;
        return top + (c + (d - c) * fx - top) * fz;
    }

    /** Ridged fractal in [0, 1]: 1 on sharp crests. */
    static double ridged(double x, double z, int seed, int octaves) {
        double sum = 0, amp = 1, norm = 0;
        for (int i = 0; i < octaves; i++) {
            double n = 1 - Math.abs(value(x, z, seed + i));
            sum += n * n * amp;
            norm += amp;
            amp *= 0.5;
            x *= 2.03;
            z *= 2.03;
        }
        return sum / norm;
    }

    static double smooth(double lo, double hi, double v) {
        double t = Math.max(0, Math.min(1, (v - lo) / (hi - lo)));
        return t * t * (3 - 2 * t);
    }
}
