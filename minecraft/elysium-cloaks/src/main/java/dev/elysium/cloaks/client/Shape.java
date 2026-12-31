package dev.elysium.cloaks.client;

import dev.elysium.cloaks.Cut;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * How a piece is cut: a grid of points hanging from the shoulders, in the torso's frame (see Body), one cell about two
 * pixels across. Points in rows that are held never move against the body. Every piece gets its own uneven hem.
 */
final class Shape {
    final int rows, cols;
    final float[] x, y, z;
    /** The way out of the body for each point: cloth stays on that side of it. */
    final float[] outX, outZ;
    final boolean[] held;
    /** Pairs of points, how far apart they were cut, and how firmly they keep to it. */
    final int[] a, b;
    final float[] length, firm;

    /** How much air moves it, against gravity. */
    final float light;

    private Shape(int rows, int cols, float light) {
        this.rows = rows;
        this.cols = cols;
        this.light = light;
        int n = rows * cols;
        x = new float[n];
        y = new float[n];
        z = new float[n];
        outX = new float[n];
        outZ = new float[n];
        held = new boolean[n];
        a = null;
        b = null;
        length = firm = null;
    }

    private Shape(Shape s) {
        rows = s.rows;
        cols = s.cols;
        light = s.light;
        x = s.x;
        y = s.y;
        z = s.z;
        outX = s.outX;
        outZ = s.outZ;
        held = s.held;
        List<float[]> ties = new ArrayList<>();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                tie(ties, r, c, r, c + 1, 1);
                tie(ties, r, c, r + 1, c, 1);
                tie(ties, r, c, r + 1, c + 1, 0.35F);
                tie(ties, r + 1, c, r, c + 1, 0.35F);
                tie(ties, r, c, r, c + 2, 0.06F);
                tie(ties, r, c, r + 2, c, 0.12F);
            }
        }
        a = new int[ties.size()];
        b = new int[a.length];
        length = new float[a.length];
        firm = new float[a.length];
        for (int i = 0; i < a.length; i++) {
            float[] t = ties.get(i);
            a[i] = (int) t[0];
            b[i] = (int) t[1];
            length[i] = t[2];
            firm[i] = t[3];
        }
    }

    private void tie(List<float[]> ties, int r0, int c0, int r1, int c1, float firm) {
        if (r0 >= rows || r1 >= rows || c0 >= cols || c1 >= cols) return;
        int i = r0 * cols + c0, j = r1 * cols + c1;
        if (held[i] && held[j]) return;
        ties.add(new float[]{i, j, (float) Math.sqrt(sq(x[i] - x[j]) + sq(y[i] - y[j]) + sq(z[i] - z[j])), firm});
    }

    static float sq(float v) { return v * v; }

    private void put(int r, int c, float px, float py, float pz, float ox, float oz, boolean hold) {
        int i = r * cols + c;
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        float l = (float) Math.sqrt(ox * ox + oz * oz);
        outX[i] = ox / l;
        outZ[i] = oz / l;
        held[i] = hold;
    }

    /** Grow: pixels of armour to make room for. */
    static Shape of(Cut cut, int weave, float grow) {
        Random rng = new Random(weave * 7919L + cut.ordinal());
        return new Shape(switch (cut) {
            case CAPE -> cape(rng, grow);
            case CLOAK -> cloak(rng, grow);
            case SERAPE -> serape(rng, grow);
        });
    }

    /** An uneven hem: a slow wave along it plus a little of every thread's own. */
    private static float[] hem(Random rng, int cols, float depth) {
        float[] h = new float[cols];
        float beat = 0.5F + rng.nextFloat() * 0.8F, phase = rng.nextFloat() * 6.28F;
        for (int c = 0; c < cols; c++) h[c] = depth * (0.6F * (float) Math.sin(c * beat + phase) + 0.8F * (rng.nextFloat() - 0.5F));
        return h;
    }

    /** Light and short, cut into two tails that stream behind. */
    private static Shape cape(Random rng, float grow) {
        int cols = 9, rows = 9;
        Shape s = new Shape(rows, cols, 0.95F);
        float[] hem = hem(rng, cols, 1.2F);
        float long_ = 14.5F + rng.nextFloat() * 2, notch = 2.5F + rng.nextFloat() * 2.5F;
        for (int c = 0; c < cols; c++) {
            float u = c / (cols - 1F) * 2 - 1;
            float drop = long_ + hem[c] + notch * (Math.abs(u) < 0.5F ? -1 + 2 * Math.abs(u) : 0) - 1.5F * Math.max(0, Math.abs(u) - 0.75F) * 4;
            for (int r = 0; r < rows; r++) {
                float v = r / (rows - 1F);
                s.put(r, c, u * (5.2F + 2.6F * v), 0.5F + drop * v, 2.9F + grow + 1.5F * v, 0, 1, r == 0);
            }
        }
        return s;
    }

    /** Angle round the body at a column of the cloak: 0 at the spine, meeting almost at the throat. */
    static float around(int c, int cols) { return (float) Math.toRadians((c / (cols - 1F) * 2 - 1) * 156); }

    /** A ring round the shoulders, squarer than an ellipse because shoulders are. */
    static float ringX(float a, float rx) { return rx * Math.signum((float) Math.sin(a)) * (float) Math.pow(Math.abs(Math.sin(a)), 0.7); }

    static float ringZ(float a, float rz) { return rz * Math.signum((float) Math.cos(a)) * (float) Math.pow(Math.abs(Math.cos(a)), 0.7); }

    /** Long and heavy, all the way round. */
    private static Shape cloak(Random rng, float grow) {
        int cols = 21, rows = 11;
        Shape s = new Shape(rows, cols, 0.8F);
        float[] hem = hem(rng, cols, 1.4F);
        float long_ = 18.5F + rng.nextFloat() * 1.5F, flare = 1.2F + rng.nextFloat() * 0.12F;
        for (int c = 0; c < cols; c++) {
            float a = around(c, cols);
            for (int r = 0; r < rows; r++) {
                float v = r / (rows - 1F), wide = 1 + (flare - 1) * v;
                s.put(r, c, ringX(a, (9.3F + grow) * wide), 1.2F + (long_ + hem[c]) * v, ringZ(a, (3.6F + grow) * wide + 1.2F * v),
                        (float) Math.sin(a), (float) Math.cos(a), r == 0);
            }
        }
        return s;
    }

    /** A blanket over the shoulders, front and back, shorter at the arms so that the hands are free. */
    private static Shape serape(Random rng, float grow) {
        int cols = 11, side = 8, rows = side * 2 + 3;
        Shape s = new Shape(rows, cols, 0.5F);
        float[] front = hem(rng, cols, 0.6F), rear = hem(rng, cols, 0.6F);
        float long_ = 13.5F + rng.nextFloat() * 1.5F;
        for (int c = 0; c < cols; c++) {
            float u = c / (cols - 1F) * 2 - 1, px = u * (10 + grow), edge = Math.max(0, Math.abs(px) - 8);
            float lie = edge * 0.9F - grow * 0.7F;                                       // the outer edge falls over the shoulder
            for (int r = 0; r < rows; r++) {
                int down = r < side ? side - r : r - side - 2;              // rows below the shoulder, 0 for the three on it
                boolean ahead = r < side;
                if (down <= 0) {
                    s.put(r, c, px - Math.signum(px) * edge * 0.35F, -0.9F + lie + (r == side + 1 ? -0.3F : 0.3F), (r - side - 1) * (2.7F + grow), 0, r <= side ? -1 : 1, true);
                } else {
                    float drop = (long_ - 4.5F * u * u + (ahead ? front : rear)[c]) * down / side;
                    s.put(r, c, px, lie + drop, (ahead ? -1 : 1) * (3.1F + grow + 0.08F * drop), 0, ahead ? -1 : 1, false);
                }
            }
        }
        return s;
    }
}
