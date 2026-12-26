package dev.elysium.earth.gen;

/** Seeded value noise over metres. */
public final class Noise {
    private final long seed;
    public Noise(long seed) { this.seed = seed; }

    public double hash(long i, long j, int salt) {
        long h = seed + i * 0x9E3779B97F4A7C15L + j * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
    }

    /** Smooth noise with features about {@code size} wide, -1..1. */
    public double at(double x, double z, double size, int salt) {
        double u = x / size, v = z / size;
        long i = (long) Math.floor(u), j = (long) Math.floor(v);
        double a = fade(u - i), b = fade(v - j);
        double top = hash(i, j, salt) * (1 - a) + hash(i + 1, j, salt) * a, bottom = hash(i, j + 1, salt) * (1 - a) + hash(i + 1, j + 1, salt) * a;
        return 2 * (top * (1 - b) + bottom * b) - 1;
    }

    /** The same spread about evenly over 0..1 and ragged at its edges, for patches that cover a wanted share. */
    public double even(double x, double z, double size, int salt) {
        return 1 / (1 + Math.exp(-6.5 * (0.75 * at(x, z, size, salt) + 0.25 * at(x, z, size / 5, salt + 100))));
    }

    private static double fade(double t) { return t * t * (3 - 2 * t); }
}
