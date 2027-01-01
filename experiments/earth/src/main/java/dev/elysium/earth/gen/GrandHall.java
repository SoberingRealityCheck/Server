package dev.elysium.earth.gen;

import static dev.elysium.earth.gen.Masonry.AIR;

import dev.elysium.earth.town.Decay;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A great hall of the kingdoms after the old world, faded with time: a nave as tall as a forest between two rows of
 * clustered columns, side aisles, flying buttresses, a round end and a front with a rose window between two turrets.
 * The roof is long gone. What the walls, arches and vault ribs have kept differs from stretch to stretch, worst about one
 * corner, whose stone lies in a heap outside. In the round end a cold hearth stands in a bowl rimmed with gold.
 */
final class GrandHall extends Ruin {
    static final int WIDE = 104;
    private static final double WALL = 2;
    /** Half length of the straight part, half width of the nave, width of an aisle, a bay's length; heights of the arcade's springing, the aisle wall and the nave wall. */
    private final int length, nave, aisle, bay, springs, low, high;
    /** Whether it lies along x, and which way its front looks. */
    private final boolean alongX;
    private final int front;
    /** Which corner fell, as a place in the hall's own measures, and how wide the fall was. */
    private final double fallU, fallW, fall;

    GrandHall(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        RandomSource r = RandomSource.create(seed ^ 0x48414C4CL);
        bay = 7 + r.nextInt(3);
        length = bay * (int) Math.round((29 + r.nextInt(16)) / (double) bay);
        nave = 8 + r.nextInt(4); aisle = 7 + r.nextInt(3);
        springs = 9 + r.nextInt(4); low = springs + 7 + r.nextInt(3); high = low + 13 + r.nextInt(12);
        alongX = r.nextBoolean(); front = r.nextBoolean() ? 1 : -1;
        fallU = (r.nextDouble() * 1.5 - 0.6) * length; fallW = (r.nextBoolean() ? 1 : -1) * (nave + aisle); fall = 13 + 15 * r.nextDouble();
    }

    // The hall's own measures: u from its front (-) to its round end (+), w across.
    private double u(double px, double pz) { return ((alongX ? px - x - 0.5 : pz - z - 0.5)) * front; }
    private double w(double px, double pz) { return alongX ? pz - z - 0.5 : px - x - 0.5; }

    /** Blocks from the middle line, which bends round at the far end. */
    private double across(double u, double w) { return u > length ? Math.hypot(u - length, w) : Math.abs(w); }

    /** Blocks outside the outer wall; negative within. */
    private double outside(double u, double w) { return Math.max(across(u, w) - nave - aisle - WALL, -u - length - WALL); }

    @Override double ground(int px, int pz, double natural) {
        double u = u(px + 0.5, pz + 0.5), w = w(px + 0.5, pz + 0.5), off = outside(u, w);
        // Three broad steps up to the floor, then banks.
        double step = off < 7 ? base : base - Math.min(3, Math.ceil((off - 7) / 1.6)), t = Math.clamp((off - 12) / 16, 0, 1);
        return Math.round(step * (1 - t) + natural * t + rubble(px, pz, u, w));
    }

    private double rubble(int px, int pz, double u, double w) {
        double q = Math.hypot(u - fallU, w - fallW * 1.12) / fall;
        return q >= 1 ? 0 : 6 * (1 - q * q) * (0.6 + 0.8 * noise.even(px, pz, 5, 501));
    }

