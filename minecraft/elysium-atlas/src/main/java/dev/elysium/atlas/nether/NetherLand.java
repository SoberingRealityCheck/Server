package dev.elysium.atlas.nether;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;

/**
 * Which biome a part of the Nether is. The biomes are a tangle: each has a noise field of its own, read through a coordinate
 * space that is itself bent and swirled, and wherever its field is the strongest it wins, so they run between and through
 * each other in patches and tendrils of some six hundred to a thousand blocks. What lies in the overworld above only leans on
 * them: roots do better under forest, folded ground under grassland, soul sand under desert, slag about cities, star caverns
 * under the deep sea and spore fields near its coast. Those two have floors of their own and stay on the sea's ground, so
 * land above is always lava below. The leanings are baked by experiments/earth/bake/bake_nether_land.py. Pure functions of
 * position.
 */
public final class NetherLand {
    /** Saved by its place here ({@link #noted}): add new ones at the end. */
    public enum Kind { PLAIN, STAR, SPORE, ROOTS, FOLD, SLAG, SAND }

    private static final Kind[] KINDS = Kind.values();
    private static final int CELL = 16;

    private static volatile NetherLand instance;

    private final int x0, z0, across, down;
    /** Low 3 bits the kind favoured, high 5 the cells from here to the nearest lava; null in a world without this map. */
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

    /** Size of the tangle: about how far it is from the middle of one patch to the next of the same field. */
    private static final double SIZE = 1020;
    /** How much what lies above helps its own; a field's spread is 0.21. */
    private static final double LEAN = 0.17;
    /** Each kind's handicap. Plain is where the other mods' and vanilla's biomes go. */
    private static final double[] RATE = {0.12, 0, 0, -0.08, -0.09, -0.13, -0.09};
    /** Blocks a lead is worth, set so that {@link #inside} is about 540 in the middle of a patch. */
    private static final double WORTH = 2310;

    /** What the fields come to at one column: the winner and its lead over the next. */
    private record Won(int x, int z, Kind kind, double lead) {}
    private final ThreadLocal<Won[]> recent = ThreadLocal.withInitial(() -> new Won[256]);

    private Won won(int x, int z) {
        Won[] known = recent.get();
        int slot = (z & 15) << 4 | x & 15;
        Won w = known[slot];
        return w != null && w.x == x && w.z == z ? w : (known[slot] = settle(x, z));
    }

    /**
     * Land that an earlier version made stays of its kind. Beside it, where that would be of another kind now, only what was there
     * goes on, or a new patch would be cut straight.
     */
    private Won settle(int x, int z) {
        NetherMap.Overworld world = NetherMap.overworld();
        int old = world == null ? -1 : world.oldLand(x, z);
        if (old >= 0) {
            Won now = weigh(x, z, 0, NONE, NONE);
            return note(now) == old ? now : new Won(x, z, KINDS[Math.min(old >> 10, KINDS.length - 1)], (old & 1023) / WORTH);
        }
        double[] share = new double[KINDS.length], deep = new double[KINDS.length];
        double near = world == null ? 0 : world.nearOld(x, z, JOIN, share, deep);
        return near > 0 ? weigh(x, z, near, share, deep) : weigh(x, z, 0, NONE, NONE);
    }
    private static final double[] NONE = new double[KINDS.length];

