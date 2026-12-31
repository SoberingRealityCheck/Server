package dev.elysium.atlas.nether;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;

/**
 * Which of our biomes a part of the Nether belongs to. Each takes the shape of what lies above it: great roots under
 * forest, folded ground under grassland, soul sand under desert, slag about cities, star caverns and spore fields under
 * the sea. The map is baked in cells of 16 blocks (experiments/earth/bake/bake_nether_land.py); here its borders are bent
 * by noise, so they wander and interlock and never show a cell. Pure functions of position.
 */
public final class NetherLand {
    public enum Kind { PLAIN, STAR, SPORE, ROOTS, FOLD, SLAG, SAND }

    private static final Kind[] KINDS = Kind.values();
    private static final int CELL = 16;

    private static volatile NetherLand instance;

    private final int x0, z0, across, down;
    /** Low 3 bits the kind, high 5 the cells to another kind; null in a world without this map. */
    private final byte[] cells;

    private NetherLand() {
        NetherMap.Overworld world = NetherMap.overworld();
        try (InputStream raw = world == null ? null : world.land()) {
            if (raw == null) { x0 = z0 = across = down = 0; cells = null; return; }
            DataInputStream in = new DataInputStream(new GZIPInputStream(raw, 1 << 16));
            if (in.readInt() != 0x454E4C44) throw new IOException("bad nether land");
            x0 = Integer.reverseBytes(in.readInt()); z0 = Integer.reverseBytes(in.readInt());
            across = Integer.reverseBytes(in.readInt()); down = Integer.reverseBytes(in.readInt());
            cells = new byte[across * down];
            in.readFully(cells);
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    static void clear() { instance = null; }

    public static NetherLand get() {
        NetherLand l = instance;
        if (l == null) synchronized (NetherLand.class) {
            l = instance;
            if (l == null) instance = l = new NetherLand();
        }
        return l;
    }

    private int cell(int i, int j) {
        return i < 0 || j < 0 || i >= across || j >= down ? 0 : cells[j * across + i] & 255;
    }

    private static double bentX(int x, int z) { return x + 26 * (noise(x / 41.0, z / 41.0, 1) - 0.5) + 9 * (noise(x / 11.0, z / 11.0, 2) - 0.5); }
    private static double bentZ(int x, int z) { return z + 26 * (noise(x / 41.0, z / 41.0, 3) - 0.5) + 9 * (noise(x / 11.0, z / 11.0, 4) - 0.5); }

    public Kind at(int x, int z) {
        if (cells == null) return fallback(x, z);
        return KINDS[most(bentX(x, z), bentZ(x, z))];
    }

    /** The kind that weighs most of the four cells about a point: borders run smoothly between cells, not along them. */
    private int most(double x, double z) {
        double u = x / CELL - 0.5 - x0, v = z / CELL - 0.5 - z0;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fx = u - i, fz = v - j;
        int a = cell(i, j) & 7, b = cell(i + 1, j) & 7, c = cell(i, j + 1) & 7, d = cell(i + 1, j + 1) & 7;
        if (a == b && a == c && a == d) return a;
        double wa = (1 - fx) * (1 - fz), wb = fx * (1 - fz), wc = (1 - fx) * fz, wd = fx * fz;
        double sa = wa + (b == a ? wb : 0) + (c == a ? wc : 0) + (d == a ? wd : 0);
        double sb = wb + (a == b ? wa : 0) + (c == b ? wc : 0) + (d == b ? wd : 0);
        double sc = wc + (a == c ? wa : 0) + (b == c ? wb : 0) + (d == c ? wd : 0);
        double sd = wd + (a == d ? wa : 0) + (b == d ? wb : 0) + (c == d ? wc : 0);
        return sa >= sb && sa >= sc && sa >= sd ? a : sb >= sc && sb >= sd ? b : sc >= sd ? c : d;
    }

    /** Blocks from here to the edge of this kind of land, about; 0 where the land is another kind. Reads up to some 480. */
    public double inside(Kind kind, int x, int z) {
        if (cells == null) return fallback(x, z) == kind ? 100 : 0;
        double bx = bentX(x, z), bz = bentZ(x, z);
        if (most(bx, bz) != kind.ordinal()) return 0;
        double u = bx / CELL - 0.5 - x0, v = bz / CELL - 0.5 - z0;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fx = u - i, fz = v - j;
        double d = (deep(i, j, kind) * (1 - fx) + deep(i + 1, j, kind) * fx) * (1 - fz) + (deep(i, j + 1, kind) * (1 - fx) + deep(i + 1, j + 1, kind) * fx) * fz;
        return Math.max(0.5, d * CELL);
    }

    private double deep(int i, int j, Kind kind) {
        int c = cell(i, j);
        return (c & 7) == kind.ordinal() ? (c >> 3) - 0.5 : -0.5;
    }

    /** 0 at the edge of the land, 1 from {@code wide} blocks inside it, easing at both ends. */
    public double fade(Kind kind, int x, int z, double wide) {
        double t = Math.min(1, inside(kind, x, z) / wide);
        return t * t * (3 - 2 * t);
    }

    /** Without the baked map, only noise decides, far from any lava. */
    private static Kind fallback(int x, int z) {
        if (NetherMap.get().ground(x, z) < 0.99) return Kind.PLAIN;
        double n = noise(x / 420.0, z / 420.0, 5);
        return n > 0.62 ? Kind.STAR : n < 0.3 ? Kind.SPORE : Kind.PLAIN;
    }

    // ------------------------------------------------------------------ shared by the biomes' features

    /** Simplex noise in 0..1, about 0.5 with a spread of 0.21. Shows no grid, which plain value noise does over large areas. */
    static double noise(double x, double z, int salt) {
        // each use has its own offset, so that several added together don't share their corners
        x = x * 0.8 + salt * 7.313; z = z * 0.8 - salt * 3.719;
        double skew = (x + z) * 0.3660254037844386;
        int i = (int) Math.floor(x + skew), j = (int) Math.floor(z + skew);
        double back = (i + j) * 0.21132486540518713, ax = x - i + back, az = z - j + back;
        int right = ax > az ? 1 : 0;
        double sum = corner(i, j, salt, ax, az)
                + corner(i + right, j + 1 - right, salt, ax - right + 0.21132486540518713, az - 1 + right + 0.21132486540518713)
                + corner(i + 1, j + 1, salt, ax - 1 + 0.42264973081037427, az - 1 + 0.42264973081037427);
        return Math.clamp(0.5 + SPREAD * sum, 0, 1);
    }

    /** Blotches of ground cover: about 0 with a spread of 1, large ones broken up by small. */
    static double patch(double x, double z, double size, int salt) {
        return 6 * (0.75 * noise(x / size, z / size, salt) + 0.25 * noise(x * 3.7 / size, z * 3.7 / size, salt + 1000) - 0.5);
    }

    private static final double SPREAD = 38.6;

    private static double corner(int i, int j, int salt, double x, double z) {
        double t = 0.5 - x * x - z * z;
        if (t <= 0) return 0;
        int turn = (int) (hash(i, j, salt) * 32);
        return t * t * t * t * (COS[turn] * x + COS[turn + 8 & 31] * z);
    }

    private static final double[] COS = new double[32];
    static { for (int i = 0; i < 32; i++) COS[i] = Math.cos(Math.PI * i / 16); }

    static double hash(int x, int z, int salt) {
        return (StarCaverns.mix(x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L) >>> 11) * 0x1.0p-53;
    }
}
