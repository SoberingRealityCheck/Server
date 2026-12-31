package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import net.minecraft.world.level.block.state.BlockState;

/** One building, or one part of a building of several heights, and how time has treated it. All of it follows from its place and size. */
final class Building {
    static final int UNKNOWN = 0, HOUSE = 1, FLATS = 2, OFFICE = 3, WORKS = 4, CIVIC = 5, CHURCH = 6, SHED = 7, SHOP = 8;
    /** Bare foundations; broken walls; a shell; a frame of posts and beams. */
    enum State { FOOTINGS, WALLS, SHELL, FRAME }

    /** The building this is a part of, or itself: parts share place, turn, wear and floors. */
    final Building whole;
    final double cx, cz, cos, sin;
    /** Metres of ground it covers, its narrowest and longest side. */
    final double area, wide, long_, alongU, alongV;
    /** The middle of its outline, from the place it is counted from. */
    final double midU, midV;
    final int kind, material, roofShape, wallColour, roofColour;
    /** Metres above the ground floor. */
    final double height;
    /** 0..1: how built-up the ground around is. 0 also in open country. */
    final double density;
    final int storey, storeys, cellars;
    /** The top of the ground floor. */
    int base;
    /** Where the stairs are, and metres from there to the nearest wall. */
    int coreX, coreZ, coreRoom;
    Decay decay;
    Flora flora;
    /** The earth that blows in, or null where turf holds it. */
    BlockState soil;
    boolean burnt;
    /** The surface of the water it stands in, or {@link Integer#MIN_VALUE}. */
    int tide = Integer.MIN_VALUE;
    double growth;
    final State state;
    /** Storeys left in place where the rest has moved (see {@link Wreck}), else 0. */
    int stump;
    /** Whether all but one corner has come down in a heap. */
    boolean slumped;
    /** How the outer walls and the inside have fared, 0 whole to 1 gone. Each has a history of its own: bare bones may stand beside a shut-up building. */
    final double skin, inside;
    /** Blocks between posts, width of a post line, and the numbers wear is drawn from. */
    final double bay, line, wear, biteTurn, biteReach;
    double slump, bite;
    /** The hall in its lower storeys, for the few that the after age held. */
    Hold hold;
    final long key;
    final Noise noise;
    Palette palette;
    final float stash;