    private Won weigh(int x, int z, double near, double[] share, double[] deep) {
        // a slow swirl, two lesser ones and a ragged edge
        double wx = x + 645 * (noise(x / 915.0, z / 915.0, 1) - 0.5) + 240 * (noise(x / 240.0, z / 240.0, 2) - 0.5) + 50 * (noise(x / 62.0, z / 62.0, 7) - 0.5) + 13 * (noise(x / 13.0, z / 13.0, 3) - 0.5);
        double wz = z + 645 * (noise(x / 915.0, z / 915.0, 4) - 0.5) + 240 * (noise(x / 240.0, z / 240.0, 5) - 0.5) + 50 * (noise(x / 62.0, z / 62.0, 8) - 0.5) + 13 * (noise(x / 13.0, z / 13.0, 6) - 0.5);
        double sea = sea(x, z);
        int best = 0;
        double first = -9, second = -9;
        for (int k = 0; k < KINDS.length; k++) {
            boolean wet = k == Kind.STAR.ordinal() || k == Kind.SPORE.ordinal();
            double stays = near * share[k];
            if (wet && sea <= 8 && stays < 0.3) continue;
            double s = noise(wx / SIZE, wz / SIZE, 10 + k) + 0.35 * (noise(wx / 330.0, wz / 330.0, 20 + k) - 0.5) + RATE[k] + LEAN * favour(wx, wz, k);
            if (wet) s -= 0.5 * Math.max(0, 1 - sea / 64) * (1 - stays);
            s += near * (share[k] - 0.5);
            if (s > first) { second = first; first = s; best = k; }
            else if (s > second) second = s;
        }
        double lead = first - second;
        if (near > 0 && share[best] > 0) {
            double stays = near * Math.min(1, 2 * share[best]);
            lead = Math.min(lead, 0.25) * (1 - stays) + deep[best] / WORTH * stays;
        } else if (best == Kind.STAR.ordinal() || best == Kind.SPORE.ordinal()) lead = Math.min(lead, (sea - 8) / WORTH * 1.8);
        return new Won(x, z, KINDS[best], lead);
    }

    /** Share of the four cells about a point that favour a kind. */
    private double favour(double x, double z, int kind) {
        if (cells == null) return 0;
        double u = x / CELL - 0.5 - x0, v = z / CELL - 0.5 - z0;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fx = u - i, fz = v - j;
        return ((cell(i, j) & 7) == kind ? (1 - fx) * (1 - fz) : 0) + ((cell(i + 1, j) & 7) == kind ? fx * (1 - fz) : 0)
                + ((cell(i, j + 1) & 7) == kind ? (1 - fx) * fz : 0) + ((cell(i + 1, j + 1) & 7) == kind ? fx * fz : 0);
    }

    /** Blocks of sea bed from here to the nearest lava, about; 0 where there is lava. */
    private double sea(int x, int z) {
        if (NetherMap.get().ground(x, z) < 0.99) return 0;
        if (cells == null) return 100;
        double u = (double) x / CELL - 0.5 - x0, v = (double) z / CELL - 0.5 - z0;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fx = u - i, fz = v - j;
        return CELL * (((cell(i, j) >> 3) * (1 - fx) + (cell(i + 1, j) >> 3) * fx) * (1 - fz) + ((cell(i, j + 1) >> 3) * (1 - fx) + (cell(i + 1, j + 1) >> 3) * fx) * fz);
    }

    /** Blocks beside old land within which its kinds have the better of new ones. */
    private static final int JOIN = 128;

    /** What is noted of a column: its kind, and how far inside its patch it is, in the low ten bits. */
    public int noted(int x, int z) {
        return note(won(x, z));
    }

    /** {@link #noted} as it would be had nobody been anywhere yet. */
    public int made(int x, int z) { return note(weigh(x, z, 0, NONE, NONE)); }

    private static int note(Won w) { return w.kind.ordinal() << 10 | (int) Math.clamp(Math.round(w.lead * WORTH), 0, 1023); }

    public Kind at(int x, int z) { return won(x, z).kind; }

    /** How far inside its patch a column is, 0 where the land is another kind: near the edge about blocks, some 540 in the middle. */
    public double inside(Kind kind, int x, int z) {
        Won w = won(x, z);
        return w.kind == kind ? Math.max(0.5, w.lead * WORTH) : 0;
    }

    /** 0 at the edge of the land, 1 from {@code wide} blocks inside it, easing at both ends. */
    public double fade(Kind kind, int x, int z, double wide) {
        double t = Math.min(1, inside(kind, x, z) / wide);
        return t * t * (3 - 2 * t);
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
