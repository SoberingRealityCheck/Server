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
    private record Tier(int top, int bottom, int r, int armW) {}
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
            Room drum = y >= CONFESSION.floor ? CONFESSION : y >= DRAW.floor ? DRAW : DEPARTURES;
            flyer(drum.a + WALL_THICK, ARM - pendR + 2, y, y - pick(4, 14), 4 - i, 2);
            arms(2, ARM - pendR + 1, ARM, y - 1, y, -1, 1, TRIM);     // the collar it lands on
        }
        receiver();
        drums();
        windowLights();       // before the halls are carved, so only the outer skin can be lit
        interior();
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
        int a = CONFESSION.a + WALL_THICK, diag = CONFESSION.diag + (int) (WALL_THICK * 1.5), bays = new int[]{8, 12, 16}[rng.nextInt(3)];
        for (int x = -a; x <= a; x++)
            for (int z = -a; z <= a; z++) {
                if (!inside(x, z, a, diag)) continue;
                double d = Math.hypot(x, z);
                put(x, x, DECK - 3, DECK, z, z, HULL);
                if (Math.abs(d % 9) < 1) blk(x, DECK, z, TRIM);
                if (!inside(x, z, a - 1, diag - 2)) {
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
        int n = pick(3, 4), r0 = pick(40, 46), lancets = pick(1, 3), pierceFrom = pick(1, 3);
        int course = rng.nextBoolean() ? 9 : pick(10, 17), blade = pick(60, 80);
        double shrink = span(0.66, 0.9), taper = span(0.45, 0.68), armFrac = span(0.34, 0.46);
        double finDrop = span(0.12, 0.34), lit = span(0, 0.18), pinLen = span(0.45, 0.95);
        int yTop = FLOOR_1 - 4, total = yTop - TIP - blade;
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

    /** The last vent comes out through an open flower: eight tall ribs curling back, the four ways off between. */
    private void flower(int cx, int cz) {
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 8 + k * Math.PI / 4;
            int height = k % 2 == 0 ? 15 : 11;
            int x = (int) Math.round(6.4 * Math.cos(a)), y = DECK, z = (int) Math.round(6.4 * Math.sin(a));
            blk(cx + x, y, cz + z, TRIM);
            for (int i = 1; i <= 52; i++) {
                // up and out, then the tip curls over and hangs
                double t = Math.min(1, i / 40.0), curl = Math.max(0, i - 40) / 12.0;
                double r = 6.4 + 6 * t * t + 2.5 * curl, up = height * t * (1.7 - 0.7 * t) - 4 * curl * curl;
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

    // ---- the three halls ------------------------------------------------------------------------------------

    /*
     * One plan, three sizes. Each hall is a great eight-sided room inside a drum of its own, its floor laid out
     * around the axis. From the bottom: the departures, where the old world left; the draw, where it took its
     * power; the confession, with the whole story round the walls under one vault. You cross each hall to reach
     * the next vent. x east, z south.
     */
    private static final int FLOOR_1 = GALLERY + 216, FLOOR_2 = FLOOR_1 + 40, FLOOR_3 = FLOOR_2 + 48;
    /** Apothem, and the limit of |x| + |z|, inside each hall; the roof slab starts at {@code top + 1}. */
    private record Room(int floor, int top, int a, int diag) {
        boolean in(int x, int z) { return inside(x, z, a, diag); }
        /** 0 on the axis, 1 on the wall. */
        double out(int x, int z) { return Math.max(Math.max(Math.abs(x), Math.abs(z)) / (double) a, (Math.abs(x) + Math.abs(z)) / (double) diag); }
    }
    private static final Room DEPARTURES = new Room(FLOOR_1, FLOOR_1 + 35, 48, 68);
    private static final Room DRAW = new Room(FLOOR_2, FLOOR_2 + 43, 58, 82);
    private static final Room CONFESSION = new Room(FLOOR_3, DECK - 4, 82, 154);
    private static final Room[] ROOMS = {DEPARTURES, DRAW, CONFESSION};
    private static final int WALL_THICK = 5, VENT_R = 5;

    private static boolean inside(int x, int z, int a, int diag) {
        return Math.abs(x) <= a && Math.abs(z) <= a && Math.abs(x) + Math.abs(z) <= diag;
    }

    /** The drums, solid, with their carved outsides. The halls are cut into them afterwards. */
    private void drums() {
        for (Room r : ROOMS) {
            int a = r.a + WALL_THICK, diag = r.diag + (int) (WALL_THICK * 1.5);
            boolean last = r == CONFESSION;
            int foot = r.floor - 3, head = last ? DECK : r.top + 4;
            for (int x = -a; x <= a; x++)
                for (int z = -a; z <= a; z++)
                    if (inside(x, z, a, diag)) put(x, x, foot, head, z, z, HULL);
            facade(a, diag, foot, last ? DECK - 4 : head);
        }
        crown();
    }

    /**
     * What keeps the drums from reading as boxes: a tall pointed gable over each great face, a spindle tower on
     * each corner that runs well past the deck above and the drum below, and curved ribs that gather each drum's
     * underside into the one beneath.
     */
    private void crown() {
        int a = CONFESSION.a + WALL_THICK + 1;
        // gables, two orders deep, with a lancet fan inside
        int half = 38 + rng.nextInt(8), high = 34 + rng.nextInt(10);
        for (int side = 0; side < 4; side++) {
            for (int v = -half; v <= half; v++) {
                double e = Math.abs(v) / (double) half;
                int rise = (int) Math.round(high * Math.pow(1 - e, 0.7)), next = (int) Math.round(high * Math.pow(Math.max(0, 1 - (Math.abs(v) + 1.0) / half), 0.7));
                int prev = (int) Math.round(high * Math.pow(Math.min(1, 1 - (Math.abs(v) - 1.0) / half), 0.7));
                for (int y = next; y <= Math.max(rise, next); y++)
                    for (int u = a - 1; u <= a + 2; u++) face(side, u, DECK + y, v, u > a ? TRIM : TILE);
                if (v % 9 == 0) {
                    for (int y = 0; y < rise; y++) face(side, a, DECK + y, v, y % 8 == 0 ? TRIM : WALL);
                    for (int d = 1; d <= (v == 0 ? 14 : 6); d++) face(side, a + 1, DECK + rise + d, v, d < 4 ? TRIM : d < 10 ? WALL : ROD);
                }
                if (prev < 0) break;
            }
        }
        // the east, west and north faces swell out, curved both in plan and in height, ribbed like a lantern
        int foot = CONFESSION.floor - 22, head = DECK - 4;
        for (int side : new int[]{0, 2, 3})
            for (int y = foot; y <= head; y++) {
                double up = Math.pow(Math.sin(Math.PI * (0.04 + 0.9 * (y - foot) / (double) (head - foot))), 0.7);
                for (int v = -66; v <= 66; v++) {
                    double belly = 19 * up * Math.cos(v * Math.PI / 140.0);
                    int k = Math.floorMod(v, 11), out = (int) Math.round(belly);
                    boolean rib = k == 0;
                    int from = y >= CONFESSION.floor - 3 ? a : a - 8;
                    for (int u = from; u < a + out; u++) face(side, u, y, v, HULL);
                    boolean light = k >= 4 && k <= 7 && (y - foot) % 26 > 4 && (y - foot) % 26 < 20 - Math.abs(2 * k - 11);
                    if (out > 0) face(side, a + out, y, v, rib ? TRIM : light ? (k == 5 && (y - foot) % 9 == 3 ? WARM : RECESS) : (y - foot) % 26 == 0 ? TRIM : TILE);
                    if (rib) {
                        face(side, a + out + 1, y, v, (y - foot) % 26 > 17 ? WALL : TRIM);
                        if (y == foot) for (int d = 1; d <= 10 + rng.nextInt(9); d++) face(side, a + out + 1, y - d, v, d < 7 ? TRIM : WALL);
                    }
                }
            }
        // corner towers
        int c = (CONFESSION.diag + (int) (WALL_THICK * 1.5)) / 2;
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2)
                spindle(sx * c, sz * c, DECK + 30 + rng.nextInt(16), DECK, CONFESSION.floor - 50 - rng.nextInt(24), 12);
        ribs(CONFESSION.a + WALL_THICK, DRAW.a + WALL_THICK, CONFESSION.floor - 3, 40);
        ribs(DRAW.a + WALL_THICK, DEPARTURES.a + WALL_THICK, DRAW.floor - 3, 26);
        ribs(DEPARTURES.a + WALL_THICK, 26, DEPARTURES.floor - 3, 44);
    }

    /** Waisted and finned: widest at {@code mid}, drawn out to a point above and below. */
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

    /** Curved ribs from the rim of one drum down and in to the wall of the narrower one below it. */
    private void ribs(int from, int to, int y, int drop) {
        for (int k = 0; k < 16; k++) {
            double a = k * Math.PI / 8, cos = Math.cos(a), sin = Math.sin(a);
            double stretch = 1 / Math.max(Math.abs(cos), Math.abs(sin));
            stretch = Math.min(stretch, 1.25);
            int px = 0, py = 0, pz = 0;
            for (int i = 0; i <= 80; i++) {
                double t = i / 80.0, r = (to + (from - 1 - to) * Math.cos(t * Math.PI / 2)) * stretch;
                int x = (int) Math.round(r * cos), z = (int) Math.round(r * sin), yy = y - (int) Math.round(drop * Math.sin(t * Math.PI / 2));
                if (i == 0) { px = x; py = y; pz = z; }
                // one face at a time
                while (px != x || py != yy || pz != z) {
                    if (py != yy) py += Integer.signum(yy - py);
                    else if (px != x) px += Integer.signum(x - px);
                    else pz += Integer.signum(z - pz);
                    for (int w = 0; w <= (t < 0.5 ? 2 : 1); w++) blk(px, py - w, pz, w == 0 ? TRIM : TILE);
                }
                if (i % 16 == 8)
                    for (int d = 3; d <= 9; d++) blk(px, py - d, pz, d < 6 ? WALL : d < 9 ? TILE : ROD);
            }
        }
    }

    /**
     * The outside of a drum: ribs and pointed blind lights between string courses, a stepped cornice, and a fringe
     * of hanging blades under its lower lip, so that no face is flat and no edge is a straight line.
     */
    private void facade(int a, int diag, int foot, int head) {
        int bay = 8 + rng.nextInt(3), course = 22 + rng.nextInt(8);
        for (int x = -a - 1; x <= a + 1; x++)
            for (int z = -a - 1; z <= a + 1; z++) {
                if (!inside(x, z, a, diag)) continue;
                for (int[] s : SIDES) {
                    if (inside(x + s[0], z + s[1], a, diag)) continue;
                    int along = s[0] != 0 ? z : x, k = Math.floorMod(along, bay);
                    boolean rib = k == 0, shaft = k == 1 || k == bay - 1;
                    for (int y = foot; y <= head; y++) {
                        int u = Math.floorMod(y - foot, course);
                        int half = bay / 2 - 1, point = course - 4 - Math.abs(k - bay / 2) * 2;
                        if (rib) {
                            blk(x + s[0], y, z + s[1], TRIM);
                            blk(x + 2 * s[0], y, z + 2 * s[1], u > course * 2 / 3 ? WALL : TRIM);
                        } else if (shaft) blk(x + s[0], y, z + s[1], WALL);
                        else if (u >= 3 && u <= point && half > 0) blk(x, y, z, Math.abs(k - bay / 2) == 0 && u % 7 == 3 ? WARM : RECESS);
                        else if (u == point + 1) blk(x + s[0], y, z + s[1], UNDER_E + (s[0] > 0 ? 2 : s[0] < 0 ? 0 : s[1] > 0 ? 3 : 1));
                        if (u == 0) {
                            blk(x + s[0], y, z + s[1], TRIM);
                            blk(x + s[0], y + 1, z + s[1], SLAB_LOW);
                        }
                    }
                    for (int k2 = 0; k2 < 4; k2++)          // the cornice steps out
                        for (int o = 1; o <= k2 / 2 + 2; o++) blk(x + o * s[0], head - 3 + k2, z + o * s[1], k2 == 3 ? TRIM : BRICK);
                    // the fringe
                    int drop = rib ? 14 + rng.nextInt(12) : shaft ? 7 + rng.nextInt(6) : Math.max(1, 5 - Math.abs(k - bay / 2) * 2);
                    for (int d = 1; d <= drop; d++)
                        blk(x + (rib ? s[0] : 0), foot - d, z + (rib ? s[1] : 0), d < drop * 0.45 ? TRIM : d < drop - 1 ? WALL : ROD);
                    if (rib) blk(x, foot - 1, z, TILE);
                }
            }
    }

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
        int cut = r.diag - r.a;
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2) {
                cluster(sx * (r.a - 2), sz * (cut - 1), r.floor, spring);
                cluster(sx * (cut - 1), sz * (r.a - 2), r.floor, spring);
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
                    int k = Math.floorMod(s[0] != 0 ? z : x, bay), mid = Math.abs(k - bay / 2);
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
        blk(x, y, z, TRIM);
        for (int i = -radius; i <= radius; i++) {
            blk(x + i, y, z, TRIM);
            blk(x, y, z + i, TRIM);
        }
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++) {
                if (Math.abs(Math.hypot(dx, dz) - radius) >= 0.7) continue;
                blk(x + dx, y, z + dz, TRIM);
                if (Math.floorMod(dx * 3 + dz, 3) == 0) {
                    blk(x + dx, y - 1, z + dz, LANTERN);
                    blk(x + dx, y + 1, z + dz, ROD);
                }
            }
    }

    /**
     * A pointed blind arch sunk into the wall on face {@code side}, centred v along it: {@code half} wide each
     * way, {@code tall} high, {@code deep} into the drum, framed in two orders.
     */
    private void archway(Room r, int side, int v, int half, int tall, int deep, int back) {
        int point = (int) (half * 1.6);
        for (int w = -half - 2; w <= half + 2; w++)
            for (int k = 1; k <= tall + 2; k++) {
                double lim = k <= tall - point ? half : half * Math.sqrt(Math.max(0, 1 - Math.pow((k - tall + point) / (double) point, 1.7)));
                boolean open = Math.abs(w) <= lim && k <= tall;
                boolean frame = !open && Math.abs(w) <= lim + 2 && (k <= tall + 1 || Math.abs(w) <= 1);
                if (open) {
                    for (int u = r.a + 1; u < r.a + deep; u++) face(side, u, r.floor + k, v + w, AIR);
                    face(side, r.a + deep, r.floor + k, v + w, back);
                } else if (frame) {
                    face(side, r.a, r.floor + k, v + w, TRIM);
                    face(side, r.a - 1, r.floor + k, v + w, Math.abs(w) > lim + 1 || k > tall ? WALL : TRIM);
                }
            }
        for (int w = -half; w <= half; w++) face(side, r.a, r.floor, v + w, TRIM);
    }

    /** Where the old world left: ranks of benches facing the axis, their baggage, and seven sealed berths. */
    private void departures(Room r) {
        int spring = r.floor + 22;
        shell(r, spring, 16);
        for (int side = 0; side < 4; side++)
            for (int v = -16; v <= 16; v += 32 / (side == 3 ? 1 : 2)) {      // the north wall keeps to the flanks
                if (side == 3 && Math.abs(v) < 8) continue;
                archway(r, side, v, 5, 17, 5, RECESS);
                for (int k = 1; k <= 11; k++)
                    for (int w = -3; w <= 3; w += 2) face(side, r.a + 3, r.floor + k, v + w, BARS);
                face(side, r.a + 4, r.floor + 13, v, COLD);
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
    }

    /** Where the old world took its power: chains down into a gold basin, and eight tanks piped to it. */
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
        // great wheels on the four walls
        for (int side = 0; side < 4; side++) {
            int cy = r.floor + 16;
            for (int v = -13; v <= 13; v++)
                for (int dy = -13; dy <= 13; dy++) {
                    double d = Math.hypot(v, dy), turn = Math.atan2(dy, v) * 8 / (2 * Math.PI) + 8, off = Math.abs(turn - Math.round(turn)) * 2 * Math.PI * d / 8;
                    if (d <= 12.5) {
                        face(side, r.a + 1, cy + dy, v, AIR);
                        face(side, r.a + 2, cy + dy, v, RECESS);
                        face(side, r.a, cy + dy, v, d > 11 ? TRIM : d > 9.5 ? COG : off < 0.8 || Math.abs(d - 4) < 0.6 ? TILE : d < 2 ? WARM : AIR);
                    }
                }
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
        int[] sides = {2, 2, 3, 3, 0, 0};           // west, north, east: clockwise from beside the window
        int[] along = {36, -36, -36, 36, -36, 36};
        for (int i = 0; i < 6; i++) mural(r, sides[i], along[i], i);
        // shafts between the bays, up into the vault
        for (int side : new int[]{0, 2, 3})
            for (int v : new int[]{-72, 0, 72}) cluster(SIDES[side][0] * (r.a - 2) - v * SIDES[side][1], SIDES[side][1] * (r.a - 2) + v * SIDES[side][0], r.floor, spring);
        // the dais and the clamp: two broken jaws of a ring that once closed on something vast
        for (int x = -20; x <= 20; x++)
            for (int z = -20; z <= 20; z++) {
                double d = Math.hypot(x, z);
                if (d <= 19) blk(x, r.floor + 1, z, d > 17.5 ? SLAB_LOW : d > 16 ? TRIM : BRICK);
                if (d <= 15) blk(x, r.floor + 2, z, d > 13.5 ? SLAB_LOW : Math.abs(d - 9) < 0.6 ? TRIM : RECESS);
            }
        for (int s = -1; s <= 1; s += 2)
            for (int i = 0; i <= 60; i++) {
                double t = i / 60.0 * Math.PI * 0.8, x = s * (3 + 9 * Math.sin(t)), y = r.floor + 4 + 12 * (1 - Math.cos(t)) * 0.95;
                int thick = i > 52 ? 0 : i < 20 ? 2 : 1;
                for (int a = -thick; a <= thick; a++)
                    for (int b = -thick; b <= thick; b++)
                        blk((int) Math.round(x) + a, (int) Math.round(y) + (b > 0 ? 1 : 0), b, i % 12 < 2 ? RECESS : TRIM);
                if (i % 12 == 6) for (int k = 1; k <= 3; k++) blk((int) Math.round(x - s * k), (int) Math.round(y), 0, WALL);
            }
        for (int s = -1; s <= 1; s += 2) {
            put(s * 3, s * 3, r.floor + 3, r.floor + 4, -2, 2, BRICK);
            int x = s * 12;
            for (int y = r.floor + 17; y <= r.top && at(x, y, 0) != TRIM; y++) blk(x, y, 0, CHAIN);
        }
        // either side of the window, two orders of tall arches, so that wall is as worked as the rest
        for (int v : new int[]{-62, -48, 48, 62}) archway(r, GREAT, v, 5, Math.abs(v) > 50 ? 44 : 56, 4, RECESS);
        greatWindow(r);
        for (int k = 0; k < 8; k++) {
            double a = Math.PI / 4 * k;
            chandelier((int) Math.round(46 * Math.cos(a)), r.floor + 60, (int) Math.round(46 * Math.sin(a)), 5, r.top);
        }
        for (int x = -54; x <= 54; x += 18)
            for (int z = -54; z <= 54; z += 18)
                for (int y : new int[]{8, 30, 56}) if (at(x, r.floor + y, z) == AIR) blk(x, r.floor + y, z, LAMP);
    }

    /** One carving in its bay: the niche, the pointed frame above it, a sill below, and light from one end. */
    private void mural(Room r, int side, int v, int scene) {
        int base = r.floor + 9, half = MURAL_W / 2;
        for (int w = -half - 3; w <= half + 3; w++) {
            double edge = Math.abs(w) / (double) (half + 1);
            int arch = base + MURAL_H + 1 + (int) Math.round(7 * Math.pow(Math.max(0, 1 - Math.pow(edge, 2)), 0.8));
            for (int y = base - 2; y <= base + MURAL_H + 11; y++) {
                boolean open = Math.abs(w) <= half && y >= base && y < base + MURAL_H;
                if (open) {
                    face(side, r.a, y, v + w, AIR);
                    face(side, r.a + 1, y, v + w, AIR);
                    face(side, r.a + 2, y, v + w, AIR);
                    face(side, r.a + 3, y, v + w, RECESS);
                } else if (Math.abs(w) <= half + 3 && y <= arch) {
                    boolean rim = Math.abs(w) > half || y < base || y >= arch - 1;
                    face(side, r.a, y, v + w, rim ? TRIM : y % 4 == 0 ? BRICK : TILE);
                    if (rim && (Math.abs(w) > half + 1 || y == arch || y == base - 1)) face(side, r.a - 1, y, v + w, Math.abs(w) > half + 1 ? WALL : SLAB_HIGH);
                }
            }
        }
        // the baked carving faces south; turn its shapes to face into the hall from this wall
        int rot = side == 0 ? 1 : side == 2 ? 3 : 0;
        if (MURALS != null)
            for (int[] c : MURALS[scene]) {
                int m = c[3] == 43 ? MURAL_GOLD : MURAL + c[3];
                if (c[3] >= 3 && c[3] < 43) m = MURAL + 3 + Math.floorMod((c[3] - 3) / 10 + rot, 4) * 10 + (c[3] - 3) % 10;
                face(side, r.a + 2 - c[2], base + c[1], v + c[0] - half, m);
            }
        for (int y = base + 2; y < base + MURAL_H; y += 8) {
            face(side, r.a - 7, y, v - half + 2, LAMP);
            face(side, r.a - 7, y, v - 6, LAMP);
            if (y % 16 < 8) face(side, r.a - 7, y, v + half - 12, LAMP);
        }
    }

    /** The one great wheel in the south wall, seen from the whole hall with the Earth behind it. */
    private void greatWindow(Room r) {
        int radius = 34, y = r.floor + 42, t = r.a, out = r.a + WALL_THICK + 1;
        int spokes = new int[]{12, 16}[rng.nextInt(2)];
        for (int v = -radius - 4; v <= radius + 4; v++)
            for (int dy = -radius - 4; dy <= radius + 4; dy++) {
                double d = Math.hypot(v, dy);
                if (d > radius + 3.5) continue;
                for (int u = t; u <= out + 4; u++) face(GREAT, u, y + dy, v, AIR);
                if (d >= radius - 1) {
                    int step = d < radius + 0.5 ? 2 : d < radius + 2 ? 1 : 0;
                    for (int u = t + 2 - step; u <= out - 2 + step; u++) face(GREAT, u, y + dy, v, step == 2 ? TRIM : TILE);
                    continue;
                }
                double a = Math.atan2(dy, v), turn = a * spokes / (2 * Math.PI);
                double off = Math.abs(turn - Math.round(turn)) * 2 * Math.PI * d / spokes;
                double petalAt = (Math.round(a * spokes / (2 * Math.PI) - 0.5) + 0.5) * 2 * Math.PI / spokes;
                double petal = Math.hypot(v - radius * 0.78 * Math.cos(petalAt), dy - radius * 0.78 * Math.sin(petalAt));
                if (Math.abs(petal - radius * 0.13) < 0.7) face(GREAT, out - 2, y + dy, v, TRIM);
                else if (Math.abs(d - radius * 0.56) < 1.0 || Math.abs(d - radius * 0.24) < 1.0) {
                    face(GREAT, out - 1, y + dy, v, TRIM);
                    face(GREAT, out - 2, y + dy, v, TILE);
                } else if (off < 0.6 && d > radius * 0.1) face(GREAT, out - 2, y + dy, v, d >= radius * 0.64 ? TRIM : WALL);
                else if (d <= radius * 0.1) face(GREAT, out - 2, y + dy, v, COLD);
            }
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
