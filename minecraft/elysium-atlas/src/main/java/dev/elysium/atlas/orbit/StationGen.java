package dev.elysium.atlas.orbit;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * The station that hangs under the orbital ring in the End: an inverted cathedral, built from the world seed.
 *
 * Pure: no game classes, so it can be drawn and walk-checked without a server (see tools/orbit). The grid is
 * [x][y][z], y up, the spire on the middle column and the ring along x. Players arrive by the warp beam at the
 * gallery under the tip, climb through the halls and come out on the ring deck, where the dragon is.
 *
 * Outside, the structure is four-fold symmetric and the seed picks its proportions. Inside, halls are stacked
 * between the gallery and the deck, each reached by a stair turret that stands somewhere else than the last.
 * Turrets are 5x5 inside and rise a block a step, so a floor height that is a multiple of 4 ends beside a door.
 */
public final class StationGen {
    public static final byte AIR = 0, TILE = 1, TRIM = 2, BRICK = 3, RECESS = 4, HULL = 5, COLD = 6, WARM = 7,
            CHAIN = 8, BEAM = 9, STAIR_E = 10, STAIR_S = 11, STAIR_W = 12, STAIR_N = 13, RUNNER = 14, WOOD = 15,
            BARREL = 16, BARS = 17, SHELF = 18, POT = 19, RUBBLE = 20,
            UNDER_E = 21, UNDER_S = 22, UNDER_W = 23, UNDER_N = 24,   // stairs upside down
            SLAB_LOW = 25, SLAB_HIGH = 26, WALL = 27, ROD = 28,
            LAMP = 29,                                                 // unseen light
            LANTERN = 30, CHAIN_X = 31, CHAIN_Z = 32, LANTERN_UP = 33,
            // Create's parts where the mod is present (see Station), plain stone where it is not
            COG = 34, TANK = 35, GIRDER = 36,                    // chains lying on a floor
            MURAL = 40, MURAL_GOLD = 83;                               // 40..82 are the carvings' stone shapes
    public static final byte VENT = 84;                                        // a lift, see lifts

    public static final int W = 441, H = 496, C = W / 2;
    /** Top surface of the ring deck. */
    public static final int DECK = H - 46;
    private static final int TIP = 62;
    /** Floor of the arrival gallery. */
    public static final int GALLERY = TIP - 16;
    private static final int ARM = 128;
    private static final int[][] RING = {{2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {-1, 2}, {-2, 2}, {-2, 1},
            {-2, 0}, {-2, -1}, {-2, -2}, {-1, -2}, {0, -2}, {1, -2}, {2, -2}, {2, -1}};
    private static final int[][] SIDES = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    public final byte[] grid = new byte[W * H * W];
    /** Where the end crystals stand, on the deck pinnacles: {x, y, z}, x and z from the spire's axis. */
    public final List<int[]> crystals = new ArrayList<>();
    public final List<Hall> halls = new ArrayList<>();
    /** Where a player lands on the gallery, x and z from the axis; they face the door (towards -x). */
    public int[] arrival;

    public record Hall(int y, int height, String kind) {}
    /** A vent at {x, y, z} throwing a player {@code rise} blocks; a sealed one waits for its floor to be fought. */
    public record Lift(int x, int y, int z, int rise, boolean sealed) {}
    public final List<Lift> lifts = new ArrayList<>();

    private final SplittableRandom rng;

    private StationGen(long seed) { rng = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + 7919); }

    public static StationGen build(long seed) {
        // about one layout in fifty walls its own climb off: throw that one away and deal again
        for (long roll = 0; ; roll++) {
            StationGen s = new StationGen(seed + roll * 0x5851F42D4C957F2DL);
            s.run();
            if (roll == 5 || s.walkable()) return s;
        }
    }

