package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.far.Far;
import java.util.Arrays;

/**
 * Leaves out far columns that stand wholly behind nearer ground: the far side of a mountain costs
 * as many faces as the side in view, and the GPU works out every corner of them before it finds
 * them covered. For each direction around the camera this keeps the steepest line of sight that
 * nearer ground is known to block ({@link #slopes}), and a column whose whole box lies under it in
 * every direction it spans can not show.
 *
 * <p>All of it errs toward drawing. Ground counts only as high as the lowest of each quarter of a
 * column's side squared ({@link #blocks}), over the circle that fits in that square, and only where
 * it is solid from there down; a column counts as wide as the circle around it, as high as its highest
 * voxel, and as near as its nearest point. Trees, water, and columns fading between levels or cut away
 * under nearby blocks block nothing.
 *
 * <p>Ground only blocks what comes to it from above, through a surface that is drawn. While a
 * column swaps levels it is dithered, and a line of sight can pass through it into the hill behind,
 * whose ground has no face there. So a direction that crosses one, unless nearer ground hides it,
 * takes in no more ground beyond it until the swap is over ({@link #holes}).
 */
final class FarHorizon {
    static final boolean ON = !"false".equals(System.getProperty("chunks3.far.horizon"));
    /** Squares a side each column's ground is noted in, and voxels a side of each. */
    static final int SIDE = 4, CELLS = 16 / SIDE;
    /** Directions around the camera, evenly spaced along a square around it rather than a circle (see {@link #direction}). */
    private static final int BINS = 2048;
    /** How far under the line a column must stay: over a pixel, for faces grown to close pinholes, the TAA jitter and view bobbing. */
    private static final double MARGIN = 0.0015;

    /** Per direction, the steepest rise over run nearer ground blocks. */
    private final double[] slopes = new double[BINS];
    /** Per direction, the steepest rise over run to any column nearer than the ground taken in that is swapping levels. */
    private final double[] holes = new double[BINS];
    /** The columns swapping levels, by how near each comes; in that order in {@link #swapAt}. */
    private double[] swapFrom = new double[64];
    private int[] swapAt = new int[64];
    private double[] until = new double[4096];

    /** Where a view's columns come from: the i-th nearest by its middle. */
    interface Columns {
        /** The place of its box's six bounds in {@link #boxes}. */
        int box(int i);
        double[] boxes();
        /** The i-th column's middle's distance squared. */
        double distance(int i);
        /** The Y of its highest voxel's top, tighter than its box's. */
        double top(int i);
        /** The height of the ground that blocks sight in each square (see {@link #blocks}), or null for none. */
        float[] blocks(int i);
        /** Whether it is on its way from one level to another, and so see-through in places. */
        boolean swapping(int i);
    }

    /** Marks in {@code hidden} those of the {@code count} columns that can not show from the camera; returns how many. */
    int hide(Columns columns, int count, double cx, double cy, double cz, boolean[] hidden) {
        Arrays.fill(slopes, Double.NEGATIVE_INFINITY);
        if (until.length < count) until = new double[Math.max(count, until.length * 2)];
        double[] boxes = columns.boxes();
        // Ground is taken in only once every column still to look at lies wholly beyond it.
        double least = Double.MAX_VALUE;
        for (int i = count - 1; i >= 0; i--) {
            int at = columns.box(i);
            double width = Math.max(boxes[at + 3] - boxes[at], boxes[at + 5] - boxes[at + 2]);
            least = Math.min(least, Math.sqrt(columns.distance(i)) - 0.7072 * width);
            until[i] = least;
        }
        int swaps = swaps(columns, count), swapped = 0;
        Arrays.fill(holes, Double.NEGATIVE_INFINITY);
        int found = 0, taken = 0;
        for (int i = 0; i < count; i++) {
            for (; taken < i; taken++) {
                int at = columns.box(taken);
                double width = boxes[at + 3] - boxes[at];
                if (Math.sqrt(columns.distance(taken)) + 0.7072 * width > until[i]) break;
                if (hidden[taken]) continue;
                for (double reach = Math.sqrt(columns.distance(taken)) + 0.7072 * width; swapped < swaps && swapFrom[swapped] <= reach; swapped++) {
                    int swap = swapAt[swapped];
                    span(boxes, columns.box(swap), columns.top(swap), Math.sqrt(columns.distance(swap)), cx, cy, cz, true);
                }
                take(columns.blocks(taken), boxes[at], boxes[at + 2], width, cx, cy, cz);
            }
            hidden[i] = span(boxes, columns.box(i), columns.top(i), Math.sqrt(columns.distance(i)), cx, cy, cz, false);
            if (hidden[i]) found++;
        }
        return found;
    }

    /** Lists the columns swapping levels, nearest edge first; returns how many. */
    private int swaps(Columns columns, int count) {
        int swaps = 0;
        double[] boxes = columns.boxes();
        for (int i = 0; i < count; i++) {
            if (!columns.swapping(i)) continue;
            if (swaps == swapAt.length) {
                swapAt = Arrays.copyOf(swapAt, swaps * 2);
                swapFrom = Arrays.copyOf(swapFrom, swaps * 2);
            }
            int at = columns.box(i), k = swaps++;
            double from = Math.sqrt(columns.distance(i)) - 0.7072 * (boxes[at + 3] - boxes[at]);
            for (; k > 0 && swapFrom[k - 1] > from; k--) { swapFrom[k] = swapFrom[k - 1]; swapAt[k] = swapAt[k - 1]; }
            swapFrom[k] = from;
            swapAt[k] = i;
        }
        return swaps;
    }

