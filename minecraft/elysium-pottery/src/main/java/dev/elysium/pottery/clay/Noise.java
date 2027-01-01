package dev.elysium.pottery.clay;

/** Seeded noise. Everything random about a pot comes from here and the pot's own seed, so it looks the same on every machine. */
public final class Noise {
    private Noise() {}

    static int hash(long seed, int x, int y, int z) {
        long h = seed * 0x9E3779B97F4A7C15L ^ x * 0xC2B2AE3D27D4EB4FL ^ y * 0x165667B19E3779F9L ^ z * 0x27D4EB2F165667C5L;
        h = (h ^ h >>> 29) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 32) * 0x94D049BB133111EBL;
        return (int) (h ^ h >>> 31);
    }

    /** 0 to 1 */
    public static float unit(long seed, int x, int y, int z) { return (hash(seed, x, y, z) >>> 8) / 16777216f; }

    /** Smooth, 0 to 1, mostly near the middle. */
    static float smooth(long seed, float x, float y, float z) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y), k = (int) Math.floor(z);
        float u = ease(x - i), v = ease(y - j), w = ease(z - k), sum = 0;
        for (int c = 0; c < 8; c++) {
            int a = c & 1, b = c >> 1 & 1, d = c >> 2;
            sum += unit(seed, i + a, j + b, k + d) * (a == 1 ? u : 1 - u) * (b == 1 ? v : 1 - v) * (d == 1 ? w : 1 - w);
        }
        return sum;
    }

    /** Which of a scatter of cells holds this spot of an unrolled wall. Joins up after {@code around} cells. */
    static int cell(long seed, float u, float v, int around) {
        int i = (int) Math.floor(u), j = (int) Math.floor(v), best = 0;
        float near = 99;
        for (int a = -1; a < 2; a++) for (int b = -1; b < 2; b++) {
            int p = Math.floorMod(i + a, around), q = j + b;
            float dx = i + a + .1f + .8f * unit(seed, p, q, 0) - u, dy = q + .1f + .8f * unit(seed, p, q, 1) - v, d = dx * dx + dy * dy;
            if (d < near) { near = d; best = hash(seed, p, q, 2); }
        }
        return best;
    }

    /** How near the middle of a cell, in cells; each has its own size. Less than 0 is inside its blot. */
    static float blot(long seed, float u, float v, int around, float size) {
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        float near = 99;
        for (int a = -1; a < 2; a++) for (int b = -1; b < 2; b++) {
            int p = Math.floorMod(i + a, around), q = j + b;
            float dx = i + a + unit(seed, p, q, 0) - u, dy = q + unit(seed, p, q, 1) - v;
            near = Math.min(near, (float) Math.sqrt(dx * dx + dy * dy) - size * (.25f + unit(seed, p, q, 2)));
        }
        return near;
    }

    private static float ease(float t) { return t * t * (3 - 2 * t); }
}