    public byte get(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= W || y >= H || z >= W) return AIR;
        return grid[(x * H + y) * W + z];
    }

    // ---- primitives, x and z relative to the spire's axis ----------------------------------------------------

    private void blk(int x, int y, int z, int m) {
        x += C;
        z += C;
        if (x >= 0 && y >= 0 && z >= 0 && x < W && y < H && z < W) grid[(x * H + y) * W + z] = (byte) m;
    }

    private byte at(int x, int y, int z) { return get(x + C, y, z + C); }

    private void put(int x0, int x1, int y0, int y1, int z0, int z1, int m) {
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) blk(x, y, z, m);
    }

    /** The same box on all four arms (or only the two along the ring): u runs outward, v across. */
    private void arms(int sides, int u0, int u1, int y0, int y1, int v0, int v1, int m) {
        put(u0, u1, y0, y1, v0, v1, m);
        put(-u1, -u0, y0, y1, -v1, -v0, m);
        if (sides == 4) {
            put(-v1, -v0, y0, y1, u0, u1, m);
            put(v0, v1, y0, y1, -u1, -u0, m);
        }
    }

    private void four(int u0, int u1, int y0, int y1, int v0, int v1, int m) { arms(4, u0, u1, y0, y1, v0, v1, m); }

    private void mirrored(int u0, int u1, int y0, int y1, int v, int m) {
        four(u0, u1, y0, y1, v, v, m);
        four(u0, u1, y0, y1, -v, -v, m);
    }

    /** A round slab. */
    private void disc(int y, int r, int m) {
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++)
                if (x * x + z * z <= r * r + r) blk(x, y, z, m);
    }

    private int pick(int a, int b) { return a + rng.nextInt(b - a + 1); }

    private double span(double a, double b) { return a + rng.nextDouble() * (b - a); }

    // ---- the outside -----------------------------------------------------------------------------------------

    private void run() {
        shape();
        ring();
        body();
        int pendR = pick(10, 13), pendLen = pick(180, 240);
        double transept = span(0.22, 0.3);
        int broken = rng.nextDouble() < 0.75 ? rng.nextInt(4) : -1;
        for (int side = 0; side < 4; side++)
            if (side != 2)           // nothing hangs in front of the great window
            turretPendant(side, pendR, DECK - 8, side < 2 ? pendLen : (int) (pendLen * transept), side == broken);
        int flyers = pick(2, 3);
        for (int i = 0; i < flyers; i++) {
            int y = DECK - 42 - i * pick(40, 48);
            flyer((int) radius(y) - 1, ARM - pendR + 2, y, y - pick(4, 14), 4 - i, 2);
            arms(2, ARM - pendR + 1, ARM, y - 1, y, -1, 1, TRIM);     // the collar it lands on
        }
        receiver();
        interior();
        restraints();
        sweep();
    }

    /**
     * One run of the ring, shaped in bays: waisted and deep at each node, wide and shallow between, so its
     * underside is a row of pointed arches and from above it is a chain of pointed lenses, open in the middle
     * beyond the arena. A tall pointed rib arches over each node. u runs along the run, v across it.
     */
    private void keel(boolean alongX, int length, int half, int depth, int rib, int bay, int over) {
        final int clear = 120;
        for (int u = -length; u <= length; u++) {
            int k = Math.floorMod(u, rib), mid = Math.abs(k - (rib + 1) / 2);
            boolean bone = k < 2;
            double phase = Math.floorMod(Math.abs(u) - ARM, bay) / (double) bay, swell = Math.sin(Math.PI * phase);
            double taper = 1 - 0.45 * Math.max(0, Math.abs(u) - 120) / (double) Math.max(1, C - 120);
            int wide = (int) Math.round(half * (0.46 + 0.54 * Math.pow(swell, 0.7)) * taper);
            int deep = Math.max(8, (int) Math.round(depth * (0.45 + 0.8 * Math.pow(Math.abs(Math.cos(Math.PI * phase)), 3)) * taper));
            int hole = Math.abs(u) < clear ? 0 : (int) Math.round((wide - 7) * Math.pow(swell, 1.6));
            if (hole < 2 || bone) hole = 0;
            for (int y = DECK - 3; y <= DECK; y++) across(alongX, u, y, hole, wide, HULL);
            if (hole > 0) {
                across(alongX, u, DECK, hole, hole, TRIM);
                across(alongX, u, DECK + 1, hole, hole, WALL);
            }
            int last = wide;
            for (int d = 4; d <= deep; d++) {
                int w = (int) Math.round(wide * (1 - Math.pow((d - 3.0) / (deep - 2.0), 1.7)));
                int out = bone ? w + 2 : w, y = DECK - d;
                int from = bone ? 0 : Math.min(hole, Math.max(0, w - 2));
                across(alongX, u, y, from, bone ? out : Math.max(0, w - 2), bone ? TRIM : RECESS);
                // the skin stands proud of the recess, open in a pointed light between each pair of ribs
                boolean light = !bone && d >= 7 + mid && d <= deep - 6 && mid < rib / 2 - 1;
                if (!bone && !light) across(alongX, u, y, Math.max(0, w - 1), w + 1, Math.floorMod(d, 5) == 0 ? SLAB_HIGH : TILE);
                for (int s = -1; s <= 1; s += 2) {
                    if (last > w) place(alongX, u, y, s * (w + (bone ? 3 : 2)), UNDER_E + (alongX ? (s > 0 ? 3 : 1) : (s > 0 ? 2 : 0)));
                    if (light && mid == 0) place(alongX, u, y, s * w, WALL);
                }
                last = w;
            }
            if (bone) {
                int spine = 6 + rng.nextInt(9);
                for (int d = 1; d <= spine; d++) place(alongX, u, DECK - deep - d, 0, d < spine / 3 ? TRIM : d < spine ? WALL : ROD);
            }
            // the parapet: a finial on every rib, a low pointed arcade between
            for (int s = -1; s <= 1; s += 2) {
                int v = s * (wide + 1), rise = Math.max(1, 4 - mid);
                place(alongX, u, DECK, v, TRIM);
                if (bone) {
                    for (int dy = 1; dy <= 5; dy++) place(alongX, u, DECK + dy, v, dy < 4 ? TRIM : WALL);
                    place(alongX, u, DECK + 6, v, ROD);
                } else {
                    if (mid % 2 == 0) for (int dy = 1; dy < rise; dy++) place(alongX, u, DECK + dy, v, WALL);
                    place(alongX, u, DECK + rise, v, SLAB_LOW);
                }
            }
        }
        for (int node = ARM - bay * (ARM / bay); node <= length - 20; node += bay)
            if (node >= clear)
                for (int end = -1; end <= 1; end += 2) overArch(alongX, end * node, (int) (half * 0.95), over + rng.nextInt(over / 2), rng.nextInt(5) == 0);
    }

    /** A pointed rib over the ring, springing from outriggers at the deck's edge. Some have lost one side's crown. */
    private void overArch(boolean alongX, int u, int span, int height, boolean broken) {
        for (int t = -1; t <= 1; t++) {
            across(alongX, u + t, DECK, 0, span + 1, TRIM);
            for (int s = -1; s <= 1; s += 2) {
                int prev = 0;
                for (int v = span; v >= (broken && s > 0 ? span * 3 / 5 : 0); v--) {
                    int rise = (int) Math.round(height * Math.pow(1 - v / (double) span, 0.55));
                    for (int y = prev; y <= rise; y++) {
                        place(alongX, u + t, DECK + 1 + y, s * v, TRIM);
                        if (y > 2) place(alongX, u + t, DECK + 1 + y, s * (v + 1), TILE);
                    }
                    // cusps hang inside the arch
                    if (v % 5 == 2 && rise > 6) for (int d = 1; d <= 3; d++) place(alongX, u + t, DECK + 1 + rise - d, s * v, d < 3 ? WALL : ROD);
                    prev = rise;
                }
                for (int d = 1; d <= 5; d++) place(alongX, u + t, DECK + d, s * (span + 1), d < 5 ? TRIM : ROD);
            }
        }
        for (int d = 1; d <= height / 3; d++) place(alongX, u, DECK + height + 1 + d, 0, d < height / 6 ? WALL : ROD);
    }

    private void place(boolean alongX, int u, int y, int v, int m) {
        if (alongX) blk(u, y, v, m);
        else blk(v, y, u, m);
    }

    /** Both halves of a cross-section: from |v| = v0 to v1. */
    private void across(boolean alongX, int u, int y, int v0, int v1, int m) {
        for (int v = v0; v <= v1; v++) {
            place(alongX, u, y, v, m);
            place(alongX, u, y, -v, m);
        }
    }

    private void ring() {
        int half = pick(24, 30), rib = pick(11, 17);
        keel(true, C, half, pick(20, 24), rib, 46, pick(24, 32));
        // a long-dead ring: its ends are torn, not finished
        for (int end = -1; end <= 1; end += 2)
            for (int z = -half - 3; z <= half + 3; z++)
                for (int y = DECK - 18; y <= DECK; y++) {
                    int cut = 4 + rng.nextInt(9) + (y % 5);
                    for (int k = 0; k < cut; k++) blk(end * (C - k), y, z, AIR);
                }
        keel(false, ARM + 10, 15, 17, pick(9, 13), 34, pick(16, 20));
        // where the arms cross, the deck stays open
        for (int x = -half - 1; x <= half + 1; x++) put(x, x, DECK + 1, DECK + 40, -half - 1, half + 1, AIR);
        int a = 106, bays = new int[]{8, 12, 16}[rng.nextInt(3)];
        for (int x = -a; x <= a; x++)
            for (int z = -a; z <= a; z++) {
                double d = Math.hypot(x, z);
                if (d > a) continue;
                put(x, x, DECK - 3, DECK, z, z, HULL);
                if (Math.abs(d % 9) < 1) blk(x, DECK, z, TRIM);
                if (d > a - 1.3) {
                    // a run of pointed arches round the arena
                    double t = (Math.atan2(z, x) * a / 7) % 1;
                    double p = Math.abs((t + 1) % 1 - 0.5) * 2;          // 0 mid-arch, 1 on a post
                    int top = 2 + (int) Math.round(5 * Math.sqrt(Math.max(0, 1 - p)));
                    if (p > 0.82) {
                        put(x, x, DECK + 1, DECK + 5, z, z, TRIM);
                        blk(x, DECK + 6, z, ROD);
                    } else {
                        blk(x, DECK + top, z, TRIM);
                        blk(x, DECK + top - 1, z, SLAB_HIGH);
                    }
                }
            }
        for (int x = -a; x <= a; x++)
            for (int z = -a; z <= a; z++) {
                double d = Math.hypot(x, z), turn = Math.atan2(z, x) * bays / (2 * Math.PI) + bays;
                if (d > a - 3) continue;
                double off = Math.abs(turn - Math.floor(turn) - 0.5) * 2 * Math.PI / bays * d;
                double roundel = Math.hypot(d - a * 0.66, off);
                if (roundel < 7) blk(x, DECK, z, Math.abs(roundel - 6) < 1 || Math.abs(roundel - 2.5) < 0.8 ? TRIM : RECESS);
                else if (off < 1.2 && d > 11) blk(x, DECK, z, BRICK);
                else if (Math.abs(off - 3) < 0.6 && d > 22) blk(x, DECK, z, RECESS);
            }
        for (int k = 0; k < bays; k++) {
            double ang = 2 * Math.PI * (k + 0.5) / bays;
            int x = (int) Math.round(64 * Math.cos(ang)), z = (int) Math.round(64 * Math.sin(ang));
            int height = k % 2 == 1 ? pick(20, 34) : pick(38, 52);
            for (int yy = 0; yy < height; yy++) {
                int r = yy < height * 0.45 ? 2 : yy < height * 0.75 ? 1 : 0;
                for (int dx = -r; dx <= r; dx++)
                    for (int dz = -r; dz <= r; dz++)
                        if (Math.abs(dx) + Math.abs(dz) <= r + r / 2) blk(x + dx, DECK + 1 + yy, z + dz, Math.abs(dx) == Math.abs(dz) ? TILE : TRIM);
            }
            int collar = DECK + (int) (height * 0.45);
            for (int[] d : SIDES) {
                int tall = (int) (height * 0.3);
                for (int yy = 1; yy <= tall; yy++) blk(x + 4 * d[0], DECK + yy, z + 4 * d[1], WALL);
                blk(x + 4 * d[0], DECK + tall + 1, z + 4 * d[1], ROD);
                for (int i = 1; i < 4; i++) blk(x + i * d[0], DECK + tall + 4 - i, z + i * d[1], TRIM);
                blk(x + 2 * d[0], collar, z + 2 * d[1], UNDER_E + (d[0] < 0 ? 0 : d[1] < 0 ? 1 : d[0] > 0 ? 2 : 3));
                blk(x + 2 * d[0], collar + 1, z + 2 * d[1], SLAB_LOW);
            }
            if (crystals.size() < 10) crystals.add(new int[]{x, DECK + height + 1, z});
            else blk(x, DECK + height + 1, z, COLD);
        }
        // the plinth at the centre: the game's exit portal comes down on it
        disc(DECK + 1, 9, BRICK);
        disc(DECK + 2, 7, BRICK);
        disc(DECK + 2, 4, RECESS);
    }

    // ---- the carving ------------------------------------------------------------------------------------------


    /** South: the spire's short side turret is there, so nothing long hangs in front of the wheel. */
    private static final int GREAT = 1;
    private int greatY, greatR, greatFace;

    private void flyer(int u0, int u1, int from, int to, int width, int sides) {
        int n = (u1 - u0) * 3;
        for (int i = 0; i <= n; i++) {
            double f = (double) i / n;
            int u = (int) Math.round(u0 + (u1 - u0) * f);
            int straight = (int) Math.round(from + (to - from) * f);
            int arch = (int) Math.round(straight - 8 - 26 * Math.pow(Math.abs(2 * f - 1), 1.8));
            for (int v = -width; v <= width; v += 2 * width) {
                arms(sides, u, u, straight, straight + 2, v, v, TILE);
                arms(sides, u, u, straight + 3, straight + 3, v, v, TRIM);
                arms(sides, u, u, arch, arch + 1, v, v, BRICK);
                if ((u - u0) % 5 == 0) arms(sides, u, u, Math.min(arch, straight), Math.max(arch, straight), v, v, TRIM);
            }
            if ((u - u0) % 10 == 0) arms(sides, u, u, straight, straight, -width, width, TILE);
        }
    }

    /** A spindle hanging from one arm: it swells and waists, ribbed with eight fins, and ends in a needle. */
    private void turretPendant(int side, int pendR, int top, int length, boolean snapped) {
        int cx = SIDES[side < 2 ? side * 2 : side * 2 - 3][0] * ARM, cz = SIDES[side < 2 ? side * 2 : side * 2 - 3][1] * ARM;
        int low = snapped ? top - (int) (length * 0.55) : 0;
        int lobes = 3 + rng.nextInt(2);
        for (int y = top; y >= Math.max(low, top - length); y--) {
            double d = (top - y) / (double) length, swell = Math.abs(Math.sin(Math.PI * (d * lobes + 0.5)));
            double r = (pendR + 1) * Math.pow(1 - d, 0.6) * (0.55 + 0.45 * swell);
            double fin = r + 1 + 2 * (1 - swell);
            int n = (int) Math.ceil(fin);
            for (int x = -n; x <= n; x++)
                for (int z = -n; z <= n; z++) {
                    double h = Math.hypot(x, z), turn = Math.atan2(z, x) * 8 / (2 * Math.PI) + 8, off = Math.abs(turn - Math.floor(turn) - 0.5);
                    boolean rib = off > 0.5 - 0.75 / Math.max(1.5, h);
                    if (h <= r) put(cx + x, cx + x, y, y, cz + z, cz + z,
                            h < r - 1.3 ? RECESS : swell > 0.75 && off < 0.22 ? BARS : swell < 0.2 ? TRIM : TILE);
                    else if (h <= fin && rib) put(cx + x, cx + x, y, y, cz + z, cz + z, TRIM);
                }
            if (swell < 0.04 && r > 2)          // a spray of spikes hangs from every waist
                for (int k = 0; k < 8; k++) {
                    int x = cx + (int) Math.round((fin + 1) * Math.cos(k * Math.PI / 4)), z = cz + (int) Math.round((fin + 1) * Math.sin(k * Math.PI / 4));
                    put(x, x, y, y, z, z, TRIM);
                    for (int i = 1; i <= 6; i++) put(x, x, y - i, y - i, z, z, i < 5 ? WALL : ROD);
                }
        }
        if (!snapped) {
            int y = top - length;
            for (int i = 1; i <= length / 4; i++) put(cx, cx, y - i, y - i, cz, cz, i < length / 6 ? TILE : WALL);
        }
    }

    /** Where the warp tether arrives: a gallery with a door, and claws round the beam. */
    private void receiver() {
        int r = pick(11, 14), y = GALLERY, claw = pick(28, 40);
        disc(y - 1, r - 2, BRICK);
        disc(y, r, HULL);
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                double d = Math.hypot(x, z);
                if (d <= r + 0.4 && d > r - 1.1) blk(x, y + 1, z, TRIM);
            }
        for (int[] uv : new int[][]{{r, (int) (r * 0.45)}, {(int) (r * 0.45), r}})
            for (int sx = -1; sx <= 1; sx += 2)
                for (int sz = -1; sz <= 1; sz += 2) {
                    put(sx * uv[0], sx * uv[0], y + 2, y + 3, sz * uv[1], sz * uv[1], BRICK);
                    blk(sx * uv[0], y + 4, sz * uv[1], WARM);
                }
        for (int v = -2; v <= 2; v += 4) four(4, 4, y + 1, y + 3, v, v, TRIM);
        for (int k = 0; k < 3; k++) {
            four(4, 4, y + 4 + k, y + 4 + k, 2 - k, 2 - k, TRIM);
            four(4, 4, y + 4 + k, y + 4 + k, k - 2, k - 2, TRIM);
        }
        for (int k = 0; k <= claw; k++) {
            double f = (double) k / claw;
            int u = (int) Math.round(2 + (r - 3) * Math.pow(Math.max(0, Math.cos(f * Math.PI / 2)), 0.7));
            int w = f < 0.45 ? 1 : 0;
            four(u - w, u + w, y - 2 - k, y - 2 - k, -w, w, TILE);
            if (k % 5 == 2) four(u - w - 1, u + w + 1, y - 2 - k, y - 2 - k, -w, w, TRIM);
        }
        put(0, 0, 0, y - 2, 0, 0, BEAM);
        arrival = new int[]{r - 2, 0};
    }

    /** The old world held something here: chains from the pinnacles towards the plinth, snapped and lying. */
    private void restraints() {
        for (int[] c : crystals) {
            double reach = rng.nextInt(4) == 0 ? 0.75 : span(0.12, 0.4);
            int x = c[0], z = c[2], tx = (int) Math.round(c[0] * (1 - reach)), tz = (int) Math.round(c[2] * (1 - reach));
            // in straight runs, so every link meets the next
            while (x != tx || z != tz) {
                boolean alongX = Math.abs(tx - x) * Math.abs(c[2]) >= Math.abs(tz - z) * Math.abs(c[0]) && x != tx || z == tz;
                if (alongX) x += Integer.signum(tx - x);
                else z += Integer.signum(tz - z);
                if (at(x, DECK + 1, z) == AIR && at(x, DECK, z) != AIR) blk(x, DECK + 1, z, alongX ? CHAIN_X : CHAIN_Z);
            }
        }
    }

    /** How many unsupported blocks the last sweep took away. */
    public int swept;

    private static boolean real(byte m) { return m != AIR && m != BEAM && m != LAMP; }

    /**
     * Nothing floats. A hanging chain must run up into something solid, and every block must reach the spire
     * through blocks that share a face or an edge. Whatever fails is removed.
     */
    private void sweep() {
        for (int x = 0; x < W; x++)
            for (int z = 0; z < W; z++)
                for (int y = H - 1; y >= 0; y--) {
                    int i = (x * H + y) * W + z;
                    if (grid[i] == CHAIN && !real(get(x, y + 1, z))) {
                        grid[i] = AIR;
                        swept++;
                    }
                }
        boolean[] held = new boolean[grid.length];
        int[] stack = new int[grid.length / 4];
        int top = 0;
        stack[top] = (C * H + DECK) * W + C;
        held[stack[top++]] = true;
        while (top > 0) {
            int i = stack[--top], z = i % W, y = i / W % H, x = i / W / H;
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        int steps = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                        if (steps == 0 || steps == 3 || !real(get(x + dx, y + dy, z + dz))) continue;
                        int j = ((x + dx) * H + y + dy) * W + z + dz;
                        if (!held[j]) {
                            held[j] = true;
                            stack[top++] = j;
                        }
                    }
        }
        for (int i = 0; i < grid.length; i++)
            if (!held[i] && real(grid[i])) {
                grid[i] = AIR;
                swept++;
            }
    }

    // ---- the inside ------------------------------------------------------------------------------------------

    private static int stair(int dx, int dz) { return dx > 0 ? STAIR_E : dx < 0 ? STAIR_W : dz > 0 ? STAIR_S : STAIR_N; }

    private static boolean isStair(byte m) { return m >= STAIR_E && m <= STAIR_N; }

    // ---- the body ---------------------------------------------------------------------------------------------

    /**
     * The whole spire is one turned form: nothing in it is square in plan. Its radius swells round each hall,
     * flares into the one above like the cup of a chalice, and draws down to a needle at the tip.
     * Pairs of {height, radius}; a smooth curve runs through them.
     */
    private double[][] profile;

    private void shape() {
        double[][] p = {{TIP, 6}, {96, 15}, {118, 12}, {150, 19}, {172, 14}, {214, 23}, {244, 40}, {FLOOR_1 - 3, 54},
                {272, 61}, {285, 56}, {299, 65}, {314, 72}, {327, 68}, {337, 78}, {FLOOR_3 - 3, 97}, {372, 107},
                {408, 99}, {428, 96}, {DECK - 4, 103}, {DECK, 106}};
        for (int i = 1; i < p.length - 2; i++) p[i][1] += span(-1, 3);
        profile = p;
    }

    private double radius(int y) {
        double[][] p = profile;
        int i = 0;
        while (i < p.length - 2 && y > p[i + 1][0]) i++;
        double t = Math.max(0, Math.min(1, (y - p[i][0]) / (p[i + 1][0] - p[i][0])));
        double a = p[Math.max(0, i - 1)][1], b = p[i][1], c = p[i + 1][1], d = p[Math.min(p.length - 1, i + 2)][1];
        double r = b + 0.5 * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)));
        // never thinner than what is inside it
        double need = 12;
        if (y >= FLOOR_1 - 3) need = DEPARTURES.a + WALL_THICK;
        if (y >= FLOOR_2 - 3) need = DRAW.a + WALL_THICK;
        if (y >= FLOOR_3 - 3) need = CONFESSION.a + WALL_THICK;
        return Math.max(r, need);
    }

    private void body() {
        int ribs = 24, course = 21 + rng.nextInt(6);
        for (int y = TIP; y <= DECK; y++) {
            double r = radius(y);
            int n = (int) r + 4, u = Math.floorMod(y - TIP, course);
            for (int x = -n; x <= n; x++)
                for (int z = -n; z <= n; z++) {
                    double h = Math.hypot(x, z);
                    if (h > r + 3.2) continue;
                    int count = r < 30 ? ribs / 3 : ribs;
                    double turn = Math.atan2(z, x) * count / (2 * Math.PI) + count;
                    double off = Math.abs(turn - Math.round(turn)) * 2 * Math.PI * Math.max(h, 1) / count;      // blocks from a rib
                    double bay = Math.PI * r / count;                                                         // half a bay
                    boolean rib = off < 1.3;
                    if (h <= r - 1.5) blk(x, y, z, HULL);
                    else if (h <= r) {
                        // a pointed light between each pair of ribs
                        double wide = Math.min(bay - 2.5, Math.max(0, (course - 3 - u) * 0.45));
                        boolean light = u >= 3 && bay - off < wide;
                        boolean lit = light && u % 6 == 4 && bay - off < 1 && ((y - TIP) / course + (int) turn) % 3 != 0;
                        blk(x, y, z, rib ? TRIM : lit ? WARM : light ? RECESS : u == 0 ? TRIM : TILE);
                    } else if (rib && h <= r + (u > course * 2 / 3 ? 2 : 3)) blk(x, y, z, h <= r + 2 ? TRIM : WALL);
                    else if (u == 0 && h <= r + 1.2) blk(x, y, z, TRIM);
                    else if (u == 1 && h <= r + 1.2) blk(x, y, z, SLAB_LOW);
                }
        }
        // a fringe hangs from the lip of each swelling
        for (int lip : new int[]{FLOOR_1 - 3, FLOOR_2 - 3, FLOOR_3 - 3}) {
            double r = radius(lip);
            for (int k = 0; k < 96; k++) {
                double a = k * Math.PI / 48;
                int x = (int) Math.round((r + (k % 4 == 0 ? 1 : 0)) * Math.cos(a)), z = (int) Math.round((r + (k % 4 == 0 ? 1 : 0)) * Math.sin(a));
                int drop = k % 4 == 0 ? 16 + rng.nextInt(12) : k % 2 == 0 ? 8 + rng.nextInt(5) : 3 + rng.nextInt(3);
                for (int d = 1; d <= drop; d++) {
                    blk(x, lip - d, z, d < drop * 0.4 ? TRIM : d < drop - 1 ? WALL : ROD);
                    if (k % 4 == 0 && d < drop * 0.4) blk((int) Math.round((r - 0.5) * Math.cos(a)), lip - d, (int) Math.round((r - 0.5) * Math.sin(a)), TILE);
                }
            }
        }
        // eight slender towers stand off the greatest swelling, running past the deck and below the lip
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4 + Math.PI / 8;
            int x = (int) Math.round(114 * Math.cos(a)), z = (int) Math.round(114 * Math.sin(a));
            spindle(x, z, DECK + 24 + rng.nextInt(18), 396, FLOOR_3 - 40 - rng.nextInt(24), 8);
        }
        // great ribs spring from the bowl, stand clear of the belly and come home to the deck
        for (int k = 0; k < 8; k++) {
            if (k == 2) continue;                       // the window's bearing
            double a = k * Math.PI / 4;
            int from = FLOOR_2 - 30 - (k % 2) * 16;
            int px = 0, py = 0, pz = 0;
            for (int i = 0; i <= 240; i++) {
                double t = i / 240.0, y = from + (DECK - from) * t;
                double r = radius((int) y) - 1 + (k % 2 == 0 ? 17 : 11) * Math.pow(Math.sin(Math.PI * t), 0.8);
                int x = (int) Math.round(r * Math.cos(a)), z = (int) Math.round(r * Math.sin(a)), yy = (int) Math.round(y);
                if (i > 0 && x == px && yy == py && z == pz) continue;
                for (int dx = -1; dx <= 1; dx++)
                    for (int dz = -1; dz <= 1; dz++) blk(x + dx, yy, z + dz, dx == 0 || dz == 0 ? TRIM : WALL);
                if (i % 30 == 15) for (double q = radius(yy) - 1; q < r; q += 0.5)      // ties back to the wall
                    blk((int) Math.round(q * Math.cos(a)), yy, (int) Math.round(q * Math.sin(a)), TRIM);
                px = x; py = yy; pz = z;
            }
        }
        // and a crown of curled petals round the deck
        for (int k = 0; k < 32; k++)
            curl(0, 0, k * Math.PI / 16 + Math.PI / 32, 106, k % 2 == 0 ? 20 + rng.nextInt(7) : 9, k % 2 == 0 ? 10 : 5);
    }

    /** A slender turned tower that swells and waists, ribbed with eight fins and needled at both ends. */
    private void spindle(int cx, int cz, int top, int mid, int bottom, int r) {
        for (int y = bottom; y <= top; y++) {
            double d = y >= mid ? (y - mid) / (double) (top - mid + 1) : (mid - y) / (double) (mid - bottom + 1);
            double swell = Math.abs(Math.sin(Math.PI * ((y - mid) / 23.0 + 0.5)));
            double rr = r * Math.pow(1 - d, 0.55) * (0.62 + 0.38 * swell), fin = rr + 1 + 2 * (1 - swell);
            int n = (int) Math.ceil(fin);
            for (int x = -n; x <= n; x++)
                for (int z = -n; z <= n; z++) {
                    double h = Math.hypot(x, z), turn = Math.atan2(z, x) * 8 / (2 * Math.PI) + 8, off = Math.abs(turn - Math.floor(turn) - 0.5);
                    if (h <= rr) blk(cx + x, y, cz + z, h < rr - 1.3 ? HULL : swell > 0.8 && off < 0.2 ? WARM : swell < 0.2 ? TRIM : TILE);
                    else if (h <= fin && off > 0.5 - 0.75 / Math.max(1.5, h)) blk(cx + x, y, cz + z, TRIM);
                }
        }
        for (int k = 1; k <= 12; k++) {
            blk(cx, top + k, cz, k < 8 ? WALL : ROD);
            blk(cx, bottom - k, cz, k < 8 ? WALL : ROD);
        }
    }

    /** A rib that leaves the deck's level at radius {@code from}, rises, leans out and curls over. */
    private void curl(int cx, int cz, double a, double from, int height, double out) {
        int x = (int) Math.round(from * Math.cos(a)), y = DECK, z = (int) Math.round(from * Math.sin(a));
        blk(cx + x, y, cz + z, TRIM);
        for (int i = 1; i <= 52; i++) {
            double t = Math.min(1, i / 40.0), over = Math.max(0, i - 40) / 12.0;
            double r = from + out * t * t + 2.5 * over, up = height * t * (1.7 - 0.7 * t) - 4 * over * over;
            int tx = (int) Math.round(r * Math.cos(a)), tz = (int) Math.round(r * Math.sin(a)), ty = DECK + (int) Math.round(up);
            // one face at a time, so that no block hangs by a corner
            while (x != tx || y != ty || z != tz) {
                if (y != ty) y += Integer.signum(ty - y);
                else if (x != tx) x += Integer.signum(tx - x);
                else z += Integer.signum(tz - z);
                blk(cx + x, y, cz + z, t < 0.75 ? TRIM : WALL);
            }
        }
        blk(cx + x, y - 1, cz + z, LANTERN);
    }

    /** The last vent comes out through an open flower: eight tall ribs curling back, the ways off between. */
    private void flower(int cx, int cz) {
        for (int k = 0; k < 8; k++) curl(cx, cz, Math.PI / 8 + k * Math.PI / 4, 6.4, k % 2 == 0 ? 15 : 11, 6);
    }

    /** Where a shape is laid on a curved wall: {@code u} out from the axis, {@code v} along the arc. */
    private interface Curved { void at(int x, int z, int u, int v); }

    /** Every cell of the ring u0..u1 within halfV of the bearing {@code centre} (degrees, clockwise from east). */
    private void wrap(double centre, double reference, int halfV, int u0, int u1, Curved paint) {
        double mid = Math.toRadians(centre);
        for (int x = -u1 - 1; x <= u1 + 1; x++)
            for (int z = -u1 - 1; z <= u1 + 1; z++) {
                int u = (int) Math.round(Math.hypot(x, z));
                if (u < u0 || u > u1) continue;
                double turn = Math.atan2(z, x) - mid;
                turn -= 2 * Math.PI * Math.round(turn / (2 * Math.PI));
                int v = (int) Math.round(turn * reference);
                if (Math.abs(v) <= halfV) paint.at(x, z, u, v);
            }
    }

    // ---- the three halls ------------------------------------------------------------------------------------

    /*
     * One plan, three sizes. Each hall is a great eight-sided room inside a drum of its own, its floor laid out
     * around the axis. From the bottom: the departures, where the old world left; the draw, where it took its
     * power; the confession, with the whole story round the walls under one vault. You cross each hall to reach
     * the next vent. x east, z south.
     */
    private static final int FLOOR_1 = GALLERY + 216, FLOOR_2 = FLOOR_1 + 40, FLOOR_3 = FLOOR_2 + 48;
    /** A round hall of radius {@code a}; the roof slab starts at {@code top + 1}. */
    private record Room(int floor, int top, int a) {
        boolean in(int x, int z) { return x * x + z * z <= a * a + a; }
        /** 0 on the axis, 1 on the wall. */
        double out(int x, int z) { return Math.hypot(x, z) / a; }
    }
    private static final Room DEPARTURES = new Room(FLOOR_1, FLOOR_1 + 35, 48);
    private static final Room DRAW = new Room(FLOOR_2, FLOOR_2 + 43, 58);
    private static final Room CONFESSION = new Room(FLOOR_3, DECK - 4, 90);
    private static final Room[] ROOMS = {DEPARTURES, DRAW, CONFESSION};

    /** Which hall has its floor at this height, counting from the lowest, or -1 if none has. */
    static int hallAt(int y) {
        for (int i = 0; i < ROOMS.length; i++) if (Math.abs(ROOMS[i].floor - y) <= 2) return i;
        return -1;
    }

    /** How many halls, from the lowest, are fought through. */
    static final int FIGHTS = 2;

    /** How far from the axis that hall's wall stands. */
    static int hallRadius(int hall) { return ROOMS[hall].a; }
    private static final int WALL_THICK = 5, VENT_R = 5;

    private void interior() {
        for (Room r : ROOMS)
            for (int x = -r.a; x <= r.a; x++)
                for (int z = -r.a; z <= r.a; z++)
                    if (r.in(x, z)) put(x, x, r.floor + 1, r.top, z, z, AIR);
        stem();
        departures(DEPARTURES);
        draw(DRAW);
        confession(CONFESSION);
        // the way up: across each hall from where you came in
        vent(0, GALLERY, 0, FLOOR_1 - GALLERY, false);
        vent(0, FLOOR_1, -30, FLOOR_2 - FLOOR_1, true);
        vent(0, FLOOR_2, 32, FLOOR_3 - FLOOR_2, true);
        vent(0, FLOOR_3, -52, DECK - FLOOR_3, false);
        halls.add(new Hall(FLOOR_1, DEPARTURES.top - FLOOR_1, "departures"));
        halls.add(new Hall(FLOOR_2, DRAW.top - FLOOR_2, "draw"));
        halls.add(new Hall(FLOOR_3, CONFESSION.top - FLOOR_3, "confession"));
    }

    /**
     * A wide vent: a grated dais you can step onto anywhere, a well as wide as the dais through the floor above,
     * and a railing round the mouth with four ways off.
     */
    private void vent(int cx, int y, int cz, int rise, boolean sealed) {
        int up = y + rise;
        for (int x = -9; x <= 9; x++)
            for (int z = -9; z <= 9; z++) {
                double r = Math.hypot(x, z);
                double turn = (Math.atan2(z, x) / (Math.PI / 8) + 16) % 1;
                if (r <= VENT_R + 2.2)
                    blk(cx + x, y, cz + z, r > VENT_R + 1.2 ? TRIM : r > VENT_R ? BRICK : Math.abs(r - 3) < 0.55 || Math.abs(turn - 0.5) * r < 0.5 ? TRIM : RECESS);
                if (r <= VENT_R + 0.4) put(cx + x, cx + x, y + 1, up + 4, cz + z, cz + z, AIR);
                else if (r <= VENT_R + 1.6) {       // the collar of the well, through the roof and floor
                    for (int u = up - 4; u <= up; u++) if (at(cx + x, u, cz + z) != AIR) blk(cx + x, u, cz + z, u == up || u == up - 4 ? TRIM : TILE);
                    if (up != DECK && Math.abs(x) > 2 && Math.abs(z) > 2) blk(cx + x, up + 1, cz + z, WALL);
                }
            }
        blk(cx, y, cz, VENT);
        lifts.add(new Lift(cx, y, cz, rise + 4, sealed));
        for (int a = -1; a <= 1; a += 2)
            for (int b = -1; b <= 1; b += 2) {          // four needles round the dais
                int x = cx + a * 5, z = cz + b * 5;
                for (int k = 1; k <= 7; k++) blk(x, y + k, z, k < 3 ? TRIM : k < 7 ? WALL : ROD);
                for (int[] s : SIDES) blk(x + s[0], y + 1, z + s[1], SLAB_LOW);
            }
        if (up == DECK) flower(cx, cz);
    }

    /** The long lift up the needle: a wide shaft, ringed and ribbed, with pointed lights onto the Earth. */
    private void stem() {
        int y0 = GALLERY, y1 = FLOOR_1;
        for (int x = -11; x <= 11; x++)
            for (int z = -11; z <= 11; z++) {
                double r = Math.hypot(x, z), angle = (Math.atan2(z, x) + 2 * Math.PI) % (2 * Math.PI);
                if (r > 10.6) continue;
                if (r > 8.4) {
                    double bay = angle * 12 / (2 * Math.PI), off = Math.abs(bay - Math.floor(bay) - 0.5);
                    for (int y = y0 + 1; y < y1 - 3; y++) {
                        int k = Math.floorMod(y - y0, 24);
                        boolean light = y > y0 + 8 && off < 0.3 && k >= 3 && k <= 20 - (int) (off * 20) && r < 9.6;
                        blk(x, y, z, light ? BARS : off > 0.4 || k == 0 ? TRIM : k == 1 ? TILE : BRICK);
                    }
                    if (Math.min(angle, 2 * Math.PI - angle) < 0.45) put(x, x, y0 + 1, y0 + 6, z, z, AIR);
                } else put(x, x, y0 + 1, y1 - 1, z, z, AIR);
            }
        for (int y = y0 + 12; y < y1 - 6; y += 12)
            for (int k = 0; k < 6; k++) {
                double a = k * Math.PI / 3 + y * 0.02;
                int x = (int) Math.round(7.6 * Math.cos(a)), z = (int) Math.round(7.6 * Math.sin(a));
                for (int d = 0; d <= 2; d++) blk((int) Math.round((7.6 + d * 0.6) * Math.cos(a)), y, (int) Math.round((7.6 + d * 0.6) * Math.sin(a)), TRIM);
                blk(x, y - 1, z, LANTERN);
            }
    }

    /**
     * Floor, walls and vault shared by the halls: rings and spokes underfoot, a base course, giant clustered
     * piers at the eight corners, and a ribbed dome springing from {@code spring}.
     */
    private void shell(Room r, int spring, int ribs) {
        for (int x = -r.a; x <= r.a; x++)
            for (int z = -r.a; z <= r.a; z++) {
                if (!r.in(x, z)) continue;
                double out = r.out(x, z), d = Math.hypot(x, z);
                double turn = Math.atan2(z, x) * ribs / (2 * Math.PI) + ribs, off = Math.abs(turn - Math.round(turn)) * 2 * Math.PI * d / ribs;
                // the floor
                int ring = (int) Math.floor(d) % 14;
                int m = out > 0.94 ? RECESS : ring == 0 ? TRIM : ring == 1 || ring == 13 ? RECESS : off < 0.8 ? TRIM : off < 1.8 ? BRICK
                        : (x + z & 1) == 0 && ring >= 6 && ring <= 8 ? TILE : HULL;
                if (d < 9) m = d > 8 || Math.abs(d - 4) < 0.6 || off < 0.7 && d > 4 ? TRIM : d < 4 ? BRICK : RECESS;
                blk(x, r.floor, z, m);
                // the dome: ribs stand a block proud of the webs, with a boss ring part way up
                double rise = (r.top - spring) * Math.pow(Math.max(0, 1 - out * out), 0.55);
                int soffit = spring + (int) Math.round(rise);
                boolean rib = off < 1.1 || Math.abs(out - 0.6) < 0.012 || Math.abs(out - 0.3) < 0.015;
                for (int y = soffit - (rib ? 1 : 0); y <= r.top; y++)
                    blk(x, y, z, y > soffit ? RECESS : rib ? TRIM : (int) (turn * 3) % 3 == 0 ? BRICK : TILE);
                // the walls: a stepped base, a string course, a cornice where the vault springs
                for (int[] s : SIDES) {
                    if (r.in(x + s[0], z + s[1])) continue;
                    int in = s[0] > 0 ? 0 : s[1] > 0 ? 1 : s[0] < 0 ? 2 : 3;
                    blk(x, r.floor + 1, z, BRICK);
                    blk(x, r.floor + 2, z, STAIR_E + in);
                    blk(x, r.floor + 6, z, UNDER_E + in);
                    blk(x, spring - 1, z, UNDER_E + in);
                    blk(x, spring, z, TRIM);
                    blk(x - s[0], spring, z - s[1], UNDER_E + in);
                }
            }
        arcade(r, spring);
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4 + Math.PI / 8;
            cluster((int) Math.round((r.a - 3) * Math.cos(a)), (int) Math.round((r.a - 3) * Math.sin(a)), r.floor, spring);
        }
    }

    /**
     * No wall is a plain sheet: banded courses, a pilaster every bay standing proud of it, and between each pair
     * a tall pointed niche sunk two deep with a lamp at its foot.
     */
    private void arcade(Room r, int spring) {
        int bay = 9 + rng.nextInt(3), tall = Math.min(spring - r.floor - 4, 30);
        for (int x = -r.a; x <= r.a; x++)
            for (int z = -r.a; z <= r.a; z++) {
                if (!r.in(x, z)) continue;
                for (int[] s : SIDES) {
                    if (r.in(x + s[0], z + s[1])) continue;
                    int k = Math.floorMod((int) Math.round(Math.atan2(z, x) * r.a), bay), mid = Math.abs(k - bay / 2);
                    for (int y = r.floor + 3; y < spring - 1; y++) {
                        int u = y - r.floor;
                        blk(x + s[0], y, z + s[1], u % 7 == 0 ? TRIM : u % 7 == 1 ? RECESS : u / 7 % 2 == 0 ? BRICK : TILE);
                        if (k == 0) {
                            blk(x, y, z, u % 14 == 0 ? BRICK : TRIM);
                            continue;
                        }
                        int arch = tall - mid * 2;
                        if (mid < bay / 2 - 1 && u >= 4 && u <= arch) {
                            blk(x + s[0], y, z + s[1], AIR);
                            blk(x + 2 * s[0], y, z + 2 * s[1], mid == 0 ? TRIM : RECESS);
                            if (u == 4 && mid == 0) blk(x + s[0], y, z + s[1], LANTERN_UP);
                        } else if (mid < bay / 2 && u == arch + 1) blk(x + s[0], y, z + s[1], TRIM);
                    }
                    if (k == 0) blk(x, r.floor + tall / 2, z, LAMP);
                }
            }
    }

    /** A giant pier: an eight-sided core wrapped in slender shafts, on a stepped foot, flaring into the vault. */
    private void cluster(int cx, int cz, int floor, int spring) {
        for (int x = -5; x <= 5; x++)
            for (int z = -5; z <= 5; z++) {
                double d = Math.hypot(x, z), turn = Math.atan2(z, x) * 8 / (2 * Math.PI) + 8, off = Math.abs(turn - Math.round(turn)) * 2 * Math.PI * d / 8;
                for (int y = floor + 1; y <= spring + 6; y++) {
                    double flare = Math.max(0, y - (spring - 4)) * 0.3, foot = Math.max(0, floor + 4 - y);
                    if (d <= 2.3 + flare + foot * 0.6) blk(cx + x, y, cz + z, y % 16 == 0 ? BRICK : TILE);
                    else if (d <= 3.6 + flare && off < 0.6) blk(cx + x, y, cz + z, y % 16 == 0 ? TRIM : y < spring - 4 ? WALL : TRIM);
                    else if (d <= 3.8 + foot * 0.7 && foot > 0) blk(cx + x, y, cz + z, TRIM);
                    else if (y % 16 == 0 && d <= 3.6) blk(cx + x, y, cz + z, SLAB_HIGH);
                }
            }
        for (int[] s : SIDES) blk(cx + 4 * s[0], floor + 5, cz + 4 * s[1], LANTERN_UP);
        for (int y = floor + 9; y < spring; y += 12)
            for (int[] s : SIDES) blk(cx + 5 * s[0], y, cz + 5 * s[1], LAMP);
    }

    /** A ring of lanterns hung on a chain from the vault over (x, z), its ring at height y. */
    private void chandelier(int x, int y, int z, int radius, int top) {
        int k = y + 1;
        while (k <= top && at(x, k, z) == AIR) blk(x, k++, z, CHAIN);
        // a great hoop, and a small one hung inside it, held by six curved arms
        for (int dx = -radius - 1; dx <= radius + 1; dx++)
            for (int dz = -radius - 1; dz <= radius + 1; dz++) {
                double d = Math.hypot(dx, dz);
                if (Math.abs(d - radius) < 0.55) {
                    blk(x + dx, y, z + dz, TRIM);
                    if (Math.floorMod(dx * 3 + dz, 3) == 0) {
                        blk(x + dx, y - 1, z + dz, LANTERN);
                        blk(x + dx, y + 1, z + dz, ROD);
                    }
                }
                if (Math.abs(d - radius * 0.45) < 0.55) blk(x + dx, y + 2, z + dz, TRIM);
            }
        for (int arm = 0; arm < 6; arm++) {
            double a = arm * Math.PI / 3 + 0.3;
            for (double q = 0; q <= radius; q += 0.5)
                blk(x + (int) Math.round(q * Math.cos(a + q * 0.12)), y + (q < radius * 0.5 ? 2 : q < radius * 0.75 ? 1 : 0),
                        z + (int) Math.round(q * Math.sin(a + q * 0.12)), WALL);
        }
    }

    /**
     * A pointed blind arch sunk into the wall at bearing {@code at}: {@code half} wide each way, {@code tall}
     * high, {@code deep} into the drum, framed in two orders and curved with the wall.
     */
    private void archway(Room r, double at, int half, int tall, int deep, int back) {
        int point = (int) (half * 1.6);
        wrap(at, r.a, half + 2, r.a - 1, r.a + deep, (x, z, u, w) -> {
            for (int k = 0; k <= tall + 2; k++) {
                if (k == 0) {
                    if (u == r.a && Math.abs(w) <= half) blk(x, r.floor, z, TRIM);
                    continue;
                }
                double lim = k <= tall - point ? half : half * Math.sqrt(Math.max(0, 1 - Math.pow((k - tall + point) / (double) point, 1.7)));
                boolean open = Math.abs(w) <= lim && k <= tall;
                boolean frame = !open && Math.abs(w) <= lim + 2 && (k <= tall + 1 || Math.abs(w) <= 1);
                if (open && u > r.a) blk(x, r.floor + k, z, u == r.a + deep ? back : AIR);
                else if (frame && u == r.a) blk(x, r.floor + k, z, TRIM);
                else if (frame && u == r.a - 1) blk(x, r.floor + k, z, Math.abs(w) > lim + 1 || k > tall ? WALL : TRIM);
            }
        });
    }

    /** Where the old world left: ranks of benches facing the axis, their baggage, and seven sealed berths. */
    private void departures(Room r) {
        int spring = r.floor + 22;
        shell(r, spring, 16);
        for (int k = 0; k < 8; k++) {
            double at = k * 45;
            if (k == 6) continue;                    // north: where the next vent stands
            archway(r, at, 5, 17, 5, RECESS);
            wrap(at, r.a, 4, r.a + 3, r.a + 4, (x, z, u, v) -> {
                if (u == r.a + 3 && Math.floorMod(v, 2) == 1) for (int y = 1; y <= 11; y++) blk(x, r.floor + y, z, BARS);
                if (u == r.a + 4 && v == 0) blk(x, r.floor + 13, z, COLD);
            });
        }
        for (int x = -40; x <= 40; x++)
            for (int z = -40; z <= 40; z++) {
                double d = Math.hypot(x, z), deg = Math.toDegrees(Math.atan2(z, x));
                // aisles on the four axes and the diagonals
                double aisle = Math.abs(deg / 45 - Math.round(deg / 45)) * Math.PI / 4 * d;
                if (aisle < 3 || Math.hypot(x, z + 30) < 10) continue;
                for (int rank : new int[]{16, 23, 30, 37}) {
                    if (Math.abs(d - rank) < 0.5) blk(x, r.floor + 1, z, WOOD);
                    else if (Math.abs(d - rank - 1) < 0.5) {
                        blk(x, r.floor + 1, z, BRICK);
                        blk(x, r.floor + 2, z, WOOD);
                    } else if (Math.abs(d - rank + 2) < 0.5 && at(x, r.floor + 1, z) == AIR && rng.nextInt(9) == 0) {
                        int m = new int[]{BARREL, BARREL, SHELF, POT}[rng.nextInt(4)];       // what was left behind
                        blk(x, r.floor + 1, z, m);
                        if (m == BARREL && rng.nextBoolean()) blk(x, r.floor + 2, z, SLAB_LOW);
                    }
                }
            }
        for (int x = -42; x <= 42; x++)          // plain flags between the ranks, so the benches read
            for (int z = -42; z <= 42; z++) {
                double d = Math.hypot(x, z), deg = Math.toDegrees(Math.atan2(z, x));
                double aisle = Math.abs(deg / 45 - Math.round(deg / 45)) * Math.PI / 4 * d;
                if (d > 12 && d < 40) blk(x, r.floor, z, aisle < 1 ? TRIM : aisle < 3 ? BRICK : HULL);
            }
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k + Math.PI / 8;
            chandelier((int) Math.round(26 * Math.cos(a)), r.floor + 17, (int) Math.round(26 * Math.sin(a)), 3, r.top);
        }
        lamps(r, 20, 9);
        // round lamp standards between the ranks: the only cover on the gate line
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k + Math.PI / 8;
            int cx = (int) Math.round(26.5 * Math.cos(a)), cz = (int) Math.round(26.5 * Math.sin(a));
            for (int x = -2; x <= 2; x++)
                for (int z = -2; z <= 2; z++) {
                    double d = Math.hypot(x, z);
                    if (d > 2.3) continue;
                    put(cx + x, cx + x, r.floor + 1, r.floor + 3, cz + z, cz + z, d > 1.5 ? WALL : TILE);
                    blk(cx + x, r.floor + 4, cz + z, d > 1.5 ? SLAB_LOW : TRIM);
                }
            blk(cx, r.floor + 5, cz, LAMP);
        }
    }

    /** Where the old world took its power: chains down into a gold basin, and eight tanks piped to it. */
    /**
     * Two rings of catwalk over the works, carried by beams from the wall: what the lineman swings under. None crosses
     * the south bearing, where the vent up stands.
     */
    private void gantry(Room r) {
        int y = r.floor + 13;
        for (int x = -r.a; x <= r.a; x++)
            for (int z = -r.a; z <= r.a; z++) {
                double d = Math.hypot(x, z), deg = Math.floorMod((long) Math.round(Math.toDegrees(Math.atan2(z, x))), 360L);
                double spoke = Math.abs(deg / 45 - Math.round(deg / 45)) * Math.PI / 4 * d;
                boolean south = Math.abs(deg - 90) < 22;
                boolean ring = Math.abs(d - 22) < 1.6 || Math.abs(d - 46) < 1.6;
                boolean beam = !south && spoke < 1.2 && d > 22 && d <= r.a;
                if (south && d > 24 && d < 40) continue;                    // clear of the lift's well
                if (ring || beam) blk(x, y, z, ring && Math.abs(d - Math.round(d / 22) * 22) < 0.5 ? TRIM : TILE);
                if (beam && d % 8 < 1) blk(x, y + 1, z, SLAB_LOW);
            }
    }

    private void draw(Room r) {
        int spring = r.floor + 28;
        shell(r, spring, 16);
        // the basin
        for (int x = -16; x <= 16; x++)
            for (int z = -16; z <= 16; z++) {
                double d = Math.hypot(x, z);
                if (d > 15.5) continue;
                if (d > 13.5) {
                    blk(x, r.floor + 1, z, TRIM);
                    blk(x, r.floor + 2, z, SLAB_LOW);
                } else if (d > 12) blk(x, r.floor + 1, z, SLAB_LOW);
                else blk(x, r.floor, z, Math.abs(d - 9) < 0.7 || d < 3 || (Math.abs(x) <= 0 || Math.abs(z) <= 0) && d < 9 ? MURAL_GOLD : RECESS);
            }
        // the chains that carried it down, from the crown of the vault
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k;
            for (int rr : new int[]{4, 7}) {
                if (rr == 7 && k % 2 == 1) continue;
                int x = (int) Math.round(rr * Math.cos(a)), z = (int) Math.round(rr * Math.sin(a));
                int low = r.floor + 6 + rng.nextInt(7);
                for (int y = low; y <= r.top && (y < low + 3 || at(x, y, z) == AIR); y++) blk(x, y, z, CHAIN);
                blk(x, low - 1, z, LANTERN);
            }
        }
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k + Math.PI / 8;
            int cx = (int) Math.round(38 * Math.cos(a)), cz = (int) Math.round(38 * Math.sin(a)), tall = 16 + (k % 2) * 6;
            for (int x = -5; x <= 5; x++)
                for (int z = -5; z <= 5; z++) {
                    double d = Math.hypot(x, z);
                    if (d > 5.4) continue;
                    for (int y = 1; y <= tall + 4; y++) {
                        boolean band = y == 1 || y == tall / 2 || y == tall;
                        double dome = y > tall ? Math.sqrt(Math.max(0, 1 - Math.pow((y - tall) / 4.5, 2))) * 4.6 : 4.6;
                        if (band && d <= 5.4 && y <= tall) blk(cx + x, r.floor + y, cz + z, TRIM);
                        else if (d <= dome) blk(cx + x, r.floor + y, cz + z, y > tall || y % 5 == 0 ? TILE : TANK);
                    }
                }
            for (int y = tall + 5; y <= tall + 7; y++) blk(cx, r.floor + y, cz, y < tall + 7 ? WALL : ROD);
            // pipes in to the basin, on posts
            for (int i = 20; i <= 66; i++) {
                double d = i / 2.0;
                int x = (int) Math.round(d * Math.cos(a)), z = (int) Math.round(d * Math.sin(a));
                blk(x, r.floor + 9, z, GIRDER);
                blk((int) Math.round((i + 1) / 2.0 * Math.cos(a)), r.floor + 9, z, GIRDER);
                if (i == 32 || i == 48) for (int y = 1; y < 9; y++) blk(x, r.floor + y, z, y == 1 ? TRIM : WALL);
            }
            for (int y = 1; y < 9; y++) blk((int) Math.round(13 * Math.cos(a)), r.floor + y, (int) Math.round(13 * Math.sin(a)), WALL);
        }
        gantry(r);
        // great wheels on the four walls
        for (int side = 0; side < 4; side++) {
            int cy = r.floor + 16;
            wrap(side * 90, r.a, 13, r.a, r.a + 2, (x, z, u, v) -> {
                for (int dy = -13; dy <= 13; dy++) {
                    double d = Math.hypot(v, dy), turn = Math.atan2(dy, v) * 8 / (2 * Math.PI) + 8, off = Math.abs(turn - Math.round(turn)) * 2 * Math.PI * d / 8;
                    if (d > 12.5) continue;
                    if (u == r.a + 2) blk(x, cy + dy, z, RECESS);
                    else if (u == r.a + 1) blk(x, cy + dy, z, AIR);
                    else blk(x, cy + dy, z, d > 11 ? TRIM : d > 9.5 ? COG : off < 0.8 || Math.abs(d - 4) < 0.6 ? TILE : d < 2 ? WARM : AIR);
                }
            });
        }
        for (int k = 0; k < 4; k++) {
            double a = Math.PI / 2 * k + Math.PI / 4;
            chandelier((int) Math.round(30 * Math.cos(a)), r.floor + 26, (int) Math.round(30 * Math.sin(a)), 4, r.top);
        }
        lamps(r, 22, 10);
    }

    /** Unseen light round a hall, near the floor and again higher up. */
    private void lamps(Room r, int radius, int step) {
        for (int x = -r.a + 6; x <= r.a - 6; x += step)
            for (int z = -r.a + 6; z <= r.a - 6; z += step)
                if (r.in(x, z) && at(x, r.floor + 7, z) == AIR) {
                    blk(x, r.floor + 7, z, LAMP);
                    if (at(x, r.floor + radius, z) == AIR) blk(x, r.floor + radius, z, LAMP);
                }
    }

    /**
     * The hall of the confession: the six scenes round three walls, two to a wall, each in its own pointed bay;
     * the great window on the fourth; a broken clamp on the dais between, its chains run up into the vault.
     */
    private void confession(Room r) {
        int spring = r.floor + 66;
        shell(r, spring, 24);
        double[] bearings = {135, 180, 225, 315, 0, 45};          // clockwise from beside the window
        for (int i = 0; i < 6; i++) mural(r, bearings[i], i);
        // the dais and the clamp: two broken jaws of a ring that once closed on something vast
        for (int x = -20; x <= 20; x++)
            for (int z = -20; z <= 20; z++) {
                double d = Math.hypot(x, z);
                if (d <= 19) blk(x, r.floor + 1, z, d > 17.5 ? SLAB_LOW : d > 16 ? TRIM : BRICK);
                if (d <= 15) blk(x, r.floor + 2, z, d > 13.5 ? SLAB_LOW : Math.abs(d - 9) < 0.6 ? TRIM : RECESS);
            }
        for (int s = -1; s <= 1; s += 2)
            for (int i = 0; i <= 90; i++) {
                double t = i / 90.0, turn = t * Math.PI * 0.85;
                double x = s * (3 + 11 * Math.sin(turn)), y = r.floor + 4 + 13 * (1 - Math.cos(turn)) * 0.9;
                double thick = 2.7 * (1 - t) + 0.2;
                for (int a = -3; a <= 3; a++)
                    for (int b = -3; b <= 3; b++)
                        for (int c = -3; c <= 3; c++)
                            if (a * a + b * b + c * c <= thick * thick)
                                blk((int) Math.round(x) + a, (int) Math.round(y) + b, c, i % 18 < 3 ? RECESS : TRIM);
            }
        for (int s = -1; s <= 1; s += 2) {
            disc(r.floor + 3, 5, TRIM);
            int x = s * 12;
            for (int y = r.floor + 17; y <= r.top && at(x, y, 0) != TRIM; y++) blk(x, y, 0, CHAIN);
        }
        archway(r, 270, 14, 58, 4, RECESS);               // behind the clamp, the one bay with no story
        greatWindow(r);
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k;
            chandelier((int) Math.round(46 * Math.cos(a)), r.floor + 60, (int) Math.round(46 * Math.sin(a)), 5, r.top);
        }
        for (int ring = 1; ring <= 2; ring++)
            for (int k = 0; k < 8 * ring; k++) {
                double a = Math.PI / 4 / ring * (k + 0.5);
                int x = (int) Math.round(30 * ring * Math.cos(a)), z = (int) Math.round(30 * ring * Math.sin(a));
                for (int y : new int[]{8, 30, 56}) if (at(x, r.floor + y, z) == AIR) blk(x, r.floor + y, z, LAMP);
            }
    }

    /** One carving in its bay, curved with the wall: the niche, the pointed frame, a sill, and raking light. */
    private void mural(Room r, double bearing, int scene) {
        int base = r.floor + 9, half = MURAL_W / 2;
        // the baked carving faces south; turn its shapes to face the middle from this bearing
        int rot = (Math.floorMod((int) Math.round(bearing / 90), 4) + 1) % 4;
        int[][][] carved = new int[MURAL_W][MURAL_H][8];
        if (MURALS != null)
            for (int[] c : MURALS[scene]) {
                int m = c[3] == 43 ? MURAL_GOLD : MURAL + c[3];
                if (c[3] >= 3 && c[3] < 43) m = MURAL + 3 + Math.floorMod((c[3] - 3) / 10 + rot, 4) * 10 + (c[3] - 3) % 10;
                if (c[0] < MURAL_W && c[1] < MURAL_H && c[2] < 8) carved[c[0]][c[1]][c[2]] = m;
            }
        wrap(bearing, r.a, half + 3, r.a - 5, r.a + 3, (x, z, u, w) -> {
            double edge = Math.abs(w) / (double) (half + 1);
            int arch = base + MURAL_H + 1 + (int) Math.round(7 * Math.pow(Math.max(0, 1 - Math.pow(edge, 2)), 0.8));
            for (int y = base - 2; y <= base + MURAL_H + 11; y++) {
                boolean open = Math.abs(w) <= half && y >= base && y < base + MURAL_H;
                if (open) {
                    int depth = r.a + 2 - u;
                    int m = depth >= 0 && depth < 8 ? carved[w + half][y - base][depth] : 0;
                    if (u >= r.a && u <= r.a + 2) blk(x, y, z, m != 0 ? m : AIR);
                    else if (u == r.a + 3) blk(x, y, z, RECESS);
                    else if (m != 0) blk(x, y, z, m);
                } else if (Math.abs(w) <= half + 3 && y <= arch && (u == r.a || u == r.a - 1)) {
                    boolean rim = Math.abs(w) > half || y < base || y >= arch - 1;
                    if (u == r.a) blk(x, y, z, rim ? TRIM : y % 4 == 0 ? BRICK : TILE);
                    else if (rim && (Math.abs(w) > half + 1 || y == arch || y == base - 1)) blk(x, y, z, Math.abs(w) > half + 1 ? WALL : SLAB_HIGH);
                }
            }
        });
        wrap(bearing, r.a, half, r.a - 7, r.a - 7, (x, z, u, v) -> {
            if (v != -half + 2 && v != -6 && v != half - 12) return;
            for (int y = base + 2; y < base + MURAL_H; y += 8) if (v != half - 12 || y % 16 < 8) blk(x, y, z, LAMP);
        });
    }

    /** The one great wheel in the south wall, curved with it, seen from the whole hall. */
    private void greatWindow(Room r) {
        int radius = 34, y = r.floor + 42, t = r.a;
        int spokes = new int[]{12, 16}[rng.nextInt(2)];
        int far = 114;
        wrap(90, r.a, radius + 4, t, far, (x, z, u, v) -> {
            for (int dy = -radius - 4; dy <= radius + 4; dy++) {
                double d = Math.hypot(v, dy);
                if (d > radius + 3.5) continue;
                int m = AIR;
                if (d >= radius - 1) {
                    int step = d < radius + 0.5 ? 2 : d < radius + 2 ? 1 : 0;
                    int skin = (int) radius(y + dy);
                    if (u >= t + 2 - step && u <= skin - 1 + step) m = step == 2 ? TRIM : TILE;
                    if (step == 2 && u == t && Math.floorMod((int) Math.round(Math.atan2(dy, v) * radius / 4), 2) == 0) m = LAMP;
                } else {
                    double a = Math.atan2(dy, v), turn = a * spokes / (2 * Math.PI);
                    double off = Math.abs(turn - Math.round(turn)) * 2 * Math.PI * d / spokes;
                    double petalAt = (Math.round(turn - 0.5) + 0.5) * 2 * Math.PI / spokes;
                    double petal = Math.hypot(v - radius * 0.78 * Math.cos(petalAt), dy - radius * 0.78 * Math.sin(petalAt));
                    int face = (int) radius(y + dy) - 2;
                    boolean front = u == face;
                    if (Math.abs(petal - radius * 0.13) < 0.7) { if (front) m = TRIM; }
                    else if (Math.abs(d - radius * 0.56) < 1.0 || Math.abs(d - radius * 0.24) < 1.0) { if (front) m = TILE; if (u == face + 1) m = TRIM; }
                    else if (off < 0.6 && d > radius * 0.1) { if (front) m = d >= radius * 0.64 ? TRIM : WALL; }
                    else if (d <= radius * 0.1 && front) m = COLD;
                }
                blk(x, y + dy, z, m);
            }
        });
    }

    private static final int MURAL_HEIGHT = 56, MURAL_W = 65, MURAL_H = 49;

    /** The carvings, baked by tools/orbit/mural.py: six of {x, y, z, shape}. Null without the mod's resources. */
    private static final int[][][] MURALS = murals();

    private static int[][][] murals() {
        try (var in = StationGen.class.getResourceAsStream("/station/murals.bin")) {
            if (in == null) return null;
            var data = new java.io.DataInputStream(in);
            int[][][] all = new int[6][][];
            for (int i = 0; i < 6; i++) {
                all[i] = new int[data.readInt()][4];
                for (int[] c : all[i])
                    for (int k = 0; k < 4; k++) c[k] = data.readUnsignedByte();
            }
            return all;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // ---- the walk check --------------------------------------------------------------------------------------

    private static boolean solid(byte m) { return m != AIR && m != BEAM && m != LAMP; }

    private boolean stands(int x, int y, int z) {
        return solid(get(x, y - 1, z)) && !solid(get(x, y, z)) && !solid(get(x, y + 1, z));
    }

    /** Flood fill on foot from where players arrive. True if the open deck is reached without a jump. */
    public boolean walkable() { return reached() > DECK; }

    /** The highest footing a walk from the arrival gallery gets to; above DECK means out on the open deck. */
    public int reached() {
        int reach = 30, best = 0;
        int sx = C + arrival[0], sz = C + arrival[1];
        if (!stands(sx, GALLERY + 1, sz)) return 0;
        boolean[] seen = new boolean[W * H * W];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{sx, GALLERY + 1, sz});
        while (!q.isEmpty()) {
            int[] p = q.poll();
            best = Math.max(best, Math.min(p[1], DECK));
            if (p[1] >= DECK + 1 && Math.max(Math.abs(p[0] - C), Math.abs(p[2] - C)) > reach) return DECK + 1;
            if (get(p[0], p[1] - 1, p[2]) == VENT)
                for (Lift l : lifts) {
                    if (l.x + C != p[0] || l.y + 1 != p[1] || l.z + C != p[2]) continue;
                    boolean open = true;
                    for (int y = l.y + 1; y < l.y + l.rise; y++) open &= !solid(get(p[0], y, p[2]));
                    int y = l.y + l.rise - 3;
                    for (int a = -8; open && a <= 8; a++)
                        for (int b = -8; b <= 8; b++) {
                            int x = p[0] + a, z = p[2] + b;
                            if (Math.hypot(a, b) < 5.6 || seen[(x * H + y) * W + z] || !stands(x, y, z)) continue;
                            seen[(x * H + y) * W + z] = true;
                            q.add(new int[]{x, y, z});
                        }
                }
            for (int[] s : SIDES)
                for (int dy = -1; dy <= 1; dy++) {
                    int x = p[0] + s[0], y = p[1] + dy, z = p[2] + s[1];
                    if (x < 1 || z < 1 || y < 1 || x >= W - 1 || z >= W - 1 || y >= H - 2 || seen[(x * H + y) * W + z]) continue;
                    if (dy == 1 && (!isStair(get(x, y - 1, z)) || solid(get(p[0], p[1] + 2, p[2])))) continue;
                    if (dy == -1 && solid(get(x, p[1] + 1, z))) continue;
                    if (stands(x, y, z)) {
                        seen[(x * H + y) * W + z] = true;
                        q.add(new int[]{x, y, z});
                    }
                }
        }
        return best;
    }
}