    Building(Building whole, int[] xs, int[] zs, int from, int to, int decimetres, int kind, int look, int density, int wall, int roof, Noise noise, double worn) {
        double area = 0, mx = 0, mz = 0, best = 0, turn = 0;
        for (int i = from, j = to - 1; i < to; j = i++) {
            double dx = (xs[i] - xs[j]) / 2.0, dz = (zs[i] - zs[j]) / 2.0, side = Math.hypot(dx, dz);
            double cross = (xs[j] - xs[from]) / 2.0 * (zs[i] - zs[from]) / 2.0 - (xs[i] - xs[from]) / 2.0 * (zs[j] - zs[from]) / 2.0;
            area += cross / 2;
            mx += cross * ((xs[j] - xs[from]) + (xs[i] - xs[from])) / 12.0;
            mz += cross * ((zs[j] - zs[from]) + (zs[i] - zs[from])) / 12.0;
            if (side > best) { best = side; turn = Math.atan2(dz, dx); }
        }
        double x = xs[from] / 2.0 + (area == 0 ? 0 : mx / area), z = zs[from] / 2.0 + (area == 0 ? 0 : mz / area);
        // Quarter turns look alike; a building nearly square with the world stands square with it.
        turn -= Math.PI / 2 * Math.rint(turn / (Math.PI / 2));
        if (Math.abs(turn) < 0.05) turn = 0;
        this.area = Math.abs(area);
        this.whole = whole == null ? this : whole;
        if (whole != null) { cx = whole.cx; cz = whole.cz; cos = whole.cos; sin = whole.sin; key = whole.key; }
        else { cx = x; cz = z; cos = Math.cos(turn); sin = Math.sin(turn); key = (long) Math.floor(2 * x) * 31_000_003L + (long) Math.floor(2 * z); }
        double lowU = 1e18, highU = -1e18, lowV = 1e18, highV = -1e18;
        for (int i = from; i < to; i++) {
            double u = xs[i] / 2.0 * cos + zs[i] / 2.0 * sin, v = zs[i] / 2.0 * cos - xs[i] / 2.0 * sin;
            lowU = Math.min(lowU, u); highU = Math.max(highU, u); lowV = Math.min(lowV, v); highV = Math.max(highV, v);
        }
        wide = Math.min(highU - lowU, highV - lowV); long_ = Math.max(highU - lowU, highV - lowV);
        alongU = highU - lowU; alongV = highV - lowV;
        midU = (lowU + highU) / 2 - (cx * cos + cz * sin); midV = (lowV + highV) / 2 - (cz * cos - cx * sin);
        this.noise = noise;
        double metres = decimetres / 10.0;
        if (kind == UNKNOWN) kind = whole != null ? whole.kind : metres > 25 ? roll(1) < 0.6 ? OFFICE : FLATS : this.area > 1500 && metres < 12 ? WORKS
                : this.area < 320 && metres < 11 ? HOUSE : density > 90 ? SHOP : this.area > 600 ? OFFICE : HOUSE;
        this.kind = kind; material = look >> 4 & 15; roofShape = look & 15; wallColour = wall; roofColour = roof;
        this.density = density / 255.0;
        height = metres;
        boolean small = kind == HOUSE || kind == SHED;
        storey = whole != null ? whole.storey : small ? 3 : kind == WORKS ? 5 : kind == CIVIC || kind == CHURCH ? 5 : 4;
        storeys = Math.max(1, (int) Math.round(metres / storey));
        boolean framed = whole != null ? whole.state == State.FRAME : metres > 14 || kind != CHURCH && !small && this.area > 700;
        wear = whole != null ? whole.wear : Math.clamp((worn + 0.7 * (extreme(roll(2)) - 0.5)) * (kind == WORKS || kind == SHED ? 1.2 : kind == CHURCH || kind == CIVIC ? 0.75 : 1), 0.12, 1);
        skin = whole != null ? whole.skin : Math.clamp(0.35 * wear + 0.8 * extreme(roll(13)) - 0.08, 0, 1);
        inside = whole != null ? whole.inside : Math.clamp(0.25 * wear + 0.15 * skin + 0.75 * extreme(roll(14)) - 0.08, 0, 1);
        State state;
        if (framed) state = State.FRAME;
        else {
            double r = roll(3) * 0.75 + 0.5 * wear;
            state = r > (small ? 0.72 : 0.82) ? State.FOOTINGS : r > (small ? 0.40 : 0.44) ? State.WALLS : State.SHELL;
        }
        this.state = state;
        cellars = whole != null ? 0 : metres > 60 ? 2 + (int) (roll(4) * 2) : metres > 16 ? 1 + (int) (roll(4) * 1.6) : this.area > 70 && kind != SHED && kind != WORKS && roll(4) < 0.4 ? 1 : 0;
        bay = whole != null ? whole.bay : metres > 60 ? 6 + 3 * roll(5) : 5 + 2.5 * roll(5);
        line = Math.abs(cos) + Math.abs(sin);
        // Most frames stand nearly full height; a few have come down to a stump.
        slump = whole != null ? whole.slump : roll(6) < 0.05 + 0.12 * wear ? 0.45 + 0.35 * roll(7) : 0.03 + 0.3 * wear * roll(7);
        bite = whole != null ? whole.bite : roll(8) < 0.25 + 0.3 * wear ? 0.25 + 0.6 * roll(9) : 0;
        biteTurn = whole != null ? whole.biteTurn : 2 * Math.PI * roll(10);
        biteReach = whole != null ? whole.biteReach : 0.25 + 0.5 * roll(11);
        stash = (float) roll(12);
    }

