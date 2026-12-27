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
    private static final int ARM = 108;
    private static final int[][] RING = {{2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {-1, 2}, {-2, 2}, {-2, 1},
            {-2, 0}, {-2, -1}, {-2, -2}, {-1, -2}, {0, -2}, {1, -2}, {2, -2}, {2, -1}};
    private static final int[][] SIDES = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    public final byte[] grid = new byte[W * H * W];
    /** Where the end crystals stand, on the deck pinnacles: {x, y, z}, x and z from the spire's axis. */
    public final List<int[]> crystals = new ArrayList<>();
    public final List<Hall> halls = new ArrayList<>();
    /** Where a player lands on the gallery, x and z from the axis; they face the door (towards -x). */
    public int[] arrival;

    public record Hall(int y, int height, String kind, int[] landing, int[] entry, List<int[]> walk) {}
    private record Tier(int top, int bottom, int r, int armW) {}
    /** A vent at {x, y, z} throwing a player {@code rise} blocks; a sealed one waits for its floor to be fought. */
    public record Lift(int x, int y, int z, int rise, boolean sealed) {}
    public final List<Lift> lifts = new ArrayList<>();

    private final SplittableRandom rng;
    /** Every vent shaft: {x, z, foot, height}. */
    private final List<int[]> turrets = new ArrayList<>();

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

    private void octagon(int y, int r, int m) {
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++)
                if (Math.abs(x) + Math.abs(z) <= (int) (r * 1.45)) blk(x, y, z, m);
    }

    private int pick(int a, int b) { return a + rng.nextInt(b - a + 1); }

    private double span(double a, double b) { return a + rng.nextDouble() * (b - a); }

    // ---- the outside -----------------------------------------------------------------------------------------

    private void run() {
        ring();
        List<Tier> tiers = spire();
        int pendR = pick(10, 13), pendLen = pick(180, 240);
        double transept = span(0.22, 0.3);
        int broken = rng.nextDouble() < 0.75 ? rng.nextInt(4) : -1;
        for (int side = 0; side < 4; side++)
            turretPendant(side, pendR, DECK - 8, side < 2 ? pendLen : (int) (pendLen * transept), side == broken);
        int flyers = pick(2, 3);
        for (int i = 0; i < flyers; i++) {
            int y = DECK - 42 - i * pick(40, 48);
            flyer(tierAt(tiers, y).r - 1, ARM - pendR + 2, y, y - pick(4, 14), 4 - i, i == 0 ? 4 : 2);
            arms(i == 0 ? 4 : 2, ARM - pendR + 1, ARM, y - 1, y, -1, 1, TRIM);     // the collar it lands on
        }
        receiver();
        windowLights();       // before the halls are carved, so only the outer skin can be lit
        interior(tiers);
        greatWindow(tiers);
        atrium();
        restraints();
        sweep();
    }

    /**
     * Windows still lit, so the outside reads against the dark. Some stretches of a face have power and most do not.
     * Only solid blocks change, so nothing about the walk does. None on the ring's level.
     */
    private void windowLights() {
        double powered = span(0.4, 0.6), share = span(0.35, 0.55);
        int storey = pick(5, 7), bay = pick(3, 4);
        java.util.Map<Integer, Integer> stretches = new java.util.HashMap<>();
        for (int y = TIP + 8; y < DECK - 16; y += storey)
            for (int x = -ARM; x <= ARM; x++)
                for (int z = -ARM; z <= ARM; z++) {
                    if (!wall(x, y, z) || !wall(x, y + 1, z)) continue;
                    for (int d = 0; d < 4; d++) {
                        int dx = SIDES[d][0], dz = SIDES[d][1];
                        if (Math.floorMod(dx == 0 ? x : z, bay) != 0 || !open(x, y, z, dx, dz)) continue;
                        // 0: dark stretch, else the light its windows burn with
                        int light = stretches.computeIfAbsent((y / (storey * 3)) * 4 + d,
                                k -> rng.nextDouble() > powered ? (int) AIR : rng.nextInt(6) == 0 ? (int) COLD : (int) WARM);
                        if (light != AIR && rng.nextDouble() < share) put(x, x, y, y + 1, z, z, light);
                        break;
                    }
                }
    }

    private boolean wall(int x, int y, int z) {
        byte m = at(x, y, z);
        return m == HULL || m == TILE || m == BRICK || m == RECESS;
    }

    /** Open sky for a good way out from this face. */
    private boolean open(int x, int y, int z, int dx, int dz) {
        for (int k = 1; k <= 14; k++)
            if (at(x + dx * k, y, z + dz * k) != AIR && at(x + dx * k, y, z + dz * k) != LAMP) return false;
        return true;
    }

    private static Tier tierAt(List<Tier> tiers, int y) {
        for (Tier t : tiers)
            if (y >= t.bottom && y <= t.top) return t;
        return y > tiers.get(0).top ? tiers.get(0) : tiers.get(tiers.size() - 1);
    }

    /**
     * One run of the ring, shaped in bays: waisted and deep at each node, wide and shallow between, so its
     * underside is a row of pointed arches and from above it is a chain of pointed lenses, open in the middle
     * beyond the arena. A tall pointed rib arches over each node. u runs along the run, v across it.
     */
    private void keel(boolean alongX, int length, int half, int depth, int rib, int bay, int over) {
        final int clear = 80;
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
        int a = pick(62, 74), bays = new int[]{8, 12, 16}[rng.nextInt(3)];
        for (int x = -a; x <= a; x++)
            for (int z = -a; z <= a; z++) {
                double d = Math.hypot(x, z);
                if (d > a) continue;
                put(x, x, DECK - 3, DECK, z, z, HULL);
                if (Math.abs(d % 9) < 1) blk(x, DECK, z, TRIM);
                if (Math.abs(d - a + 1) < 0.75) {
                    // a ring of pointed arches round the arena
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
        for (int k = 0; k < bays * 2; k++) {
            double ang = Math.PI * (k + 0.5) / bays, cos = Math.cos(ang), sin = Math.sin(ang);
            int length = k % 2 == 0 ? 22 : 11;
            for (int d = -2; d <= length; d++) {
                int w = (int) Math.round(Math.PI * a / bays * 0.42 * (1 - Math.pow(Math.max(0, d) / (double) length, 0.8)));
                for (int v = -w; v <= w; v++) {
                    int x = (int) Math.round((a + d) * cos - v * sin), z = (int) Math.round((a + d) * sin + v * cos);
                    put(x, x, DECK - (Math.abs(v) < 2 ? 3 : 1), DECK, z, z, v == 0 || Math.abs(v) == w ? TRIM : TILE);
                }
            }
            int x = (int) Math.round((a + length) * cos), z = (int) Math.round((a + length) * sin);
            for (int d = 1; d <= length / 2; d++) blk(x, DECK + d, z, d < length / 3 ? WALL : ROD);
            for (int d = 4; d <= 4 + length / 2; d++) blk(x, DECK - d, z, d < 4 + length / 3 ? WALL : ROD);
            blk(x, DECK - 2, z, TRIM);
            blk(x, DECK - 3, z, TRIM);
        }
        for (int k = 0; k < bays; k++) {
            double ang = 2 * Math.PI * (k + 0.5) / bays;
            int x = (int) Math.round((a - 4) * Math.cos(ang)), z = (int) Math.round((a - 4) * Math.sin(ang));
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
        octagon(DECK + 1, 9, BRICK);
        octagon(DECK + 2, 7, BRICK);
        octagon(DECK + 2, 4, RECESS);
    }

    private void pinnacle(int u, int v, int top, int length, int r) {
        int shaft = (int) (length * 0.55);
        for (int y = top - length; y <= top; y++) {
            int d = top - y;
            int rr = d < shaft ? r : Math.max(0, (int) Math.round(r * (1 - (double) (d - shaft) / (length - shaft))));
            four(u - rr, u + rr, y, y, v - rr, v + rr, TILE);
            four(u - rr, u + rr, y, y, -v - rr, -v + rr, TILE);
        }
        for (int d : new int[]{2, shaft}) {
            int rr = r + 1;
            four(u - rr, u + rr, top - d, top - d, v - rr, v + rr, TRIM);
            four(u - rr, u + rr, top - d, top - d, -v - rr, -v + rr, TRIM);
        }
    }

    private void lancet(int face, int v, int yTop, int yBot, int half, int depth, boolean pierce, boolean lit) {
        int point = half * 2 + 1;
        for (int y = yBot - 1; y <= yTop + 1; y++) {
            int k = y - yBot;
            int w = k >= point ? half : Math.floorDiv((int) Math.floor(k * (half + 0.5)), point);
            int frame = k >= point ? half + 1 : w + 1;
            if (w >= 0 && k >= 0 && y <= yTop) {
                four(face - depth + 1, face, y, y, v - w, v + w, AIR);
                if (!pierce) four(face - depth, face - depth, y, y, v - w, v + w, RECESS);
            }
            for (int s = -1; s <= 1; s += 2) {
                int vv = v + s * Math.min(frame, half + 1);
                four(face + 1, face + 1, y, y, vv, vv, TRIM);
            }
        }
        if (half >= 2) {
            four(face - 1, face - 1, yBot + 2, yTop, v, v, TRIM);
            for (int k = 0; k < half; k++)
                for (int s = -1; s <= 1; s += 2) four(face - 1, face - 1, yTop - k, yTop - k, v + s * k, v + s * k, TRIM);
        }
        if (lit) four(face - depth + 1, face - depth + 1, yTop - 2, yTop - 2, v, v, WARM);
    }

    private void rose(int face, int y, int radius, int spokes, double phase) {
        for (int dv = -radius - 2; dv <= radius + 2; dv++)
            for (int dy = -radius - 2; dy <= radius + 2; dy++) {
                double d = Math.hypot(dv, dy);
                if (d > radius + 2.3) continue;
                double a = Math.atan2(dy, dv) + phase;
                double turn = a * spokes / (2 * Math.PI);
                boolean spoke = Math.abs(turn - Math.floor(turn) - 0.5)
                        > 0.5 - 0.42 * spokes / (2 * Math.PI * Math.max(d, 1));
                boolean rim = radius <= d || Math.abs(d - radius * 0.55) < 0.8 || d < radius * 0.18 + 0.8;
                four(face - 3, face, y + dy, y + dy, dv, dv, AIR);
                if (d >= radius) four(face - 3, face + (d < radius + 1.3 ? 2 : 1), y + dy, y + dy, dv, dv,
                        d < radius + 1.3 ? TRIM : TILE);
                else if (rim || spoke) four(face - 1, face, y + dy, y + dy, dv, dv, TRIM);
            }
    }

    private List<Tier> spire() {
        int n = pick(4, 6), r0 = pick(44, 52), lancets = pick(1, 3), pierceFrom = pick(1, 3);
        int course = rng.nextBoolean() ? 9 : pick(10, 17), blade = pick(90, 120);
        double shrink = span(0.66, 0.9), taper = span(0.45, 0.68), armFrac = span(0.34, 0.46);
        double finDrop = span(0.12, 0.34), lit = span(0, 0.18), pinLen = span(0.45, 0.95);
        int yTop = DECK - 9, total = yTop - TIP - blade;
        double sum = 0;
        for (int i = 0; i < n; i++) sum += Math.pow(shrink, i);
        List<Tier> tiers = new ArrayList<>();
        int y = yTop;
        for (int i = 0; i < n; i++) {
            int h = Math.max(14, (int) (Math.pow(shrink, i) / sum * total));
            int r = Math.max(7, (int) Math.round(r0 * (1 - (double) i / n * taper)));
            int armW = Math.max(2, (int) Math.round(r * armFrac));
            int y0 = y - h;
            tiers.add(new Tier(y, y0, r, armW));
            int core = Math.max(4, (int) (r * 0.52));
            for (int yy = y0; yy <= y; yy++) octagon(yy, core, TILE);
            for (int k = 2; k < core - 1; k += 3) {
                int u = k + (int) (core * 0.45) - 1, v = (int) (core * 1.45) - u, drop = pick(2, 8);
                for (int sx = -1; sx <= 1; sx += 2)
                    for (int sz = -1; sz <= 1; sz += 2)
                        put(sx * u, sx * u, y0 - drop / 2, y - 8 - drop, sz * (v + 1), sz * (v + 1), BRICK);
            }
            four(0, r - 3, y0, y, -armW, armW, TILE);
            blades(r, armW, y0, y, h, finDrop);
            int diag = (int) (core * 0.72) + 1;
            for (int s = -1; s <= 1; s += 2)
                for (int t = -1; t <= 1; t += 2) put(s * diag - 1, s * diag + 1, y0 - 3, y - 2, t * diag - 1, t * diag + 1, TRIM);
            int count = armW >= 7 ? lancets : 1;
            int half = Math.min(4, Math.max(1, (2 * armW - 2) / (count * 2 + 1) / 2 + (count == 1 ? 1 : 0)));
            double width = 2.0 * armW / count;
            for (int k = 0; k < count; k++) {
                int v = (int) Math.round(-armW + width * (k + 0.5));
                if (h > 26) lancet(r - 1, v, y - 7, y0 + h / 4, half, 4, i >= pierceFrom, rng.nextDouble() < lit);
            }
            for (int yy = y - 12; yy > y0 + 6; yy -= course) {
                four(r - 3, r, yy, yy, armW - 1, armW, TRIM);
                four(r - 3, r, yy, yy, -armW, -armW + 1, TRIM);
            }
            for (int k = 0; k < 3; k++) {
                int out = k == 1 ? 2 : 1;
                four(0, r + out, y - k, y - k, -armW - out, armW + out, k == 1 ? TRIM : BRICK);
            }
            for (int k = 0; k < armW + 3; k++)
                for (int s = -1; s <= 1; s += 2) {
                    int vv = s * (armW + 1 - k);
                    four(r, r + 1, y - 3 - (int) (k * 1.6) - 1, y - 3 - (int) (k * 1.6), vv, vv, TRIM);
                }
            if (i > 0) pinnacle(r - 1, armW + 2, y - 3, (int) (h * pinLen), r > 14 ? 1 : 0);
            y = y0;
        }
        wheels(tiers);
        tail(tiers.get(n - 1), span(0.4, 0.6));
        return tiers;
    }

    // ---- the carving ------------------------------------------------------------------------------------------

    /** A block on one face of the spire: u out from the axis, v along the face (to the viewer's left). */
    private void face(int side, int u, int y, int v, int m) {
        blk(u * SIDES[side][0] - v * SIDES[side][1], y, u * SIDES[side][1] + v * SIDES[side][0], m);
    }

    private static final int[] FLUTE = {4, 1, 3, 2, 1, 4, 2, 1, 3, 2};

    /** Layers: hanging fluted blades of many depths, longest in the middle, under stacked chevrons. */
    private void blades(int r, int armW, int y0, int y, int h, double finDrop) {
        int[] drop = new int[armW + 1], tip = new int[armW + 1];
        for (int v = 0; v <= armW; v++) {
            double edge = (double) v / armW;
            drop[v] = (int) ((1 - Math.pow(edge, 1.5)) * h * finDrop) + rng.nextInt(4);
            tip[v] = 2 + rng.nextInt(6);
        }
        int crown = y - 14;
        for (int side = 0; side < 4; side++) {
            int in = (side + 2) % 4;
            for (int v = -armW; v <= armW; v++) {
                int w = Math.abs(v), depth = FLUTE[w % FLUTE.length], foot = y0 - drop[w], base = r - 3;
                for (int yy = foot; yy < crown + w / 2; yy++) {
                    for (int k = 0; k < depth; k++) face(side, base + k, yy, v, TRIM);
                    boolean band = Math.floorMod(yy + w * 3, 11) == 0;
                    face(side, base + depth, yy, v, band ? SLAB_HIGH : w % 2 == 1 ? WALL : TILE);
                }
                face(side, base + depth, foot - 1, v, UNDER_E + in);
                for (int k = 0; k < depth; k++) face(side, base + k, foot - 1, v, TILE);
                for (int k = 0; k < tip[w]; k++)
                    face(side, base + depth, foot - 2 - k, v, k < tip[w] / 3 ? TILE : k < tip[w] - 1 ? WALL : ROD);
            }
            for (int n = 0; n < 4; n++)
                for (int v = -armW - 1 + n; v <= armW + 1 - n; v++) {
                    int yy = crown + n * 3 + Math.abs(v) / 2, u = r + n;
                    int toward = v > 0 ? (side + 1) % 4 : (side + 3) % 4;
                    for (int k = r - 3; k < u; k++) face(side, k, yy, v, RECESS);
                    face(side, u, yy, v, v % 2 == 0 ? SLAB_LOW : TRIM);
                    face(side, u, yy + 1, v, STAIR_E + toward);
                    face(side, u, yy - 1, v, UNDER_E + toward);
                }
            // the flanks of each arm: ribs and hanging points, so no face is left flat
            for (int u = (int) (r * 0.5); u < r - 3; u += 3)
                for (int s = -1; s <= 1; s += 2) {
                    int v = s * (armW + 1), foot = y0 - rng.nextInt(7), low = (int) (r * 0.5);
                    for (int yy = foot; yy < crown - (u - low) % 9; yy++)
                        face(side, u, yy, v, Math.floorMod(yy + u, 13) == 0 ? TILE : WALL);
                    face(side, u, crown - (u - low) % 9, v, UNDER_E + (s > 0 ? (side + 3) % 4 : (side + 1) % 4));
                    face(side, u, foot - 1, v, ROD);
                }
            // unseen lamps, so the carving casts its own shade
            for (int yy = y - 4; yy > y0; yy -= 13) {
                face(side, r + 7, yy, armW + 4, LAMP);
                face(side, r + 9, yy - 6, -armW - 2, LAMP);
            }
        }
    }

    /** South: the spire's short side turret is there, so nothing long hangs in front of the wheel. */
    private static final int GREAT = 1;
    private int greatY, greatR, greatFace;

    /**
     * The one great wheel, on the face the gallery looks out from: visible from far off, and from the floors
     * inside. It stands just under the story naves, so that several ordinary floors open onto it.
     */
    private void greatWindow(List<Tier> tiers) {
        int sill = DECK - 3 * MURAL_HEIGHT - 7, y = sill - 30;
        Tier t = tierAt(tiers, y);
        int radius = Math.max(20, Math.min(30, t.r - 12));
        y = sill - radius;
        t = tierAt(tiers, y);
        int out = t.r + 6;
        int spokes = new int[]{12, 16}[rng.nextInt(2)], petals = spokes;
        greatY = y;
        greatR = radius;
        greatFace = t.r;
        for (int v = -radius - 4; v <= radius + 4; v++)
            for (int dy = -radius - 4; dy <= radius + 4; dy++) {
                double d = Math.hypot(v, dy);
                if (d > radius + 3.5) continue;
                for (int u = t.r - 4; u <= out + 8; u++) face(GREAT, u, y + dy, v, AIR);
                if (d >= radius - 1) {                                  // the rim, stepped in three
                    int step = d < radius + 0.5 ? 2 : d < radius + 2 ? 1 : 0;
                    for (int u = t.r - 4; u <= out - 2 + step; u++) face(GREAT, u, y + dy, v, step == 2 ? TRIM : TILE);
                    continue;
                }
                double a = Math.atan2(dy, v), turn = a * spokes / (2 * Math.PI);
                double off = Math.abs(turn - Math.round(turn)) * 2 * Math.PI * d / spokes;
                double petalAt = (Math.round(a * petals / (2 * Math.PI) - 0.5) + 0.5) * 2 * Math.PI / petals;
                double petal = Math.hypot(v - radius * 0.78 * Math.cos(petalAt), dy - radius * 0.78 * Math.sin(petalAt));
                if (Math.abs(petal - radius * 0.13) < 0.7) face(GREAT, out - 3, y + dy, v, TRIM);
                else if (Math.abs(d - radius * 0.56) < 1.0 || Math.abs(d - radius * 0.24) < 1.0) {
                    face(GREAT, out - 2, y + dy, v, TRIM);
                    face(GREAT, out - 3, y + dy, v, TILE);
                } else if (off < 0.6 && d > radius * 0.24 && d < radius * 0.64) face(GREAT, out - 3, y + dy, v, WALL);
                else if (Math.abs(off - 1.6) < 0.5 && d > radius * 0.3 && d < radius * 0.56) face(GREAT, out - 4, y + dy, v, BARS);
                else if (off < 0.6 && d >= radius * 0.64) face(GREAT, out - 3, y + dy, v, TRIM);   // out to the rim
                else if (d < radius * 0.1) face(GREAT, out - 2, y + dy, v, COLD);
                else if (d < radius * 0.24 && off < 0.9) face(GREAT, out - 3, y + dy, v, TRIM);
            }
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k + Math.PI / 8;
            face(GREAT, out + 4, y + (int) (radius * 0.7 * Math.sin(a)), (int) (radius * 0.7 * Math.cos(a)), LAMP);
        }
    }

    /**
     * The void behind the wheel: a half dome through every floor it crosses. A floor that reaches into it keeps
     * its walk as a bridge and ends elsewhere in a railed balcony, so each one looks out through the wheel.
     */
    private void atrium() {
        int near = 12, far = greatFace - 5;
        Set<Integer> bridge = new HashSet<>(), paths = new HashSet<>();
        for (Hall h : halls) {
            List<int[]> way = new ArrayList<>(h.walk);
            way.add(h.landing);
            way.add(h.entry);
            if (h.walk.isEmpty())           // no clean route was found: bridge by way of the axis
                for (int[] end : new int[][]{h.landing, h.entry})
                    for (int k = 0; k <= 64; k++) way.add(new int[]{end[0] * k / 64, end[1] * k / 64});
            for (int[] p : way)
                for (int a = -1; a <= 1; a++)
                    for (int b = -1; b <= 1; b++) paths.add((h.y * N) + cell(p[0] + a, p[1] + b));
            for (int[] p : way)
                for (int a = -2; a <= 2; a++)
                    for (int b = -2; b <= 2; b++) bridge.add((h.y * N) + cell(p[0] + a, p[1] + b));
        }
        for (int y = greatY - greatR; y <= greatY + greatR; y++) {
            Hall floor = null;
            for (Hall h : halls) if (h.y == y) floor = h;
            for (int u = near; u <= far + 1; u++) {
                double back = Math.max(0, (far - u) / (double) (far - near));       // 1 deepest into the spire
                double r = (greatR + 1) * Math.sqrt(1 - 0.6 * back * back);
                for (int v = -greatR - 2; v <= greatR + 2; v++) {
                    double d = Math.hypot(v, y - greatY);
                    if (d > r + 2) continue;
                    int x = u * SIDES[GREAT][0] - v * SIDES[GREAT][1], z = u * SIDES[GREAT][1] + v * SIDES[GREAT][0];
                    if (Math.abs(x) > M || Math.abs(z) > M || nearStair(x, y, z)) continue;
                    boolean walked = floor != null && bridge.contains(floor.y * N + cell(x, z)) || inBridgeAir(bridge, x, y, z);
                    if (!walked && (d > r || u == near && y > greatY + greatR - 6)) {          // the lining, ribbed
                        if (at(x, y, z) == AIR || d > r) blk(x, y, z, u % 6 == 0 ? TRIM : d > r + 1 ? RECESS : TILE);
                        continue;
                    }
                    if (floor != null && bridge.contains(floor.y * N + cell(x, z))) {
                        if (!isStair(at(x, y, z)) && at(x, y, z) != RUNNER) blk(x, y, z, TILE);
                        continue;
                    }
                    if (inBridgeAir(bridge, x, y, z)) { if (!isStair(at(x, y, z))) blk(x, y, z, AIR); continue; }
                    blk(x, y, z, AIR);
                }
            }
        }
        railings(paths);
        windowWorks();
    }

    private boolean inBridgeAir(Set<Integer> bridge, int x, int y, int z) {
        for (Hall h : halls) if (y > h.y && y <= h.y + 4 && bridge.contains(h.y * N + cell(x, z))) return true;
        return false;
    }

    /** A balustrade with a lantern every few posts, wherever a floor now ends over the drop. */
    private void railings(Set<Integer> paths) {
        for (Hall h : halls) {
            if (h.y < greatY - greatR - 4 || h.y > greatY + greatR) continue;
            for (int x = -M; x <= M; x++)
                for (int z = -M; z <= M; z++) {
                    if (!real(at(x, h.y, z)) || at(x, h.y + 1, z) != AIR || nearStair(x, h.y, z) || paths.contains(h.y * N + cell(x, z))) continue;
                    boolean edge = false;
                    for (int[] s : SIDES)
                        edge |= !real(at(x + s[0], h.y, z + s[1])) && !real(at(x + s[0], h.y - 1, z + s[1]))
                                && !real(at(x + s[0], h.y - 4, z + s[1]));
                    if (!edge) continue;
                    blk(x, h.y + 1, z, WALL);
                    if (Math.floorMod(x + z, 7) == 0) {
                        blk(x, h.y + 2, z, WALL);
                        blk(x, h.y + 3, z, LANTERN_UP);
                    }
                }
        }
    }

    /**
     * The works that once turned the wheel: a ring of great gears just inside its rim, and on each side a column
     * of riveted iron standing on a girder, all against the atrium's lining so that nothing hangs free.
     */
    private void windowWorks() {
        int u = greatFace - 6;
        int teeth = 10 + rng.nextInt(5);
        for (int k = 0; k < teeth; k++) {
            double a = 2 * Math.PI * (k + 0.5) / teeth;
            int v = (int) Math.round((greatR - 1) * Math.cos(a)), dy = (int) Math.round((greatR - 1) * Math.sin(a));
            face(GREAT, u, greatY + dy, v, COG);
            face(GREAT, u + 1, greatY + dy, v, TRIM);
        }
        for (int side = -1; side <= 1; side += 2) {
            int v = side * (greatR - 4), foot = greatY - greatR / 2, tall = 8 + rng.nextInt(9);
            for (int k = 2; k >= 0; k--) face(GREAT, u - k, foot - 1, v, GIRDER);
            for (int y = foot; y < foot + tall; y++) {
                face(GREAT, u - 1, y, v, TANK);
                face(GREAT, u - 1, y, v - side, TANK);
            }
            for (int w = 0; w <= 5; w++) face(GREAT, u - 2, foot + tall, v + side * w, GIRDER);
        }
    }

    /** Within a stair turret that serves this height: left exactly as it was built. */
    private boolean nearStair(int x, int y, int z) {
        for (int[] t : turrets)
            if (y >= t[2] && y <= t[2] + t[3] + 4 && Math.abs(x - t[0]) <= 3 && Math.abs(z - t[1]) <= 3) return true;
        return false;
    }

    /** The wheel windows sit just below the short turrets, so they are not hidden. */
    private void wheels(List<Tier> tiers) {
        int mid = DECK - 8 - pick(30, 44) - 24;
        Tier t = tierAt(tiers, mid);
        int radius = Math.max(9, Math.min(t.armW, 13)), core = Math.max(4, t.r - 6);
        for (int dv = -radius - 4; dv <= radius + 4; dv++)
            for (int dy = -radius - 4; dy <= radius + 4; dy++) {
                double d = Math.hypot(dv, dy);
                if (d > radius + 3.5) continue;
                four(t.r - 1, t.r + 7, mid + dy, mid + dy, dv, dv, AIR);
                four(core, t.r - 1, mid + dy, mid + dy, dv, dv, d < radius ? RECESS : TILE);
            }
        rose(t.r + 1, mid, radius, new int[]{8, 10, 12, 16}[rng.nextInt(4)], span(0, 0.4));
        four(t.r - 1, t.r - 1, mid, mid, 0, 0, COLD);
    }

    private void tail(Tier last, double shortBlade) {
        int base = last.bottom + 2, r = last.r;
        for (int pass = 0; pass < 2; pass++) {
            int sides = pass == 0 ? 2 : 4;
            int start = pass == 0 ? TIP : TIP + (int) ((base - TIP) * shortBlade);
            for (int yy = start; yy < base; yy++) {
                double f = (double) (yy - TIP) / (base - TIP), g = (double) (yy - start) / (base - start);
                int inner = 3 + (int) (2 * (1 - f));
                int out = inner + 1 + (int) ((r - 4) * Math.pow(g, 0.8));
                int thick = Math.max(0, (int) Math.round((out - inner) * 0.3));
                arms(sides, inner, out, yy, yy, -thick, thick, TILE);
                for (int k = 0, v = -thick; v <= thick; k++, v += 2)
                    if (g > 0.07 * (Math.abs(v) + k % 2)) arms(sides, inner, out + 1 - Math.abs(v) / 2, yy, yy, v, v, BRICK);
                if (g > 0.12) arms(sides, out, out + 1, yy, yy, 0, 0, TRIM);
                if ((base - yy) % 19 < 2 && f > 0.2) arms(sides, 0, inner, yy, yy, 0, 0, TRIM);
            }
        }
        put(-3, 3, GALLERY + 1, base - 1, -3, 3, TRIM);
    }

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
        octagon(y - 1, r - 2, BRICK);
        octagon(y, r, HULL);
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                int ax = Math.abs(x), az = Math.abs(z), oct = (int) (r * 1.45);
                if (ax + az <= oct && (Math.max(ax, az) == r || ax + az >= oct - 1)) blk(x, y + 1, z, TRIM);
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

    /**
     * A vent and the open shaft above it, up through the floor at y+h. The vent stands on an inlaid dais between
     * four needles; where it comes out, four blades curl back from the mouth and leave the four ways off open.
     */
    private void shaft(int cx, int cz, int y, int h) {
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                double r = Math.hypot(x, z);
                if (r <= 4.2) {
                    blk(cx + x, y, cz + z, r > 3.3 || Math.abs(r - 1.8) < 0.45 ? TRIM : RECESS);
                    if (r <= 2.6) put(cx + x, cx + x, y + 1, y + h + 5, cz + z, cz + z, AIR);
                    else if (r <= 3.6) for (int u = y + h - 1; u <= y + h; u++) blk(cx + x, u, cz + z, TRIM);
                }
            }
        blk(cx, y, cz, VENT);
        if (y + h == DECK) flower(cx, cz);
        for (int a = -3; a <= 3; a += 6)
            for (int b = -3; b <= 3; b += 6) {
                for (int u = 1; u <= 3; u++) blk(cx + a, y + u, cz + b, u < 3 ? WALL : ROD);
                int sx = a / 3, sz = b / 3;
                // a blade: up from the mouth's rim, curling outward
                int[][] curve = {{3, 1}, {3, 2}, {3, 3}, {3, 4}, {4, 4}, {4, 5}, {4, 6}, {5, 6}, {5, 7}};
                for (int[] c : curve) {
                    int out = c[0] - 1;
                    blk(cx + sx * out, y + h + c[1], cz + sz * out, TRIM);
                    if (c[1] < 4) {
                        blk(cx + sx * (out + 1), y + h + c[1], cz + sz * out, TILE);
                        blk(cx + sx * out, y + h + c[1], cz + sz * (out + 1), TILE);
                    }
                }
                blk(cx + sx * 4, y + h + 8, cz + sz * 4, ROD);
            }
    }

    /** The last vent comes out through an open flower: eight tall ribs curling back, the four ways off between. */
    private void flower(int cx, int cz) {
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 8 + k * Math.PI / 4;
            int height = k % 2 == 0 ? 15 : 11;
            int x = (int) Math.round(3.6 * Math.cos(a)), y = DECK, z = (int) Math.round(3.6 * Math.sin(a));
            blk(cx + x, y, cz + z, TRIM);
            for (int i = 1; i <= 52; i++) {
                // up and out, then the tip curls over and hangs
                double t = Math.min(1, i / 40.0), curl = Math.max(0, i - 40) / 12.0;
                double r = 3.6 + 7 * t * t + 2.5 * curl, up = height * t * (1.7 - 0.7 * t) - 4 * curl * curl;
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
    }

    /** The first lift: up a broad round chimney, lancets looking down at the Earth and lanterns on its ribs. */
    private void chimney(int y0, int h) {
        for (int x = -9; x <= 9; x++)
            for (int z = -9; z <= 9; z++) {
                double r = Math.hypot(x, z), angle = (Math.atan2(z, x) + 2 * Math.PI) % (2 * Math.PI);
                if (r > 8.8) continue;
                if (r > 7.5) {
                    double bay = angle * 12 / (2 * Math.PI), off = Math.abs(bay - Math.floor(bay) - 0.5);
                    for (int y = y0 + 1; y < y0 + h; y++) {
                        int k = Math.floorMod(y - y0, 14);
                        boolean light = y > y0 + 6 && off < 0.3 && k >= 2 && k <= 11 - (int) (off * 12);
                        blk(x, y, z, light ? BARS : off > 0.38 || k == 0 ? TRIM : BRICK);
                    }
                    if (Math.min(angle, 2 * Math.PI - angle) < 0.4) put(x, x, y0 + 1, y0 + 4, z, z, AIR);
                    continue;
                }
                put(x, x, y0 + 1, y0 + h - 1, z, z, AIR);
            }
        for (int y = y0 + 10; y < y0 + h - 3; y += 9)
            for (int k = 0; k < 4; k++) {
                double a = Math.PI / 4 + k * Math.PI / 2;
                int x = (int) Math.round(6.6 * Math.cos(a)), z = (int) Math.round(6.6 * Math.sin(a));
                blk(x, y, z, TRIM);
                blk(x + Integer.signum(x), y, z, TRIM);
                blk(x, y, z + Integer.signum(z), TRIM);
                blk(x, y - 1, z, LANTERN);
            }
        shaft(0, 0, y0, h);
    }

    /** Interior half-sizes that fit every height of a hall: {octagon, arm end, arm width}. */
    private static int[] footprint(List<Tier> tiers, int y0, int y1) {
        int core = 99, reach = 99, width = 99;
        for (int y = y0; y <= y1; y += 2) {
            Tier t = tierAt(tiers, y);
            core = Math.min(core, Math.max(4, (int) (t.r * 0.52)) - 2);
            reach = Math.min(reach, t.r - 8);
            width = Math.min(width, t.armW - 4);
        }
        return new int[]{core, Math.max(reach, core), Math.max(width, 2)};
    }

    private static final int M = 72, N = 2 * M + 1;

    private static int cell(int x, int z) { return (x + M) * N + z + M; }

    private static boolean has(boolean[] mask, int x, int z) {
        return Math.abs(x) <= M && Math.abs(z) <= M && mask[cell(x, z)];
    }

    private static final String[] KINDS = {"gates", "benches", "berths", "luggage", "colonnade", "registry",
            "seedhouse", "chapel", "gallery", "fallen", "map"};

    private void interior(List<Tier> tiers) {
        // halls only inside the tiers: below them the spire is blades, and the stair climbs the needle alone
        int first = GALLERY + 4;
        while (first < tiers.get(tiers.size() - 1).bottom + 2 || footprint(tiers, first, first + 12)[0] < 7
                || footprint(tiers, first, first + 24)[1] < 11) first += 4;
        List<Integer> levels = new ArrayList<>(List.of(first));
        int ordinary = DECK - 3 * MURAL_HEIGHT;
        while (levels.get(levels.size() - 1) < ordinary) {
            int left = ordinary - levels.get(levels.size() - 1);
            List<Integer> fits = new ArrayList<>();
            for (int h : new int[]{24, 32, 40}) {
                int rest = left - h;
                boolean ok = rest == 0 || rest == 24 || rest == 32 || rest == 40 || rest >= 48;
                // tall halls are rare
                if (ok && (h < 40 || rng.nextInt(3) == 0)) fits.add(h);
            }
            levels.add(levels.get(levels.size() - 1) + (fits.isEmpty() ? left : fits.get(rng.nextInt(fits.size()))));
        }
        int firstMural = levels.size() - 1;
        for (int k = 1; k <= 3; k++) levels.add(ordinary + k * MURAL_HEIGHT);

        int neck = first - GALLERY;
        chimney(GALLERY, neck);
        lifts.add(new Lift(0, GALLERY, 0, neck + 4, false));
        turrets.add(new int[]{0, 0, GALLERY, neck});

        // deal the hall kinds like cards, so none comes round again until all have been seen
        List<String> deal = new ArrayList<>();
        int prev = -1;
        int[] here = {0, 0}, prevTurret = null;
        for (int i = 0; i + 1 < levels.size(); i++) {
            int y = levels.get(i), h = levels.get(i + 1) - y;
            int[] f = footprint(tiers, y, y + h - 2);
            int core = f[0], reach = f[1], width = f[2];
            boolean[] mask = new boolean[N * N];
            for (int x = -M; x <= M; x++)
                for (int z = -M; z <= M; z++) {
                    int ax = Math.abs(x), az = Math.abs(z);
                    // a round crossing, four limbs each ending in a pointed apse, round chapels between them
                    boolean limb = az <= width && ax <= apse(reach, width, az) || ax <= width && az <= apse(reach, width, ax);
                    double chapel = Math.hypot(ax - core * 0.68, az - core * 0.68);
                    mask[cell(x, z)] = Math.hypot(ax, az) <= core + 1 || limb || chapel <= core * 0.36;
                }
            int d = Math.max(reach, core) - 3;
            if (i == 0) d = Math.max(d, 16);        // clear of the well's balustrade
            List<Integer> spots = new ArrayList<>();
            for (int s = 0; s < 4; s++)
                if (Math.max(Math.abs(SIDES[s][0] * d - here[0]), Math.abs(SIDES[s][1] * d - here[1])) >= 8) spots.add(s);
            int side = spots.isEmpty() ? (prev + 2) % 4 : spots.get(rng.nextInt(spots.size()));
            int cx = SIDES[side][0] * d, cz = SIDES[side][1] * d;
            boolean mural = i >= firstMural;
            if (mural || i == firstMural - 1) {
                // the stairs of the mural halls stand at the two ends of the nave
                side = here[1] > 0 ? 3 : 1;
                cx = 0;
                cz = SIDES[side][1] * (mural ? 29 : Math.min(d, 29));
                if (Math.abs(cz - here[1]) < 8) cz = SIDES[side = (side + 2) % 4][1] * 29;
            }
            // the great window takes the south side: below the naves no stair stands between a floor and its wheel
            if (!mural && side == 1 && y + h > DECK - 3 * MURAL_HEIGHT - 75) {
                side = 3;
                cx = 0;
                int near = Math.min(d, 29), far = near > 20 ? near - 12 : near + 12;
                cz = Math.abs(here[0]) < 8 && Math.abs(-near - here[1]) < 8 ? -far : -near;
            }
            int[] next = {cx, cz, y, h};
            if (mural) {
                for (int x = -M; x <= M; x++)
                    for (int z = -M; z <= M; z++)
                        mask[cell(x, z)] = Math.abs(x) <= 14 && Math.abs(z) <= apse(46, 14, Math.abs(x));
                for (int x = -18; x <= 18; x++) {
                    int end = Math.abs(x) <= 14 ? (int) apse(46, 14, Math.abs(x)) + 2 : 36;
                    put(x, x, y, y + h - 1, -end, end, BRICK);
                }
            }

            for (int[] t : new int[][]{here, {cx, cz}})
                for (int x = t[0] - 4; x <= t[0] + 4; x++)
                    for (int z = t[1] - 4; z <= t[1] + 4; z++) mask[cell(x, z)] = true;

            // a floor and accent of its own for each hall
            int floorBlock = new int[]{HULL, HULL, TILE, BRICK}[rng.nextInt(4)];
            for (int x = -M; x <= M; x++)
                for (int z = -M; z <= M; z++) {
                    if (!mask[cell(x, z)]) continue;
                    put(x, x, y + 1, y + h - 2, z, z, AIR);
                    byte m = at(x, y, z);
                    if (!isStair(m) && m != RUNNER) blk(x, y, z, floorBlock);
                }
            if (i == 0) chimney(GALLERY, neck);
            else shaft(prevTurret[0], prevTurret[1], prevTurret[2], prevTurret[3]);

            if (deal.isEmpty()) {
                deal.addAll(Arrays.asList(KINDS));
                for (int k = deal.size() - 1; k > 0; k--) Collections.swap(deal, k, rng.nextInt(k + 1));
            }
            String kind = deal.remove(deal.size() - 1);
            if (mural) {
                deal.add(kind);
                kind = "mural";
            } else windows(y, h, reach, width, kind.equals("gallery"));
            put(cx - 3, cx + 3, y - 1, y - 1, cz - 3, cz + 3, HULL);
            // the murals are for reading: their floors are calm, and their vents already blowing
            shaft(cx, cz, y, h);
            lifts.add(new Lift(cx, y, cz, h + 4, !mural));
            turrets.add(new int[]{cx, cz, y, h});
            int[] landing = beside(here, new int[]{cx, cz}), entry = beside(new int[]{cx, cz}, here);

            Set<Integer> walls = new HashSet<>();
            for (int[] t : new int[][]{{cx, cz}, here})
                for (int x = t[0] - 2; x <= t[0] + 2; x++)
                    for (int z = t[1] - 2; z <= t[1] + 2; z++) walls.add(cell(x, z));
            walls.remove(cell(entry[0], entry[1]));
            walls.remove(cell(landing[0], landing[1]));
            List<int[]> walk = route(mask, landing, entry, walls);
            Set<Integer> keep = new HashSet<>(walls);
            List<int[]> around = new ArrayList<>(walk);
            around.add(landing);
            around.add(entry);
            for (int[] p : around)
                for (int a = -1; a <= 1; a++)
                    for (int b = -1; b <= 1; b++) keep.add(cell(p[0] + a, p[1] + b));
            for (int[] p : walk)
                if (at(p[0], y, p[1]) == floorBlock) blk(p[0], y, p[1], RUNNER);

            if (mural) muralHall(y, h, i - firstMural, keep, new int[][]{{cx, cz}, here});
            else {
                vault(y, h, mask, keep, new int[][]{{cx, cz}, here}, (byte) floorBlock);
                furnish(kind, y, h, mask, keep);
            }
            // again: nothing of the hall may stand in either shaft
            if (i == 0) chimney(GALLERY, neck);
            else shaft(prevTurret[0], prevTurret[1], prevTurret[2], prevTurret[3]);
            shaft(cx, cz, y, h);
            halls.add(new Hall(y, h, kind, landing, entry, walk));
            prev = side;
            here = new int[]{cx, cz};
            prevTurret = next;
        }
        shaft(prevTurret[0], prevTurret[1], prevTurret[2], prevTurret[3]);
    }

    /** The cell four out from a shaft, on the side that faces the other. */
    private static int[] beside(int[] from, int[] toward) {
        int dx = toward[0] - from[0], dz = toward[1] - from[1];
        if (dx == 0 && dz == 0) return new int[]{from[0] + 4, from[1]};
        return Math.abs(dx) >= Math.abs(dz) ? new int[]{from[0] + 4 * Integer.signum(dx), from[1]}
                : new int[]{from[0], from[1] + 4 * Integer.signum(dz)};
    }


    /** How far a limb reaches at v off its middle: a pointed arch in plan. */
    private static double apse(int reach, int width, int v) {
        return reach - width + width * (1 - Math.pow(v / (width + 0.5), 1.7));
    }

    private static List<int[]> route(boolean[] mask, int[] a, int[] b, Set<Integer> blocked) {
        int[] prev = new int[N * N];
        Arrays.fill(prev, -1);
        int from = cell(a[0], a[1]), to = cell(b[0], b[1]);
        prev[from] = from;
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(a);
        while (!q.isEmpty()) {
            int[] p = q.poll();
            if (cell(p[0], p[1]) == to) break;
            for (int[] s : SIDES) {
                int x = p[0] + s[0], z = p[1] + s[1];
                if (!has(mask, x, z) || prev[cell(x, z)] >= 0 || blocked.contains(cell(x, z))) continue;
                prev[cell(x, z)] = cell(p[0], p[1]);
                q.add(new int[]{x, z});
            }
        }
        List<int[]> path = new ArrayList<>();
        if (prev[to] < 0) return path;
        for (int n = to; n != from; n = prev[n]) path.add(new int[]{n / N - M, n % N - M});
        path.add(a);
        return path;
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

    /**
     * A nave with a story carved into each long wall, read upward: the earlier scene on the west wall, the next
     * facing it. Nothing else stands in the way of them.
     */
    private void muralHall(int y, int h, int pair, Set<Integer> keep, int[][] stairs) {
        int top = y + h - 2, spring = top - 6;
        for (int x = -14; x <= 14; x++)
            for (int z = -46; z <= 46; z++) {
                if (inStair(stairs, x, z) || Math.abs(z) > apse(46, 14, Math.abs(x))) continue;
                boolean rib = Math.floorMod(z, 11) == 0;
                int soffit = spring + (int) Math.round(6 * Math.pow(1 - Math.abs(x) / 15.0, 0.55)) - (rib ? 2 : 0);
                for (int yy = soffit; yy <= top; yy++) blk(x, yy, z, yy > soffit ? RECESS : rib ? TRIM : TILE);
                if (at(x, y, z) != RUNNER && !isStair(at(x, y, z)))
                    blk(x, y, z, Math.abs(x) == 10 || rib ? TRIM : Math.abs(x) > 10 ? RECESS : TILE);
            }
        for (int wall = -1; wall <= 1; wall += 2) {
            // a niche the size of the carving, dark behind it
            put(Math.min(wall * 15, wall * 17), Math.max(wall * 15, wall * 17), y + 2, y + 2 + MURAL_H, -MURAL_W / 2, MURAL_W / 2, AIR);
            put(wall * 18, wall * 18, y + 1, y + 3 + MURAL_H, -MURAL_W / 2 - 1, MURAL_W / 2 + 1, RECESS);
            put(Math.min(wall * 15, wall * 17), Math.max(wall * 15, wall * 17), y + 1, y + 1, -MURAL_W / 2 - 1, MURAL_W / 2 + 1, TRIM);
            int rot = wall > 0 ? 1 : 3;                      // the baked carving faces south
            if (MURALS != null)
                for (int[] c : MURALS[pair * 2 + (wall > 0 ? 1 : 0)]) {
                    int m = c[3] == 43 ? MURAL_GOLD : MURAL + c[3];
                    if (c[3] >= 3 && c[3] < 43) m = MURAL + 3 + Math.floorMod((c[3] - 3) / 10 + rot, 4) * 10 + (c[3] - 3) % 10;
                    blk(wall * (17 - c[2]), y + 2 + c[1], wall * (c[0] - MURAL_W / 2), m);
                }
            // light from one end and above, so the relief throws its own shadow
            for (int yy = y + 6; yy < y + MURAL_H; yy += 9) {
                blk(wall * 11, yy, -31, LAMP);
                blk(wall * 11, yy, -10, LAMP);
                if ((yy - y) % 18 == 6) blk(wall * 11, yy, 14, LAMP);
            }
        }
        // clustered shafts framing each carving and ribbing the apses
        for (int wall = -1; wall <= 1; wall += 2)
            for (int end = -1; end <= 1; end += 2)
                for (int i = 0; i < 3; i++) {
                    int x = wall * (14 - i * 5), z = end * (int) apse(46, 14, Math.abs(14 - i * 5));
                    if (i == 0) z = end * 34;
                    for (int yy = y + 1; yy <= spring; yy++) {
                        if (at(x, yy, z) == AIR) blk(x, yy, z, TRIM);
                        if (at(x - wall, yy, z) == AIR) blk(x - wall, yy, z, WALL);
                        if (at(x, yy, z - end) == AIR) blk(x, yy, z - end, WALL);
                    }
                    for (int k = 1; k <= 3; k++) blk(x - wall * (k / 2), spring + k, z - end * k, UNDER_E + (end > 0 ? 1 : 3));
                }
        for (int z = -22; z <= 22; z += 11)
            for (int x = -7; x <= 7; x++)
                if (Math.abs(x) > 2 && !keep.contains(cell(x, z + 5)) && at(x, y + 1, z + 5) == AIR) blk(x, y + 1, z + 5, SLAB_LOW);
    }

    /**
     * The outside's language indoors: a rib vault over a grid of clustered piers, blind pointed niches in the
     * walls, an inlaid floor and hanging lantern crowns. Every bay is the same seeded size within one hall.
     */
    private void vault(int y, int height, boolean[] mask, Set<Integer> keep, int[][] stairs, byte floor) {
        int bay = pick(7, 10), half = bay / 2, top = y + height - 2;
        int rise = Math.max(3, Math.min(bay - 2, height * 2 / 5)), spring = top - rise;
        double point = span(0.5, 0.7), unlit = rng.nextInt(6) == 0 ? 0.6 : span(0.05, 0.3);
        for (int x = -M; x <= M; x++)
            for (int z = -M; z <= M; z++) {
                if (!mask[cell(x, z)] || inStair(stairs, x, z)) continue;
                int kx = off(x, bay), kz = off(z, bay), soffit = soffit(x, z, bay, spring, rise, point);
                for (int yy = soffit; yy <= top; yy++)
                    if (at(x, yy, z) == AIR)
                        blk(x, yy, z, yy > soffit ? RECESS : kx == 0 || kz == 0 ? TRIM : kx == kz ? BRICK : TILE);
                // round off each step of the vault with an upside-down stair leaning on the lower side
                for (int d = 0; d < 4; d++) {
                    int nx = x + SIDES[d][0], nz = z + SIDES[d][1];
                    if (has(mask, nx, nz) && soffit(nx, nz, bay, spring, rise, point) < soffit && at(x, soffit - 1, z) == AIR) {
                        blk(x, soffit - 1, z, UNDER_E + d);
                        break;
                    }
                }
                if (at(x, y, z) == floor)
                    blk(x, y, z, kx == 0 || kz == 0 ? TRIM : kx + kz == half ? BRICK : kx + kz >= 2 * half - 1 ? RECESS : floor);
            }
        for (int x = -M; x <= M; x++)
            for (int z = -M; z <= M; z++) {
                if (!mask[cell(x, z)] || inStair(stairs, x, z)) continue;
                if (off(x, bay) == 0 && off(z, bay) == 0) pier(x, y, z, spring, mask, keep);
                for (int d = 0; d < 4; d++)
                    if (!has(mask, x + SIDES[d][0], z + SIDES[d][1])) niche(x, y, z, d, bay, spring, keep);
                if (off(x, bay) == half && off(z, bay) == half && rng.nextDouble() > unlit)
                    crown(x, y + Math.max(6, height / 2), z, soffit(x, z, bay, spring, rise, point), mask, keep);
            }
    }

    /** Distance to the nearest pier line; the lines straddle the axis so the middle aisle stays open. */
    private static int off(int u, int bay) {
        int k = Math.floorMod(u - bay / 2, bay);
        return Math.min(k, bay - k);
    }

    private static int soffit(int x, int z, int bay, int spring, int rise, double point) {
        double k = Math.max(off(x, bay), off(z, bay)) / (double) (bay / 2);
        int y = spring + (int) Math.round(rise * Math.pow(Math.min(1, k), point));
        return off(x, bay) == 0 || off(z, bay) == 0 ? y - 1 : y;      // the ribs stand proud
    }

    private static boolean inStair(int[][] stairs, int x, int z) {
        for (int[] t : stairs) if (Math.abs(x - t[0]) <= 3 && Math.abs(z - t[1]) <= 3) return true;
        return false;
    }

    /** A core with four slender shafts, a stepped foot and a flaring capital. */
    private void pier(int x, int y, int z, int spring, boolean[] mask, Set<Integer> keep) {
        for (int a = -1; a <= 1; a++)
            for (int b = -1; b <= 1; b++)
                if (!has(mask, x + a, z + b) || keep.contains(cell(x + a, z + b))) return;
        for (int yy = y + 1; yy < spring; yy++) blk(x, yy, z, TRIM);
        for (int d = 0; d < 4; d++) {
            int px = x + SIDES[d][0], pz = z + SIDES[d][1], inward = (d + 2) % 4;
            blk(px, y + 1, pz, STAIR_E + inward);
            for (int yy = y + 2; yy < spring - 2; yy++) blk(px, yy, pz, WALL);
            blk(px, spring - 2, pz, UNDER_E + inward);
            blk(px, spring - 1, pz, SLAB_HIGH);
        }
        blk(x + 1, y + 1, z + 1, LAMP);
        blk(x - 1, y + 1, z - 1, LAMP);
    }

    /** One column of wall: a shaft on the pier line, else a slice of the pointed niche between two shafts. */
    private void niche(int x, int y, int z, int d, int bay, int spring, Set<Integer> keep) {
        int sx = SIDES[d][0], sz = SIDES[d][1], half = bay / 2, k = off(sx != 0 ? z : x, bay);
        if (keep.contains(cell(x, z))) return;
        if (k == 0) {
            for (int yy = y + 1; yy < spring; yy++) if (at(x, yy, z) == AIR) blk(x, yy, z, TRIM);
            if (at(x, spring, z) == AIR) blk(x, spring, z, UNDER_E + d);
            return;
        }
        if (k == 1) {
            for (int yy = y + 1; yy < spring - 1; yy++) if (at(x, yy, z) == AIR) blk(x, yy, z, WALL);
            return;
        }
        int bx = x + sx, bz = z + sz, head = spring - 2 - Math.max(0, half - k);
        if (at(x + 2 * sx, y + 2, z + 2 * sz) == AIR) return;              // a window or a thin skin: leave it
        for (int yy = y + 2; yy <= head; yy++) {
            if (at(bx, yy, bz) == AIR) return;
            blk(bx, yy, bz, AIR);
            blk(x + 2 * sx, yy, z + 2 * sz, (yy - y) % 6 == 0 ? BRICK : RECESS);
        }
        blk(bx, y + 1, bz, TRIM);
        blk(bx, head, bz, UNDER_E + d);
        if (k == half) for (int yy = y + 2; yy < head - 1; yy++) blk(bx, yy, bz, WALL);    // a mullion
        if (k == 2) blk(bx, y + 2, bz, LAMP);                                              // lit from the sill
    }

    /** A ring of lanterns on a chain, in place of bare glowing blocks. */
    private void crown(int x, int y, int z, int top, boolean[] mask, Set<Integer> keep) {
        if (top - y < 2 || !has(mask, x, z) || at(x, y, z) != AIR) return;
        for (int yy = y + 1; yy < top; yy++) if (at(x, yy, z) == AIR) blk(x, yy, z, CHAIN);
        blk(x, y, z, TRIM);
        blk(x, y - 1, z, LANTERN);
        for (int[] s : SIDES) {
            int px = x + s[0], pz = z + s[1];
            if (at(px, y, pz) != AIR) continue;
            blk(px, y, pz, SLAB_HIGH);
            if (at(px, y - 1, pz) == AIR) blk(px, y - 1, pz, LANTERN);
            if (at(px, y + 1, pz) == AIR) blk(px, y + 1, pz, ROD);
        }
    }

    /** Slits out through the arm ends so each hall looks down at the Earth; a gallery opens whole bays. */
    private void windows(int y, int height, int reach, int width, boolean wide) {
        int tall = Math.max(4, height - 6), step = wide ? 1 : pick(3, 4);
        for (int v = -width + 1; v < width; v += step) {
            if (wide && Math.floorMod(v, 5) == 0) continue;
            for (int k = 0; k < tall; k++)
                for (int[] s : SIDES) {
                    int air = 0;
                    for (int u = reach + 1; u < reach + 12; u++) {
                        int x = u * s[0] - v * s[1], z = u * s[1] + v * s[0];
                        air = at(x, y + 3 + k, z) == AIR ? air + 1 : 0;
                        if (air > 1) break;
                        blk(x, y + 3 + k, z, wide && u == reach + 1 && (k == 0 || k == tall - 1) ? BARS : AIR);
                    }
                }
        }
    }

    private void furnish(String kind, int y, int height, boolean[] mask, Set<Integer> keep) {
        List<int[]> cells = new ArrayList<>();
        for (int x = -M; x <= M; x++)
            for (int z = -M; z <= M; z++)
                if (mask[cell(x, z)]) cells.add(new int[]{x, z});
        int gap = pick(3, 5);
        double miss = span(0.08, 0.35);
        boolean across = rng.nextBoolean();
        for (int[] c : cells) {
            int x = c[0], z = c[1], u = across ? z : x, v = across ? x : z;
            boolean clear = !keep.contains(cell(x, z)) && at(x, y + 1, z) == AIR;
            if (!clear) continue;
            boolean wall = false, alongZ = false;
            for (int[] s : SIDES)
                if (!has(mask, x + s[0], z + s[1])) {
                    wall = true;
                    alongZ = s[0] != 0;
                }
            switch (kind) {
                case "benches" -> {
                    if (Math.floorMod(u, gap) == 0 && Math.floorMod(v, 7) > 1 && rng.nextDouble() > miss / 3)
                        blk(x, y + 1, z, STAIR_E + (across ? 1 : 0));
                }
                case "gates" -> {
                    if (Math.floorMod(u, gap + 3) != 0) break;
                    if (Math.floorMod(v, 3) == 0) {
                        if (rng.nextDouble() > miss) put(x, x, y + 1, y + 4, z, z, BARS);
                    } else blk(x, y + 5, z, BRICK);
                }
                case "berths" -> {
                    if (!wall) break;
                    if (Math.floorMod(alongZ ? z : x, 3) == 0) put(x, x, y + 1, y + 3, z, z, BRICK);
                    else if (rng.nextDouble() > miss) {
                        blk(x, y + 1, z, WOOD);
                        blk(x, y + 4, z, WOOD);
                    }
                }
                case "registry" -> {  // aisles of records
                    if (Math.floorMod(u, gap) == 0 && Math.floorMod(v, 9) > 1)
                        for (int dy = 1; dy <= Math.min(5, height - 3); dy++)
                            if (rng.nextDouble() > miss * 0.6) blk(x, y + dy, z, SHELF);
                }
                case "seedhouse" -> {  // planters gone dry, and moss that outlived them
                    if (Math.floorMod(u, gap) == 0 && rng.nextDouble() > miss) {
                        blk(x, y + 1, z, BRICK);
                        if (rng.nextDouble() < 0.6 && at(x, y + 2, z) == AIR) blk(x, y + 2, z, POT);
                    }
                }
                case "colonnade" -> {  // a walk of plinths, each with its rod of light
                    if (Math.floorMod(x, gap + 4) != 0 || Math.floorMod(z, gap + 4) != 0 || at(x, y + 2, z) != AIR) break;
                    blk(x, y + 1, z, TRIM);
                    blk(x, y + 2, z, rng.nextDouble() > miss ? ROD : SLAB_LOW);
                }
                case "chapel" -> {  // rows facing one end
                    if (Math.floorMod(u, 3) == 0 && u > -8 && Math.abs(v) > 1 && Math.abs(v) < 8) blk(x, y + 1, z, WOOD);
                    else if (u == -11 && Math.abs(v) < 6)
                        put(x, x, y + 1, y + Math.max(2, height - 4 - Math.abs(v)), z, z, Math.abs(v) < 2 ? COLD : TRIM);
                }
                case "map" -> {  // the ring and the old stations, inlaid in the floor
                    double d = Math.hypot(x, z);
                    if (Math.abs(d - 6) < 0.7 || Math.abs(d - 12) < 0.7 || (d > 12 && x == 0)) blk(x, y, z, TRIM);
                    if (d < 1.5) blk(x, y + 1, z, COLD);
                }
                case "fallen" -> {
                    if (rng.nextDouble() >= 0.006) break;          // drums and ribs where they came down
                    int ex = rng.nextBoolean() ? 1 : 0, len = pick(3, 6);
                    for (int i = 0; i < len; i++) {
                        int fx = x + i * ex, fz = z + i * (1 - ex);
                        if (!has(mask, fx, fz) || keep.contains(cell(fx, fz)) || at(fx, y + 1, fz) != AIR) break;
                        blk(fx, y + 1, fz, i == 0 ? TRIM : i == len - 1 ? SLAB_LOW : STAIR_E + (ex == 1 ? 1 : 0));
                    }
                }
                default -> {
                }
            }
        }
        if (kind.equals("luggage")) {  // what was left behind, in drifts
            for (int n = cells.size() / 60; n > 0; n--) {
                int[] c = cells.get(rng.nextInt(cells.size()));
                for (int k = pick(4, 13); k > 0; k--) {
                    int x = c[0] + pick(-2, 2), z = c[1] + pick(-2, 2);
                    if (!has(mask, x, z) || keep.contains(cell(x, z))) continue;
                    for (int dy = 1; dy <= 3; dy++)
                        if (at(x, y + dy, z) == AIR) {
                            blk(x, y + dy, z, rng.nextDouble() < 0.7 ? BARREL : WOOD);
                            break;
                        }
                }
            }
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
                    for (int a = -4; open && a <= 4; a++)
                        for (int b = -4; b <= 4; b++) {
                            int x = p[0] + a, z = p[2] + b;
                            if (Math.hypot(a, b) < 2.7 || seen[(x * H + y) * W + z] || !stands(x, y, z)) continue;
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
