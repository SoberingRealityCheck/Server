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

    public byte[] throwOne(Random random) {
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
            out[y] = (byte) Math.max(Pot.NARROWEST, Math.min(Pot.WIDEST, Math.round(4 * (r[i] + (r[i + 1] - r[i]) * (f * .45f + e * .55f)))));
        }
        return out;
    }
}