    /** The same spread of 0..1 with most of it near the ends. */
    private static double extreme(double r) { return r < 0.5 ? 0.5 * Math.pow(2 * r, 1.8) : 1 - 0.5 * Math.pow(2 - 2 * r, 1.8); }

    /** A number of its own, 0..1. */
    double roll(int salt) { return noise.hash(key, salt, 77); }

    /** Takes over what was settled for another: the building this is a part of, or a copy. */
    void like(Building b) {
        base = b.base; decay = b.decay; flora = b.flora; soil = b.soil; growth = b.growth; burnt = b.burnt; tide = b.tide; coreX = b.coreX; coreZ = b.coreZ; coreRoom = b.coreRoom; palette = b.palette;
    }

    /** Makes it one that was held: kept whole by those who lived in it. */
    void held(Hold h) { hold = h; slump = Math.min(slump, 0.12); bite = 0; }

    boolean desert() { return soil != null; }

    double u(double x, double z) { return (x - whole.cx) * cos + (z - whole.cz) * sin; }
    double v(double x, double z) { return (z - whole.cz) * cos - (x - whole.cx) * sin; }

    /** Floors a post still reaches: posts of a bay grid, counted from the middle. */
    int post(int i, int j) {
        Building w = whole;
        double loss = w.slump * (0.45 + 1.1 * (0.5 + 0.5 * noise.at(i + 0.37 * (key & 1023), j + 0.61 * (key >> 10 & 1023), 2.3, 21))) + 0.05 * noise.hash(key + i, j, 22);
        double left = 1 - loss;
        if (w.bite > 0) {
            // A corner gone: the break climbs away from it.
            double half = Math.max(bay, w.long_ / 2), side = (i * bay * Math.cos(w.biteTurn) + j * bay * Math.sin(w.biteTurn)) / half;
            left = Math.min(left, 1 - w.bite + Math.max(0, side + 1 - w.biteReach) * 1.1);
        }
        if (w.slumped) {
            // From the ground to the corner that still stands in a few steps.
            double corner = ((roll(47) < 0.5 ? -1 : 1) * i * bay / Math.max(bay, w.alongU / 2) + (roll(48) < 0.5 ? -1 : 1) * j * bay / Math.max(bay, w.alongV / 2)) / 2;
            left = Math.min(left, 0.08 + 0.8 * Math.clamp((corner + 0.12 * noise.at(i, j + (key & 255), 1.5, 27) - 0.1) / 0.55, 0, 1));
        }
        if (stump > 0) left = Math.min(left, (stump + 2.4 * noise.at(i + (key & 255), j, 1.7, 27)) / storeys);
        return (int) Math.floor(Math.max(storeys > 1 ? 1 : 0.4, storeys * left));
    }

    /** Whether the floor at the foot of a storey still spans a bay: 0 gone, 1 torn, 2 whole. */
    int slab(int i, int j, int k) {
        double r = noise.hash(key + 131L * i, 977L * j + k, 23);
        // Some bays have fallen through from one floor all the way down.
        double shaft = noise.hash(key + i, j, 24);
        if (shaft < 0.2 * wear && k > noise.hash(key + i, j, 25) * storeys * 0.8) return 0;
        // Gutted buildings are hollow: halls many bays wide and many floors high where everything has come down.
        double hollow = 0.75 * inside - 0.3;
        if (hollow > 0 && k > 0 && 0.5 + 0.5 * noise.at(i + 0.4 * k + (key & 511), j - 0.3 * k + (key >> 9 & 511), 3.4, 26) + 0.12 * (r - 0.5) < 0.28 + hollow) return 0;
        double high = (double) k / Math.max(1, storeys);
        double gone = 0.02 + 0.2 * wear + 0.2 * inside + 0.25 * wear * high * high;
        return r < gone * 0.55 ? 0 : r < gone * 1.5 ? 1 : 2;
    }
}