    @Override BlockState cover(int px, int pz) {
        double u = u(px + 0.5, pz + 0.5), w = w(px + 0.5, pz + 0.5), off = outside(u, w), mix = 0.6 * noise.even(px, pz, 7, 502) + 0.4 * noise.hash(px, pz, 503);
        if (rubble(px, pz, u, w) > 1) return mix < 0.35 ? wall(px, base, pz, 0) : mix < 0.6 ? worn(px, base, pz) : null;
        if (off > 12) return off < 30 && u < -length && Math.abs(w) < 4 && mix < 0.6 ? paving(px, pz) : null;
        if (off > 0) return mix < 0.62 ? paving(px, pz) : null;
        double from = across(u, w);
        // The floor was laid in bands and rings; grass has lifted much of it.
        if (mix > 0.7 - 0.2 * decay.green() + 0.15 * gloom) return null;
        boolean band = u > length ? Math.floorMod((int) Math.floor(from), 4) == 0 : Math.floorMod((int) Math.floor(u + length + 0.5), bay) == 0 || Math.floor(from) == 2;
        return band ? stone.trim() : paving(px, pz);
    }

    @Override double trees(int px, int pz) {
        double u = u(px + 0.5, pz + 0.5), w = w(px + 0.5, pz + 0.5), off = outside(u, w);
        // A tree here and there in the aisles, and the wood close about the walls; the way to the front stays open.
        if (off < 0) return across(u, w) > nave + 3 && across(u, w) < nave + aisle - 2 && u < length ? 0.3 * (1 - gloom) : 0;
        double open = u < -length ? Math.clamp((Math.abs(w) - 5) / 8, 0, 1) : 1;
        return open * Math.clamp((off - 9) / 14, 0, 1);
    }

    @Override boolean covers(int px, int pz) { return outside(u(px + 0.5, pz + 0.5), w(px + 0.5, pz + 0.5)) < 8; }
    @Override int summit() { return base + high + nave + 34; }
    @Override String plan() { return "grand hall gloom " + (int) (100 * gloom) + " length " + length + " nave " + nave + " aisle " + aisle + " bay " + bay + " high " + high + " along " + (alongX ? "x" : "z") + " front " + front; }

    private int[] place(int u, int y, int w) { return alongX ? new int[]{x + front * u, y, z + w} : new int[]{x + w, y, z + front * u}; }
    @Override protected java.util.List<int[]> flagged() { int[] p = place(-length - 20, 0, 0); return beside(new double[]{p[0] + 0.5, p[2] + 0.5}, new double[]{x + 0.5, z + 0.5}, 0, 5); }
    @Override int[] approach() { int[] p = place(-length - 24, 0, 0); return new int[]{p[0], p[2]}; }
    @Override java.util.Map<String, int[]> landmarks() { return java.util.Map.of("nave", place(-length + 5, base + 1, 0), "round end", place(length - 6, base + 1, 0), "aisle", place(-length / 2, base + 1, (fallW > 0 ? -1 : 1) * (nave + 2 + aisle / 2))); }

    @Override protected boolean black(int px, int y, int pz) {
        return gloom > 0.5 && noise.even(px + pz * 0.6, y * 0.55 + pz * 0.8, 15, 504) > 1.35 - 0.8 * gloom;
    }

    /** How high stone still stands at a place: in long slopes, not teeth. */
    private double stands(double u, double w) {
        double whole = high + 12, near = Math.hypot(u - fallU, w - fallW) / fall;
        double worn = whole * (0.5 + 0.95 * noise.even(x + u, z + w, 34, 505)) + 3 * noise.at(x + u, z + w, 4, 506);
        return Math.min(worn, near < 0.6 ? 2 + 4 * near : 4 + (near - 0.6) * 34 + 3 * noise.at(x + u, z + w, 3, 507));
    }

    private static double arch(double off, double half, double rise) { return off >= half ? -1e9 : rise * Math.pow(1 - off / half, 0.55); }

