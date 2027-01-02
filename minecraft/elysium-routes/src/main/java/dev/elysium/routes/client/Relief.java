package dev.elysium.routes.client;

import dev.elysium.map.SurfaceTiling;
import java.util.Arrays;

/** A square of land, measured roughly: heights at the corners of a few dozen cells, and the contours between them. Made once, off the game's thread, and never changed. */
final class Relief {
    /** Steps between contours, whichever gives at most {@link #LINES} of them. */
    private static final int[] STEPS = {5, 10, 20, 50, 100, 200, 500, 1000};
    private static final int LINES = 10;

    final double midX, midZ, span;
    final int cells;
    /** At the corners of the cells, row by row; not a number where nobody has looked. */
    final float[] land;
    final float low, high;
    final int step;
    /** Where the contours of each cell begin in {@link #lines}; one more entry than there are cells. */
    final int[] first;
    /** Five numbers a piece: from and to, in cells, and the height. */
    final float[] lines;

    private Relief(double midX, double midZ, double span, int cells, float[] land) {
        this.midX = midX;
        this.midZ = midZ;
        this.span = span;
        this.cells = cells;
        this.land = land;
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (float h : land) if (!Float.isNaN(h)) { lo = Math.min(lo, h); hi = Math.max(hi, h); }
        low = lo > hi ? Float.NaN : lo;
        high = lo > hi ? Float.NaN : hi;
        int k = 0;
        while (k < STEPS.length - 1 && (hi - lo) / STEPS[k] > LINES) k++;
        step = STEPS[k];
        first = new int[cells * cells + 1];
        float[] out = new float[1024];
        int n = 0;
        for (int j = 0; j < cells; j++) for (int i = 0; i < cells; i++) {
            first[j * cells + i] = n;
            float a = at(i, j), b = at(i + 1, j), c = at(i, j + 1), d = at(i + 1, j + 1);
            if (Float.isNaN(a + b + c + d)) continue;
            // Two triangles, so that no cell is ever in doubt.
            for (int half = 0; half < 2; half++) {
                float[][] t = half == 0 ? new float[][]{{i, j, a}, {i + 1, j, b}, {i, j + 1, c}} : new float[][]{{i + 1, j + 1, d}, {i + 1, j, b}, {i, j + 1, c}};
                float least = Math.min(t[0][2], Math.min(t[1][2], t[2][2])), most = Math.max(t[0][2], Math.max(t[1][2], t[2][2]));
                // Half a block off, or level ground at a round height would be all contour.
                for (int level = (int) Math.ceil((least - 0.5f) / step); level * step + 0.5f < most; level++) {
                    float h = level * step + 0.5f;
                    float[] on = new float[4];
                    int ends = 0;
                    for (int e = 0; e < 3 && ends < 4; e += 1) {
                        float[] p = t[e], q = t[(e + 1) % 3];
                        if (p[2] > h == q[2] > h) continue;
                        float u = (h - p[2]) / (q[2] - p[2]);
                        on[ends++] = p[0] + (q[0] - p[0]) * u;
                        on[ends++] = p[1] + (q[1] - p[1]) * u;
                    }
                    if (ends < 4) continue;
                    if (n + 5 > out.length) out = Arrays.copyOf(out, out.length * 2);
                    System.arraycopy(on, 0, out, n, 4);
                    out[n + 4] = h;
                    n += 5;
                }
            }
        }
        first[cells * cells] = n;
        lines = Arrays.copyOf(out, n);
    }

    static Relief of(SurfaceTiling land, double midX, double midZ, double span, int cells) {
        float[] out = new float[(cells + 1) * (cells + 1)];
        for (int j = 0; j <= cells; j++) for (int i = 0; i <= cells; i++) out[j * (cells + 1) + i] = land.heightAt((int) Math.floor(midX + (i / (double) cells - 0.5) * span), (int) Math.floor(midZ + (j / (double) cells - 0.5) * span));
        fill(out, cells + 1);
        return new Relief(midX, midZ, span, cells, out);
    }

    float at(int i, int j) { return land[j * (cells + 1) + i]; }
    double x(double i) { return midX + (i / cells - 0.5) * span; }
    double z(double j) { return midZ + (j / cells - 0.5) * span; }
    boolean bold(float h) { return Math.floorMod(Math.round((h - 0.5f) / step), 5) == 0; }

    /** The land at a place in the world, between the corners round it. Not a number outside, or where nobody has looked. */
    float height(double x, double z) {
        double u = ((x - midX) / span + 0.5) * cells, v = ((z - midZ) / span + 0.5) * cells;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        if (i < 0 || j < 0 || i >= cells || j >= cells) return Float.NaN;
        u -= i;
        v -= j;
        return (float) ((at(i, j) * (1 - u) + at(i + 1, j) * u) * (1 - v) + (at(i, j + 1) * (1 - u) + at(i + 1, j + 1) * u) * v);
    }

    /** Gaps a few cells wide, mostly water nobody has measured, lie as low as what is round them. */
    private static void fill(float[] land, int n) {
        for (int round = 0; round < 3; round++) {
            float[] was = land.clone();
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                if (!Float.isNaN(was[j * n + i])) continue;
                float low = Float.NaN;
                int known = 0;
                for (int dj = -1; dj <= 1; dj++) for (int di = -1; di <= 1; di++) {
                    if (i + di < 0 || j + dj < 0 || i + di >= n || j + dj >= n) continue;
                    float h = was[(j + dj) * n + i + di];
                    if (Float.isNaN(h)) continue;
                    known++;
                    if (!(low <= h)) low = h;
                }
                if (known > 1) land[j * n + i] = low;
            }
        }
    }
}
