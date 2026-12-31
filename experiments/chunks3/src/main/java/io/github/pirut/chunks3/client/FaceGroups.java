package io.github.pirut.chunks3.client;

import org.joml.Matrix4f;

/**
 * A layer's quads sorted by the way they face, so a cube is drawn without the sides that face away. The GPU drops those
 * by itself, but only after its vertex shader has run for each corner: for the main view and again for the shadow map.
 *
 * <p>Quads that cast shadows come first, then the others, each in the order of {@link #ORDER}. Only quads lying flat on
 * an axis are sorted by side; all others are in the group {@link #ANY}, which is always drawn.
 */
final class FaceGroups {
    /** {@code false} draws every side, for comparing. */
    static final boolean ON = !"false".equals(System.getProperty("chunks3.cubes.faceGroups"));

    static final int WEST = 0, EAST = 1, DOWN = 2, UP = 3, NORTH = 4, SOUTH = 5, ANY = 6, GROUPS = 7;
    /** Chosen so that the sides seen at once are mostly next to each other, which makes one draw of them. */
    private static final int[] ORDER = {NORTH, EAST, ANY, UP, SOUTH, WEST, DOWN};
    private static final int[] PLACE = new int[GROUPS];
    static { for (int i = 0; i < GROUPS; i++) PLACE[ORDER[i]] = i; }

    /** Sides facing away are drawn all the same when no more quads than this lie between two groups that are seen. */
    private static final int BRIDGE = 32;
    /** Blocks: a shader may sway a block's corners, so a side counts as seen from a little behind it too. */
    private static final float SWAY = 0.5F;
    /** All sides, for a layer that isn't sorted. */
    static final int ALL = (1 << GROUPS) - 1;

    /** Quads of each group in drawing order: those casting shadows, then the rest. */
    private final int[] counts = new int[GROUPS * 2];
    /** The outermost quad of each side, in the cube: the furthest back along the way it faces, as that is seen first. */
    private final float[] edge = {Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
            Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY};

    /** Which side a quad is on, from its corners and normal. */
    static int side(float[] x, float[] y, float[] z, float nx, float ny, float nz) {
        if (x[0] == x[1] && x[0] == x[2] && x[0] == x[3] && Math.abs(nx) > 0.99F) return nx < 0 ? WEST : EAST;
        if (y[0] == y[1] && y[0] == y[2] && y[0] == y[3] && Math.abs(ny) > 0.99F) return ny < 0 ? DOWN : UP;
        if (z[0] == z[1] && z[0] == z[2] && z[0] == z[3] && Math.abs(nz) > 0.99F) return nz < 0 ? NORTH : SOUTH;
        return ANY;
    }

    /** Where a quad's group is among {@link #counts}. */
    static int section(int side, boolean casts) { return PLACE[side] + (casts ? 0 : GROUPS); }

    void add(int side, boolean casts, float at) {
        counts[section(side, casts)]++;
        if (side == ANY) return;
        edge[side] = (side & 1) == 0 ? Math.max(edge[side], at) : Math.min(edge[side], at);
    }

    /** The first quad of each section. */
    int[] starts() {
        int[] starts = new int[counts.length];
        for (int i = 1; i < starts.length; i++) starts[i] = starts[i - 1] + counts[i - 1];
        return starts;
    }

    /** The sides a camera there may see, its place given from the cube's corner. */
    int seenFrom(double x, double y, double z) {
        int seen = 1 << ANY;
        if (x < edge[WEST] + SWAY) seen |= 1 << WEST;
        if (x > edge[EAST] - SWAY) seen |= 1 << EAST;
        if (y < edge[DOWN] + SWAY) seen |= 1 << DOWN;
        if (y > edge[UP] - SWAY) seen |= 1 << UP;
        if (z < edge[NORTH] + SWAY) seen |= 1 << NORTH;
        if (z > edge[SOUTH] - SWAY) seen |= 1 << SOUTH;
        return seen;
    }

    /** The sides that face the light of a shadow map, which looks along its view's z. */
    static int lit(Matrix4f modelView) {
        float x = modelView.m02(), y = modelView.m12(), z = modelView.m22(), level = 0.02F;
        return 1 << ANY | (x < level ? 1 << WEST : 0) | (x > -level ? 1 << EAST : 0) | (y < level ? 1 << DOWN : 0)
                | (y > -level ? 1 << UP : 0) | (z < level ? 1 << NORTH : 0) | (z > -level ? 1 << SOUTH : 0);
    }

    interface Range { void draw(int firstQuad, int quads); }

    /** Runs of quads that hold every group in {@code seen}. */
    void ranges(int seen, boolean castingOnly, Range range) {
        int from = -1, end = 0, at = 0;
        for (int i = 0; i < (castingOnly ? GROUPS : counts.length); i++) {
            int count = counts[i];
            if (count > 0 && (seen >> ORDER[i % GROUPS] & 1) != 0) {
                if (from >= 0 && at - end > BRIDGE) { range.draw(from, end - from); from = -1; }
                if (from < 0) from = at;
                end = at + count;
            }
            at += count;
        }
        if (from >= 0) range.draw(from, end - from);
    }
}