    /** Under the turf of the nave: what a feast or a last night left on the floor. */
    @Override protected java.util.List<Buried> buried() {
        RandomSource r = RandomSource.create(seed ^ 0x46494E44L);
        java.util.List<Buried> all = new java.util.ArrayList<>();
        for (int want = 2 + r.nextInt(2), tries = 0; all.size() < want && tries < 30; tries++) {
            int u = r.nextInt(2 * length - 12) - length + 4, w = r.nextInt(2 * nave - 3) - nave + 2;
            int[] p = place(u, 0, w);
            if (rubble(p[0], p[2], u, w) < 0.5 && all.stream().noneMatch(b -> Math.hypot(b.x() - p[0], b.z() - p[2]) < 6)) all.add(find(p[0], p[2], "castle/" + fate() + "/hall"));
        }
        return all;
    }

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x4E415645L);
        Masonry pile = new Masonry(base);
        int reach = nave + aisle + 9, turret = 4 + r.nextInt(2);
        int[] tops = {high + 10 + r.nextInt(9), high + 10 + r.nextInt(9)};
        if (r.nextInt(3) > 0) tops[fallW < 0 ? 0 : 1] = 12 + r.nextInt(high);
        double outer = nave + aisle, arc = 2 * Math.PI / Math.max(8, Math.round(2 * Math.PI * outer / (bay + 1.5)));
        for (int i = -length - 12; i <= length + reach + 1; i++) for (int j = -reach; j <= reach; j++) {
            int px = alongX ? x + i * front : x + j, pz = alongX ? z + j : z + i * front;
            double d = across(i, j), a = i > length ? Math.atan2(j, i - length) : 0;
            // Place within a bay: blocks from the nearest line of columns, at the arcade and at the outer wall.
            double slot = i > length ? a / arc : (i + length) / (double) bay, off = Math.abs(slot - Math.round(slot));
            double lineIn = i > length ? off * arc * nave : off * bay, lineOut = i > length ? off * arc * Math.max(d, 1) : off * bay, span = i > length ? arc * nave : bay, spanOut = i > length ? arc * outer : bay;
            double stands = stands(i, j);
            int ground = Math.min(dug(px, pz), (int) Math.floor(land.applyAsDouble(px + 0.5, pz + 0.5)));
            boolean body = i >= -length && outside(i, j) < 0;
            for (int y = ground - 3; y <= base + tops[0] + tops[1] + 16; y++) {
                int k = y - base;
                BlockState state = null;
                if (k <= 0) { if (outside(i, j) < 6.5) state = k == 0 && outside(i, j) > 6 ? stone.trim() : wall(px, y, pz, 0); if (k == 0 && state != null && outside(i, j) <= 6) state = null; if (state != null) pile.put(px, y, pz, state); continue; }
                if (k > high + nave + 6 && i > -length + 8) break;
                if (i >= -length) {
                    // Outer wall: a plinth, tall pointed windows, a cornice.
                    if (d >= outer && d < outer + WALL + (k < 3 ? 0.8 : 0) && k <= low) {
                        double mid = spanOut / 2 - lineOut, half = Math.min(2.7, spanOut / 2 - 1.8);
                        boolean window = k > 4 && k < low - 6 + arch(mid, half, 4.5);
                        state = window ? mid < 0.5 && half > 2 && k < low - 5 && noise.hash((long) Math.floor(slot), j > 0 ? 1 : 0, 508) < 0.5 ? stone.trim() : AIR
                                : k == low || k == 3 || k > 4 && k < low - 5 + arch(mid, half + 0.9, 4.5) ? trim(px, y, pz) : wall(px, y, pz, 1);
                    }
                    // Buttresses in steps, a pinnacle on each, and a flying arch to the nave wall.
                    if (lineOut < 1.1 && k <= low + 1 && d >= outer + WALL && d < outer + WALL + Math.max(2, 5 - Math.floor(k / 7.0))) state = k % 9 == 8 ? trim(px, y, pz) : wall(px, y, pz, 2);
                    double pin = low + 11;
                    if (lineOut < 1.1 && d >= outer - 0.5 && d < outer + WALL + 0.6 && k >= low && k <= pin - 4) state = wall(px, y, pz, 2);
                    if (d >= outer - 0.5 && d < outer + WALL + 0.6 && k > pin - 4 && k <= pin + 2 && lineOut < 1.1 * (pin + 3 - k) / 6) state = trim(px, y, pz);
                    if (lineOut < 0.9 && d > nave + WALL - 0.5 && d < outer) {
                        double t = (d - nave - WALL) / (aisle - WALL), under = high - 5 - (high - 4 - low - 2) * Math.pow(Math.max(0, t), 1.7) - 2.2;
                        if (k >= under && k <= high - 3 - (high - low - 6) * t) state = k > high - 4 - (high - low - 6) * t ? trim(px, y, pz) : wall(px, y, pz, 3);
                    }
                    // The arcade: clustered columns, pointed arches, a blind gallery and high windows above.
                    double shaft = Math.hypot(lineIn, d - nave - WALL / 2), mid = span / 2 - lineIn;
                    if (d >= nave && d < nave + WALL && k <= high) {
                        double open = springs + arch(mid, span / 2 - 1.3, 5.5);
                        if (k < open) state = null;
                        else if (k < springs + arch(mid, span / 2 - 0.4, 6.5)) state = trim(px, y, pz);
                        else {
                            state = k == low + 1 || k == high || k == low + 6 ? trim(px, y, pz) : wall(px, y, pz, 4);
                            if (k > low + 1 && k < low + 4 + arch(Math.abs(mid - 1.2), 1.1, 1.6) && d < nave + 1) state = AIR;
                            if (k > low + 7 && k < high - 5 + arch(mid, Math.min(2.4, span / 2 - 1.6), 4)) state = AIR;
                        }
                    }
                    double thick = k <= 2 ? 2.5 : k >= springs - 1 && k <= springs ? 2.2 : 1.75;
                    if (k <= springs + 1 && shaft < thick) state = k == 2 || k >= springs - 1 && k <= springs ? trim(px, y, pz) : wall(px, y, pz, 5);
                    // Shafts climb from the columns to the vault's ribs.
                    if (lineIn < 0.8 && d >= nave - 1 && d < nave && k > springs && k <= high - 4) state = trim(px, y, pz);
                    // Ribs over the nave: across it at each column, meeting over the middle of the round end.
                    if (d < nave && k > high - 5) {
                        double rise = high - 4 + arch(d, nave + 0.6, nave * 0.95 + 1);
                        double rib = i > length ? off * arc * Math.max(d, 2) : lineIn;
                        boolean whole = noise.hash(Math.round(slot), i > length ? 1 : 0, 509) < 0.5;
                        double left = whole ? -1 : 1.5 + nave * noise.hash(Math.round(slot), j > 0 ? 3 : 2, 510);
                        if (rib < 0.9 && k <= rise + 0.6 && k > rise - 2.1 && d >= left) state = k > rise - 0.6 ? wall(px, y, pz, 6) : trim(px, y, pz);
                    }
                    // A little of the vault itself clings on over the round end.
                    if (i > length - 1 && d < nave && noise.even(px, pz, 9, 511) > 0.45) {
                        double rise = high - 4 + arch(d, nave + 0.6, nave * 0.95 + 1);
                        if (k <= rise + 0.6 && k > rise - 0.8 - (d > nave * 0.6 ? 2 : 0)) state = wall(px, y, pz, 6);
                    }
                }
                // The front: a gabled wall, a deep door in four orders, a rose over it, and a turret on either side.
                double t = -i - length;
                if (t >= -2 && t < 3 && Math.abs(j) < outer + WALL) {
                    double gable = Math.abs(j) < nave + 1 ? high + 2 + (nave + 1 - Math.abs(j)) * 1.35 : low + 1 + (outer + WALL - Math.abs(j)) * 0.7, order = Math.max(0, t) * 0.9, half = 2.6 + order;
                    if (k <= gable && t < 1.5 + (Math.abs(j) < half + 2.5 && k < 16 ? 1.5 : 0)) {
                        state = k > gable - 1.2 || k == low + 1 ? trim(px, y, pz) : wall(px, y, pz, 7);
                        double rise = 5 + arch(Math.abs(j), half, 6 + order);
                        if (k < rise) state = AIR; else if (k < 5 + arch(Math.abs(j), half + 0.9, 7 + order)) state = noise.hash(px, y, 512) < 0.05 ? Blocks.GILDED_BLACKSTONE.defaultBlockState() : trim(px, y, pz);
                        double mid = low + 2 + nave * 0.8, rose = Math.hypot(j, k - mid), big = nave * 0.72;
                        if (rose < big + 1) state = trim(px, y, pz);
                        if (rose < big) {
                            double petal = Math.abs(Math.sin(Math.atan2(k - mid, j) * 4)) * rose;
                            state = rose > 1.6 && rose < 2.6 || petal < 0.75 && t < 1 && t >= 0 ? trim(px, y, pz) : AIR;
                        }
                        // Aisle doors.
                        if (Math.abs(Math.abs(j) - nave - WALL - aisle / 2.0 + 1) < 2 && k < 4 + arch(Math.abs(Math.abs(j) - nave - WALL - aisle / 2.0 + 1), 2, 3)) state = AIR;
                    }
                }
                double round = Math.hypot(i + length, Math.abs(j) - outer - WALL);
                int top = tops[j < 0 ? 0 : 1];
                double standsHere = stands;
                if (round < turret + 1.2) {
                    boolean course = k % 12 == 11 || k == top - 6;
                    if (round < turret + (course || k > top - 4 ? 0.9 : k < 4 ? 0.7 : 0) && k <= top) {
                        state = course ? trim(px, y, pz) : wall(px, y, pz, 8);
                        double angle = Math.atan2(i + length, Math.abs(j) - outer - WALL);
                        if (round > turret - 1.6 && k % 12 > 3 && k % 12 < 8 && Math.abs(Math.sin(angle * 2)) * round < 0.8) state = AIR;
                        if (round < turret - 1.6) state = AIR;
                    } else if (k > top && round < (turret + 1) * (1 - (k - top) / 15.0) && top > high) state = wall(px, y, pz, 8);
                    standsHere = top > high ? 1e9 : top + 3 * noise.at(px, pz, 3, 513);
                }
                if (state != null && k <= standsHere) pile.put(px, y, pz, state);
            }
        }
        altar(pile, r);
        ivy(pile, r);
        flags(pile);
        // A cloth to either side of the door.
        RandomSource cloths = RandomSource.create(seed ^ 0x434C4F5448L);
        int[] from = place(0, 0, 0), to = place(-length, 0, 0);
        double looks = Math.atan2(to[2] - from[2], to[0] - from[0]);
        for (int side = -1; side <= 1; side += 2) {
            int[] at = place(-length, 0, side * (nave - 1));
            hang(pile, cloths, at[0] + 0.5, at[2] + 0.5, looks, base + low + 1, 1.4, low - 3);
        }
        return pile.finish(this::dug);
    }

    /** The round end: a dais in rings, a cold hearth in a bowl rimmed with gold, and what was offered to it. */
    private void altar(Masonry pile, RandomSource r) {
        int cx = alongX ? x + front * length : x, cz = alongX ? z : z + front * length;
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
            double d = Math.hypot(dx, dz);
            for (int k = 1; k <= 2; k++) if (d < 7.4 - 2 * k) pile.put(cx + dx, base + k, cz + dz, d > 6.4 - 2 * k ? stone.trim() : paving(cx + dx, cz + dz));
            if (d < 2.3 && d >= 1.2) pile.put(cx + dx, base + 3, cz + dz, noise.hash(cx + dx, cz + dz, 514) < 0.6 ? Blocks.GILDED_BLACKSTONE.defaultBlockState() : stone.trim());
        }
        pile.put(cx, base + 3, cz, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        double a = r.nextDouble() * 2 * Math.PI;
        chest(pile, r, cx + (int) Math.round(4.6 * Math.cos(a)), base + 2, cz + (int) Math.round(4.6 * Math.sin(a)), r.nextInt(3) == 0 ? "hoard" : "shrine");
        if (gloom > 0.6) dead(pile, r, x, base + 1, z, "skeleton");
    }
}
