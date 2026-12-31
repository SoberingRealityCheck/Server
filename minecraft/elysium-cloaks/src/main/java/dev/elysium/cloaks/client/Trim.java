package dev.elysium.cloaks.client;

import dev.elysium.cloaks.Cut;

/** A part that keeps its shape: a cowl, a mantle over the shoulders. A grid of points in the torso's frame, like Shape. */
final class Trim {
    /** Room left for armour, in pixels: ours is made to stay within it, so none of it has to hide. */
    static final float ARMOR = 1.2F;

    final int rows, cols;
    final float[] x, y, z;
    /** Whether its lower edge is torn. */
    final boolean ragged;

    /** Rings are half width, half depth and height; back is how much further each reaches behind, and sag how much lower. */
    private Trim(float[][] rings, int cols, float turn, float grow, float back, float sag, boolean ragged) {
        this.cols = cols;
        this.ragged = ragged;
        onHead = false;
        rows = rings.length;
        x = new float[rows * cols];
        y = new float[x.length];
        z = new float[x.length];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                float a = (float) Math.toRadians((c / (cols - 1F) * 2 - 1) * turn), behind = Math.max(0, (float) Math.cos(a));
                int i = r * cols + c;
                x[i] = Shape.ringX(a, rings[r][0] + grow);
                z[i] = Shape.ringZ(a, rings[r][1] + grow) + back * behind * behind * r / (rows - 1F);
                y[i] = rings[r][2] - grow * 0.7F + sag * behind * behind * r / (rows - 1F);
            }
        }
    }

    /** Goes with the head, not the torso. */
    final boolean onHead;

    /** Half of the hood's outline seen from the front, jaw to crown: loose, with room for a helmet and a modest crest or ears. */
    private static final float[][] ARCH = {{6.4F, 2}, {7.1F, -2}, {7.3F, -6}, {6.7F, -10}, {4.5F, -12.7F}, {0, -14}};
    /** From the brow to the back of the head: where, and how much of the outline is left. */
    private static final float[][] ALONG = {{-6.6F, 1}, {-3, 1.02F}, {2, 1}, {6.4F, 0.96F}, {8.8F, 0.76F}, {10.2F, 0.42F}, {10.8F, 0}};

    /** The raised hood, in the head's own frame. */
    private Trim() {
        onHead = true;
        ragged = false;
        // twice as fine as the outlines above, for dots the size of the rest
        rows = ALONG.length * 2 - 1;
        cols = ARCH.length * 4 - 3;
        x = new float[rows * cols];
        y = new float[x.length];
        z = new float[x.length];
        int top = cols / 2;
        for (int r = 0; r < rows; r++) {
            float at = half(ALONG, r, 0), left = half(ALONG, r, 1);
            for (int c = 0; c < cols; c++) {
                int k = top - Math.abs(c - top), i = r * cols + c;
                float low = half(ARCH, k, 1);
                x[i] = Math.signum(c - top) * half(ARCH, k, 0) * left;
                y[i] = -5 + (low + 5) * (low > -5 ? Math.max(left, 0.8F) : left);
                // the brow hangs a little forward and the jaw is cut back, so the face shows from the side
                z[i] = at + (r == 0 ? k < 4 ? 2 - 0.5F * k : k > 6 ? -0.5F : 0 : 0);
            }
        }
    }

    private static float half(float[][] points, int i, int axis) { return (points[i / 2][axis] + points[(i + 1) / 2][axis]) / 2; }

    static Trim[] of(Cut cut, float grow, boolean hoodUp) {
        return switch (cut) {
            case CAPE -> new Trim[]{
                    new Trim(new float[][]{{4.5F, 4.3F, -1.5F}, {5.7F, 5.3F, -1.1F}, {5.9F, 5.3F, 0.3F}, {4.9F, 3.6F, 1.3F}}, 15, 180, grow, 0.3F, 0.4F, false),
                    new Trim(new float[][]{{4.6F, 3.4F, -0.8F}, {8, 3.6F, -0.6F}, {9, 4.2F, 1.1F}, {9.3F, 4.7F, 3.4F}}, 17, 140, grow * 1.4F, 0, 0.6F, true)};
            case CLOAK -> hoodUp ? new Trim[]{
                    new Trim(new float[][]{{5.4F, 5, -1.7F}, {7, 6.7F, -1.4F}, {7.6F, 7, 0}, {6, 4.8F, 1.3F}}, 15, 180, grow * 0.5F, 1.4F, 0.6F, false),
                    mantle(grow), new Trim()} : new Trim[]{
                    new Trim(new float[][]{{4.6F, 4.4F, -1.8F}, {5.9F, 5.5F, -1.5F}, {6.6F, 5.9F, -0.2F}, {5.6F, 4.6F, 1}}, 15, 180, grow, 2.2F, 2.6F, false),
                    mantle(grow)};
            case SERAPE -> new Trim[0];
        };
    }

    private static Trim mantle(float grow) {
        return new Trim(new float[][]{{4.6F, 3.4F, -0.9F}, {8.2F, 4, -0.6F}, {9.9F, 4.8F, 1.4F}, {10.4F, 5.6F, 4}, {10.8F, 6.1F, 6.4F}}, 21, 150, grow * 1.2F, 0.3F, 1.2F, true);
    }
}