    /**
     * Whether a column's whole box lies under the line nearer ground blocks; or with {@code hole},
     * notes it in {@link #holes} in every direction it spans.
     */
    private boolean span(double[] boxes, int at, double top, double distance, double cx, double cy, double cz, boolean hole) {
        double minX = boxes[at], minZ = boxes[at + 2], maxX = boxes[at + 3], maxZ = boxes[at + 5];
        double radius = 0.5 * Math.hypot(maxX - minX, maxZ - minZ);
        // Beside or under the camera, directions to it say little.
        if (distance < 3 * radius) {
            if (hole) Arrays.fill(holes, Double.POSITIVE_INFINITY);
            return false;
        }
        double rise = top - cy;
        double slope = rise / (rise > 0 ? distance - radius : distance + radius) + MARGIN;
        // Its circle's outermost lines of sight, where they pass abreast of its middle.
        double dx = 0.5 * (minX + maxX) - cx, dz = 0.5 * (minZ + maxZ) - cz, aside = radius / Math.sqrt(distance * distance - radius * radius);
        double from = direction(dx + dz * aside, dz - dx * aside), to = direction(dx - dz * aside, dz + dx * aside);
        if (to < from) to += BINS;
        for (int bin = (int) from, last = (int) to; bin <= last; bin++) {
            if (hole) holes[bin & BINS - 1] = Math.max(holes[bin & BINS - 1], slope);
            else if (slopes[bin & BINS - 1] <= slope) return false;
        }
        return true;
    }

    private void take(float[] blocks, double x0, double z0, double width, double cx, double cy, double cz) {
        if (blocks == null || blocks[SIDE * SIDE] == 0) return;
        double square = width / SIDE, radius = 0.5 * square;
        for (int z = 0; z < SIDE; z++) for (int x = 0; x < SIDE; x++) {
            float top = blocks[z * SIDE + x];
            if (top == Float.NEGATIVE_INFINITY) continue;
            double dx = x0 + (x + 0.5) * square - cx, dz = z0 + (z + 0.5) * square - cz;
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance < 2 * square) continue;
            double rise = top - cy;
            // Lines of sight cross the circle's width abreast of its middle, at the distance or a little farther at its ends.
            double aside = radius / distance, slope = rise / (rise > 0 ? distance * Math.sqrt(1 + aside * aside) : distance);
            double from = direction(dx + dz * aside, dz - dx * aside), to = direction(dx - dz * aside, dz + dx * aside);
            if (to < from) to += BINS;
            // Only directions that cross it over their whole bin.
            for (int bin = (int) Math.ceil(from), last = (int) to - 1; bin <= last; bin++) {
                int way = bin & BINS - 1;
                if (slopes[way] < slope && holes[way] <= slopes[way]) slopes[way] = slope;
            }
        }
    }

    /**
     * Whether a camera at these shares of a column's width stands lower than its ground: in a cave,
     * or inside a hill, where the ground around does not come between it and what is far off.
     */
    static boolean under(float[] blocks, double x, double z, double y) {
        return blocks[Math.clamp((int) (z * SIDE), 0, SIDE - 1) * SIDE + Math.clamp((int) (x * SIDE), 0, SIDE - 1)] > y;
    }

    /** Which way a point lies from the camera, from 0 up to {@link #BINS}, turning as its angle does but without its trigonometry. */
    private static double direction(double x, double z) {
        double along = x / (Math.abs(x) + Math.abs(z));
        return (z >= 0 ? 1 - along : 3 + along) * (BINS / 4);
    }

    /**
     * The block Y up to which each square of a column is solid ground in every voxel column, from
     * the lowest row stored up, as it is meshed; negative infinity where some of it is hollow or
     * holds no ground. One more number after them is 1 where the column can block sight, 0 where it
     * is partly left to nearby blocks (see {@link #under}).
     */
    static float[] blocks(FarColumnMesh mesh) {
        FarMesher.Job job = mesh.job;
        if (!ON) return null;
        float[] out = new float[SIDE * SIDE + 1];
        Arrays.fill(out, Float.POSITIVE_INFINITY);
        out[SIDE * SIDE] = job.drawn() == null || job.drawn().isEmpty() ? 1 : 0;
        for (int cell = 0; cell < 256; cell++) {
            int x = cell & 15, z = cell >> 4, square = z / CELLS * SIDE + x / CELLS, row = mesh.groundRows[cell];
            float top = Float.NEGATIVE_INFINITY;
            if (row >= 0 && out[square] != Float.NEGATIVE_INFINITY) {
                int below = row;
                while (below >= 0 && solid(FarMesher.at(job, x, below, z))) below--;
                if (below < 0) {
                    int filled = row * mesh.voxel + Math.round(mesh.voxel * Far.fill(FarMesher.at(job, x, row, z)));
                    top = job.bottom() * 16.0F * mesh.v + (filled - job.drops()[cell]) / (float) FarMesher.UNIT;
                }
            }
            out[square] = Math.min(out[square], top);
        }
        return out;
    }

    private static boolean solid(net.minecraft.world.level.block.state.BlockState state) {
        return !state.isAir() && !FarMesher.seeThrough(state) && !FarMesher.foliage(state);
    }
}
