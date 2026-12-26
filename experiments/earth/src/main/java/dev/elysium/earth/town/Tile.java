package dev.elysium.earth.town;

/** 512 x 512 columns of a town at one spacing, drawn from the outlines. Made once, then only read. */
final class Tile {
    static final int SIZE = 512;
    static final int NONE = 0, ROADWAY = 1, SIDEWALK = 2, RAIL = 3, PLAZA = 4;
    static final int BORE = 1, HALL = 2, DRAIN = 3, STAIRS = 4;

    final int level, x0, z0;
    /** Index into {@link #buildings} plus one, or 0. */
    char[] who;
    Building[] buildings;
    /** What wears down the streets and tunnels here. */
    Decay decay;
    Flora flora;
    /** What the street is, and how well its paving holds, 0..255. Null without streets. */
    byte[] way, paving;
    /** Metres to the nearest outer wall, in halves: positive inside a building, negative outside; -128 far away. Level 0 only. */
    byte[] edge;
    /** Outside, the nearest building. */
    char[] near;
    /** Towers that lean, hang or lie, and per column which of them reaches over it plus one, or 0. */
    Wreck[] wrecks;
    byte[] wreck;
    /** Tunnels: what, and the floor's height. */
    byte[] under;
    short[] floor;
    /** Bridges, highest first: a list per tile, and per column its deck's height and what part of the bridge it is. */
    short[] deck;
    int[] span;
    /** Highest block that blocks the sky, filled in as asked. */
    java.util.concurrent.atomic.AtomicIntegerArray sky;

    static final int UNKNOWN = Integer.MIN_VALUE + 1;
    static final Tile EMPTY = new Tile(-1, 0, 0);

    Tile(int level, int x0, int z0) {
        this.level = level; this.x0 = x0; this.z0 = z0;
    }

    /** Call when drawn: only what stands up can block the sky. */
    void ready() {
        if (level != 0 || who == null && deck == null && wreck == null) return;
        sky = new java.util.concurrent.atomic.AtomicIntegerArray(SIZE * SIZE);
        for (int i = 0; i < SIZE * SIZE; i++) sky.setPlain(i, UNKNOWN);
    }

    int at(int x, int z) { return ((z - z0) >> 2 * level) * SIZE + ((x - x0) >> 2 * level); }

    Wreck wreck(int i) { return wreck == null || wreck[i] == 0 ? null : wrecks[wreck[i] - 1]; }

    Building building(int i) { int n = who == null ? 0 : who[i]; return n == 0 ? null : buildings[n - 1]; }
}
