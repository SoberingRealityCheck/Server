package dev.elysium.pottery.clay;

import java.util.Arrays;
import java.util.List;

/**
 * The shape of a pot as the hands left it: its own radius at every corner of every level, so it can lean, swell, dip or have a
 * spout. Lengths are in eighths of a pixel.
 *
 * @param grid    radii from the foot up, {@link #SIDES} for each pixel of height and as many more for the rim
 * @param lift    how much higher or lower the rim is at each corner; the wall below follows
 * @param marks   how deep the fingers' spiral is at each level, 0 to 15
 * @param wall    how thick the wall is
 * @param floor   how high the inside starts; the full height or more is a solid lump
 */
public record Form(byte[] grid, byte[] lift, byte[] marks, int wall, int floor, List<Handle> handles) {
    public static final int SIDES = 12, TALLEST = 16, UNIT = 8, WIDEST = 60, NARROWEST = 7;

    public int height() { return grid.length / SIDES - 1; }
    public boolean solid() { return floor >= height() * UNIT - 4; }
    /** Deep enough to hold something. */
    public boolean hollow() { return floor <= height() * UNIT / 2; }

    public float radius(int y, int corner) { return grid[y * SIDES + Math.floorMod(corner, SIDES)] / (float) UNIT; }
    public float radius(float y, int corner) {
        int a = Math.max(0, Math.min(height() - 1, (int) y));
        float p = radius(a, corner);
        return p + (radius(a + 1, corner) - p) * (y - a);
    }
    /** At any place around, in turns. */
    public float radius(float y, float turn) {
        float at = (turn - (float) Math.floor(turn)) * SIDES;
        int s = (int) at;
        float p = radius(y, s);
        return p + (radius(y, s + 1) - p) * (at - s);
    }
    public float mean(int y) { int sum = 0; for (int s = 0; s < SIDES; s++) sum += grid[y * SIDES + s]; return sum / (float) (SIDES * UNIT); }
    public float widest() { int most = 0; for (byte r : grid) most = Math.max(most, r); return most / (float) UNIT; }
    public float thick() { return wall / (float) UNIT; }
    public float rise(float y, int corner) { return y + lift[Math.floorMod(corner, SIDES)] * y / height() / UNIT; }

    public Form with(List<Handle> handles) { return new Form(grid, lift, marks, wall, floor, List.copyOf(handles)); }

    /** An even one, from quarter pixels. */
    public static Form even(byte[] quarters) {
        byte[] g = new byte[quarters.length * SIDES];
        for (int i = 0; i < g.length; i++) g[i] = (byte) (quarters[i / SIDES] * 2);
        byte[] m = new byte[quarters.length];
        Arrays.fill(m, (byte) 3);
        return new Form(g, new byte[SIDES], m, 8, 8, List.of());
    }

    @Override public boolean equals(Object o) {
        return o == this || o instanceof Form f && f.wall == wall && f.floor == floor && Arrays.equals(f.grid, grid) && Arrays.equals(f.lift, lift) && Arrays.equals(f.marks, marks) && f.handles.equals(handles);
    }
    @Override public int hashCode() { return Arrays.hashCode(grid) * 31 + Arrays.hashCode(lift) * 17 + Arrays.hashCode(marks) * 7 + wall * 64 + floor + handles.hashCode(); }

    /**
     * A strap of clay on the wall. Each point has four bytes: out from the middle of the pot and up from its foot, then half its
     * width and half its thickness, all in sixteenths of a pixel.
     *
     * @param turn where around the pot, 0 to 255
     */
    public record Handle(int turn, byte[] points) {
        public static final int POINTS = 13;
        public float out(int i) { return (points[i * 4] & 255) / 16f; }
        public float up(int i) { return (points[i * 4 + 1] & 255) / 16f; }
        public float wide(int i) { return points[i * 4 + 2] / 16f; }
        public float deep(int i) { return points[i * 4 + 3] / 16f; }
        @Override public boolean equals(Object o) { return o instanceof Handle h && h.turn == turn && Arrays.equals(h.points, points); }
        @Override public int hashCode() { return turn * 31 + Arrays.hashCode(points); }
    }
}
