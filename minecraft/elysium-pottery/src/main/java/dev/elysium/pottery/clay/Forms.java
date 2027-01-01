package dev.elysium.pottery.clay;

import java.util.Random;

/** Shapes drawn by rule from a seed: for tests, and for pots that nobody at hand has thrown. */
public enum Forms {
    //      height    points up the wall as share of height, then radius from..to
    MUG(7, 9, new float[][]{{0, 2.8f, 3.4f}, {.15f, 3.2f, 3.8f}, {.6f, 3.1f, 4}, {1, 3, 3.8f}}),
    MESA_MUG(7, 9, new float[][]{{0, 3.6f, 4.2f}, {.2f, 4, 4.6f}, {.6f, 3.2f, 3.7f}, {1, 2.5f, 3}}),
    TEA_BOWL(5, 7, new float[][]{{0, 2, 2.5f}, {.14f, 2, 2.5f}, {.3f, 3.6f, 4.6f}, {.7f, 4.4f, 5.2f}, {1, 4.3f, 5.5f}}),
    CONE_BOWL(5, 6, new float[][]{{0, 1.6f, 2}, {.17f, 1.6f, 2}, {.6f, 4, 4.6f}, {1, 5.4f, 6.2f}}),
    BOWL(4, 6, new float[][]{{0, 2.4f, 3}, {.2f, 2.6f, 3.2f}, {.55f, 5, 5.8f}, {1, 6, 7.2f}}),
    VASE(12, 16, new float[][]{{0, 2.4f, 3.2f}, {.3f, 3.6f, 5}, {.62f, 4.4f, 6}, {.84f, 1.8f, 2.6f}, {.92f, 1.8f, 2.5f}, {1, 2.5f, 3.4f}}),
    BOTTLE(11, 15, new float[][]{{0, 3, 4}, {.25f, 4, 5.2f}, {.5f, 3, 4.2f}, {.7f, 1.4f, 1.8f}, {.9f, 1.3f, 1.6f}, {1, 1.9f, 2.4f}}),
    JAR(9, 13, new float[][]{{0, 3, 4}, {.5f, 5, 6.6f}, {.8f, 4.4f, 5.6f}, {.88f, 3.4f, 4.4f}, {1, 3.8f, 4.8f}});

    private final int low, high;
    private final float[][] points;
    Forms(int low, int high, float[][] points) { this.low = low; this.high = high; this.points = points; }

    /** As some potter's hands would leave it, steady or not. */
    public Form throwOne(Random random) { return by(profile(random), random, .25f + .75f * random.nextFloat()); }

    /** @param haste 0 a master's, 1 a beginner's */
    public static Form by(byte[] quarters, Random random, float haste) {
        int n = Form.SIDES, h = quarters.length - 1;
        byte[] grid = new byte[(h + 1) * n], lift = new byte[n], marks = new byte[h + 1];
        float lean = .55f * haste * random.nextFloat(), way = random.nextFloat(), oval = .3f * haste * random.nextFloat(), across = random.nextFloat();
        long seed = random.nextLong();
        float turns = .1f + .15f * random.nextFloat(), up = (1 + 2.5f * random.nextFloat()) * haste;
        for (int y = 0; y <= h; y++) {
            marks[y] = (byte) Math.min(15, 2 + 11 * haste * Noise.smooth(seed, y * .3f, 1, 1) * 1.3f);
            for (int s = 0; s < n; s++) {
                double a = 2 * Math.PI * s / n, t = y / (double) h;
                double v = quarters[y] / 4. + lean * t * Math.cos(a - way * 6.28) + oval * (.3 + .7 * t) * Math.cos(2 * (a - across * 6.28)) + .5 * haste * (Noise.smooth(seed + 1, (float) Math.cos(a) * 1.3f, y * turns * 2, (float) Math.sin(a) * 1.3f) - .5);
                grid[y * n + s] = (byte) Math.max(Form.NARROWEST, Math.min(Form.WIDEST, Math.round(v * Form.UNIT)));
            }
        }
        for (int s = 0; s < n; s++) lift[s] = (byte) Math.round(up * Math.cos(2 * Math.PI * (s / (float) n - across)) + up * .6 * Math.cos(4 * Math.PI * (s / (float) n - way)));
        return new Form(grid, lift, marks, 7 + random.nextInt(4), 8, java.util.List.of());
    }

    private byte[] profile(Random random) {
        int h = low + random.nextInt(high - low + 1);
        float all = random.nextFloat();
        float[] r = new float[points.length];
        for (int i = 0; i < r.length; i++) r[i] = points[i][1] + (points[i][2] - points[i][1]) * (.7f * all + .3f * random.nextFloat());
        byte[] out = new byte[h + 1];
        for (int y = 0; y <= h; y++) {
            float t = y / (float) h;
            int i = 0;
            while (i < r.length - 2 && points[i + 1][0] < t) i++;
            float f = (t - points[i][0]) / (points[i + 1][0] - points[i][0]), e = f * f * (3 - 2 * f);
            out[y] = (byte) Math.max(5, Math.min(30, Math.round(4 * (r[i] + (r[i + 1] - r[i]) * (f * .45f + e * .55f)))));
        }
        return out;
    }
}
