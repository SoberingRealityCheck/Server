package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The capital of those who would not leave the sea: palaces up a shore, each built on the roof of the one before when the water had come
 * into that. All are the same round hall with the same doors and the same furniture. The sea has since had the front off every one
 * of them, and the lowest stands in it. Before them in the water is a tower of an old bridge, still red.
 *
 * <p>The seed draws how they wind up the slope, how many there are and how much has gone; the land, which way the sea lies and how far
 * apart they stand.
 */
final class Pleyamar extends Ruin {
    static final int WIDE = 200, STEP = 13;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final BlockState AIR = Masonry.AIR, TRIM = named("smooth_sandstone"), PLANK = named("spruce_planks"), GLOW = named("shroomlight"), PALE = named("calcite"), RED = named("red_terracotta"),
            WEED = named("moss_block");
    static final BlockState[] WALL = {named("polished_granite"), named("granite"), named("polished_granite"), named("terracotta"), named("polished_granite")}, TILE = {named("bricks"), named("terracotta"), named("bricks"), named("bricks")};
    static final Kingdom WHOSE = Kingdom.named("pleyamar");

    /** Up from the sea. */
    final double up;
    final int sea;
    /** How far below the middle the shore lies, along the line of the palaces. */
    final double shore;
    private final DoubleBinaryOperator wet;
    /** One palace: its middle up the slope and aside, how wide, its floor, and where its stair comes out on the roof. */
    record Hall(double u, double v, double r, int floor, double out, int hand) {}
    final List<Hall> halls = new ArrayList<>();
    private final double skew;
    private final double[] tower;

    /** @param wet how high water stands at a place, or less than -1000 where it is dry */
    Pleyamar(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, DoubleBinaryOperator wet, double up, int sea) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        land = this.land;
        this.up = up; this.sea = sea; this.wet = wet;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x504C4559414D4152L);
        double s = 30;
        while (s < 150 && !wet(at(-s, 0))) s += 2;
        shore = s;
        skew = (r.nextDouble() - 0.5) * 0.9;
        double u = -shore + 6, wide = 30 + 2 * r.nextDouble();
        int side = r.nextBoolean() ? 1 : -1, many = 6 + r.nextInt(2);
        for (int i = 0; i < many; i++) {
            int hand = i % 2 == 0 ? side : -side, floor = sea + 2 + STEP * i;
            halls.add(new Hall(u, i == 0 ? 0 : hand * (4 + 11 * r.nextDouble()), wide, floor, hand * (1.62 + 0.16 * r.nextDouble()), hand));
            // Farther on where the hill is slow to rise, but always with a foot on the last one's roof.
            double step = 14;
            while (step < Math.min(23, wide - 5) && land.applyAsDouble(at(u + step, 0)[0], at(u + step, 0)[1]) < floor + STEP - 4) step += 1;
            u += step;
            wide -= 1.5 + 0.9 * r.nextDouble();
        }
        double[] best = null;
        for (int n = 0; n < 200 && best == null; n++) {
            double[] p = at(-shore - 45 - 60 * r.nextDouble(), (r.nextBoolean() ? 1 : -1) * (48 + 50 * r.nextDouble()));
            if (Math.hypot(p[0] - x, p[1] - z) < WIDE - 14 && wet(p) && land.applyAsDouble(p[0], p[1]) > sea - 34) best = p;
        }
        tower = best;
    }

    // Shape --------------------------------------------------------------------------------------

    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(up) - v * Math.sin(up), z + 0.5 + u * Math.sin(up) + v * Math.cos(up)}; }
    double u(double cx, double cz) { return (cx - x - 0.5) * Math.cos(up) + (cz - z - 0.5) * Math.sin(up); }
    double v(double cx, double cz) { return -(cx - x - 0.5) * Math.sin(up) + (cz - z - 0.5) * Math.cos(up); }
    boolean wet(double[] p) { return wet.applyAsDouble(p[0], p[1]) > -1000; }
    int water(int px, int pz) { double w = wet.applyAsDouble(px + 0.5, pz + 0.5); return w > -1000 ? (int) Math.round(w) : NOTHING; }
    private double from(Hall h, double cx, double cz) { return Math.hypot(u(cx, cz) - h.u, v(cx, cz) - h.v); }
    /** Blocks out from the nearest of them. */
    double off(double cx, double cz) { double least = 1e9; for (Hall h : halls) least = Math.min(least, from(h, cx, cz) - h.r); return least; }
    /** Where on a hall's roof its stair comes out. */
    private double[] landing(Hall h) { double d = h.r - 5.4; return new double[]{h.u + d * Math.cos(h.out), h.v + d * Math.sin(h.out)}; }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (Math.hypot(cx - x, cz - z) > WIDE || wet.applyAsDouble(cx, cz) > -1000) return natural;
        for (Hall h : halls) if (from(h, cx, cz) < h.r + 0.6) return Math.min(natural, h.floor);
        // About the lowest one can walk in from the shore.
        double q = from(halls.getFirst(), cx, cz) - halls.getFirst().r;
        if (q < 16) { double t = Math.clamp((q - 3) / 13, 0, 1); t = t * t * (3 - 2 * t); return Math.round(halls.getFirst().floor * (1 - t) + natural * t); }
        return natural;
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, off = off(cx, cz), mix = 0.5 * noise.even(px, pz, 6, 901) + 0.5 * noise.hash(px, pz, 902);
        if (off > 22 || wet.applyAsDouble(cx, cz) > -1000) return null;
        if (off < 0) return wall(noise, px, 0, pz);
        return mix < 0.4 * (1 - off / 22) ? WALL[(int) (4.9 * noise.hash(px, pz, 903))] : mix > 0.82 ? Blocks.COARSE_DIRT.defaultBlockState() : null;
    }
    @Override double trees(int px, int pz) { return Math.clamp((off(px + 0.5, pz + 0.5) - 5) / 12, 0, 1); }
    @Override boolean covers(int px, int pz) { return off(px + 0.5, pz + 0.5) < 6; }
    @Override int summit() { return halls.getLast().floor + 24; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < WIDE ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    /** By the shore to one side of the lowest. */
    @Override int[] approach() {
        for (double a = Math.PI * 0.4; a > 0; a -= 0.05) for (int s = -1; s <= 1; s += 2) { Hall h = halls.getFirst(); double[] p = at(h.u + (h.r + 9) * Math.cos(s * a), h.v + (h.r + 9) * Math.sin(s * a)); if (!wet(p) && off(p[0], p[1]) > 4) return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
        return new int[]{x, z};
    }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        for (int i = 0; i < halls.size(); i++) { Hall h = halls.get(i); double[] p = at(h.u + 0.5 * h.r, h.v); all.put("palace " + (i + 1), new int[]{(int) Math.floor(p[0]), h.floor + 1, (int) Math.floor(p[1])}); }
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        Hall low = halls.getFirst();
        double[][] p = {at(low.u + 0.6 * low.r, low.v + 5), at(low.u + low.r + 5, low.v + 24), at(low.u + low.r + 5, low.v - 24), at(low.u + 4, low.v - low.r - 12)};
        String[] of = {from + "hall", from + "pit", from + "pit", "old_world"};
        for (int k = 0; k < 4; k++) if (!wet(p[k])) all.add(find(p[k][0], p[k][1], of[k]));
        return all;
    }
    @Override String plan() { return "pleyamar sea " + sea + " shore " + (int) shore + " up " + (int) Math.toDegrees(up) + " palaces " + halls.size() + " to " + halls.getLast().floor + " tower " + (tower != null); }

    // Building -----------------------------------------------------------------------------------

    static BlockState wall(Noise noise, int px, int y, int pz) { return WALL[(int) (noise.hash(px * 7L + y, pz * 3L - y, 904) * WALL.length)]; }
    static BlockState tile(Noise noise, int px, int y, int pz) { return TILE[(int) (noise.hash(px * 5L + y, pz, 905) * TILE.length)]; }
    /** How far a place has worn, 0 to 1, in the round. */
    private double wear(double px, double y, double pz) { return 0.65 * noise.even(px + 0.6 * y, pz - 0.45 * y, 9, 906) + 0.35 * noise.even(px - 0.5 * y, pz + 0.7 * y, 3.5, 907); }

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x54494445L);
        Masonry pile = new Masonry(base);
        pile.water = this::water;
        fallen(pile, r);
        if (tower != null) tower(pile);
        for (int i = 0; i < halls.size(); i++) hall(pile, i);
        for (int i = 0; i + 1 < halls.size(); i++) stair(pile, halls.get(i), halls.get(i + 1));
        guards(pile, r);
        return pile.finish(this::dug);
    }

    /** Whether something of a hall has gone: all that looked on the sea, and a bite more of each. @param more what lasts longer, like floors */
    private boolean gone(Hall h, double cx, double cz, double y, double more) {
        double du = u(cx, cz) - h.u, dv = v(cx, cz) - h.v;
        return -du + skew * dv + 15 * (wear(cx, y, cz) - 0.5) + 0.12 * (y - h.floor) > 0.42 * h.r + more;
    }

    private void hall(Masonry pile, int i) {
        Hall h = halls.get(i), on = i == 0 ? null : halls.get(i - 1), next = i + 1 < halls.size() ? halls.get(i + 1) : null;
        double[] m = at(h.u, h.v);
        int reach = (int) h.r + 4, bays = (int) (h.r * 0.72);
        double[] land = landing(h);
        for (int px = (int) m[0] - reach; px <= m[0] + reach; px++) for (int pz = (int) m[1] - reach; pz <= m[1] + reach; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, du = u(cx, cz) - h.u, dv = v(cx, cz) - h.v, q = Math.hypot(du, dv), a = Math.atan2(dv, du), round = h.r + 0.9 * Math.abs(Math.cos(a * bays / 2)), bay = 2 * Math.PI / bays;
            if (q > h.r + 3.2) continue;
            double aside = Math.abs(Math.IEEEremainder(a, bay)) * h.r;
            // What bears it where neither the hill nor the last one's roof does: a drum with blind arches.
            int ground = dug(px, pz);
            boolean borne = on != null && from(on, cx, cz) < on.r - 0.5;
            int low = borne ? h.floor : Math.min(h.floor, ground - 2);
            if (q <= round) for (int y = low; y <= h.floor; y++) {
                boolean niche = q > round - 1.7 && aside < 1.6 && h.floor - y > 3 && h.floor - y < 11 && y > ground + 1;
                if (niche || y < h.floor && gone(h, cx, cz, y, 5) && q > h.r - 8 && y > sea + 3) continue;
                pile.put(px, y, pz, y == h.floor && q < h.r - 3 ? noise.hash(px, pz, 908) < 0.75 ? WALL[0] : WALL[3] : y > sea - 2 && y <= sea + 1 && noise.hash(px, pz + y, 909) < 0.6 ? WEED : wall(noise, px, y, pz));
            }
            boolean kept = next != null && (Math.hypot(u(cx, cz) - land[0], v(cx, cz) - land[1]) < 5 || beside(cx, cz, land, next) < 2.4);
            for (int up = 1; up <= STEP + 3; up++) {
                int y = h.floor + up;
                BlockState state = null;
                boolean cut = gone(h, cx, cz, y, i > 3 ? -2 : 0);
                if (up <= STEP && q <= round && q > h.r - 3) {
                    double top = 7.5 + Math.sqrt(Math.max(0, 1.95 * 1.95 - aside * aside));
                    if (aside < 1.95 && up < top) state = AIR;
                    else if (!cut) state = up == 9 && q > round - 1 ? PALE : up == STEP - 1 ? TRIM : wall(noise, px, y, pz);
                } else if (up < STEP && q <= h.r - 3) {
                    state = AIR;
                    // Two rings of pillars.
                    for (double at : new double[]{0.36, 0.68}) { int n = at < 0.5 ? 7 : 12; double t = Math.abs(Math.IEEEremainder(a + at, 2 * Math.PI / n)) * at * h.r; if (Math.hypot(t, q - at * h.r) < (up < 2 || up > STEP - 3 ? 1.7 : 1.15) && !cut) state = up == 1 || up == STEP - 2 ? TRIM : wall(noise, px, y, pz); }
                }
                if (up == STEP && q <= h.r - 2.5 && (kept || !gone(h, cx, cz, y, 4))) state = noise.hash(px, pz, 910) < 0.6 ? WALL[0] : noise.even(px, pz, 5, 911) > 0.62 ? WEED : WALL[1];
                // A skirt of tile about the eaves.
                double t = (up - (STEP - 2)) / 4.0;
                if (state == null && t >= 0 && t <= 1 && q <= h.r + 3 - 4.6 * t && q > h.r + 0.8 - 4.6 * t && !cut && wear(px, y, pz) < 0.62) state = tile(noise, px, y, pz);
                if (state != null) pile.put(px, y, pz, state);
            }
        }
        // The same things in the same places, on every floor.
        for (int k = 0; k < 6; k++) {
            double a = 0.5 * (k - 2.5), d = 0.83 * h.r;
            double[] p = at(h.u + d * Math.cos(a), h.v + d * Math.sin(a));
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            BlockState what = switch (k) { case 0 -> named("pink_carpet"); case 1 -> Blocks.BARREL.defaultBlockState(); case 2 -> i == halls.size() - 1 ? GLOW : named("chiseled_sandstone"); case 3 -> named("bookshelf"); case 4 -> named("pink_wool"); default -> Blocks.DECORATED_POT.defaultBlockState(); };
            if (k != 1 && pile.solid(px, h.floor, pz) && !gone(h, p[0], p[1], h.floor, 0)) pile.put(px, h.floor + 1, pz, what);
        }
        double[] f = at(h.u + 0.5 * h.r, h.v - 0.42 * h.r);
        if (i % 2 == 0) Guards.flag(pile, (int) Math.floor(f[0]), h.floor + 1, (int) Math.floor(f[1]), 4, WHOSE.colors, City.facing(up + Math.PI));
    }

    /** Blocks aside of the way over the roof from a stair's head to the next hall. */
    private double beside(double cx, double cz, double[] from, Hall to) {
        double du = to.u - from[0], dv = to.v - from[1], n = Math.hypot(du, dv), pu = u(cx, cz) - from[0], pv = v(cx, cz) - from[1], along = (pu * du + pv * dv) / n;
        return along < 0 || along > n ? 1e9 : Math.abs(-pu * dv + pv * du) / n;
    }

    /** Along the wall inside, from the back round to where the roof is still open to the sky. */
    private void stair(Masonry pile, Hall h, Hall next) {
        double mid = h.r - 5.4, turn = STEP / (0.5 * mid);
        double[] m = at(h.u, h.v);
        List<int[]> steps = new ArrayList<>();
        for (int up = 1; up <= STEP; up++) for (double t = up - 1.08; t <= up + 0.08; t += 0.08) for (double d = h.r - 7.2; d < h.r - 3; d += 0.4) {
            double a = h.out - h.hand * turn * (1 - t / STEP), cx = h.u + d * Math.cos(a), cz = h.v + d * Math.sin(a);
            double[] p = at(cx, cz);
            steps.add(new int[]{(int) Math.floor(p[0]), h.floor + up, (int) Math.floor(p[1])});
        }
        for (int[] s : steps) for (int k = 1; k <= 4; k++) { BlockState there = pile.get(s[0], s[1] + k, s[2]); if (there != null && !there.isAir()) pile.put(s[0], s[1] + k, s[2], AIR); }
        for (int[] s : steps) {
            pile.put(s[0], s[1], s[2], wall(noise, s[0], s[1], s[2]));
            // Solid below, so that it still stands where the wall beside it does not.
            for (int y = s[1] - 1; y > h.floor && (s[1] - y < 2 || s[1] - h.floor < 6); y--) if (!pile.solid(s[0], y, s[2])) pile.put(s[0], y, s[2], wall(noise, s[0], y, s[2]));
        }
        // From its head over the roof into the next: nothing in the way.
        double[] from = landing(h);
        double du = next.u - from[0], dv = next.v - from[1], n = Math.hypot(du, dv);
        for (double t = 0; t < n - 0.55 * next.r; t += 0.4) for (double o = -1.4; o <= 1.4; o += 0.4) {
            double[] p = at(from[0] + du * t / n - dv * o / n, from[1] + dv * t / n + du * o / n);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!pile.solid(px, next.floor, pz)) pile.put(px, next.floor, pz, wall(noise, px, next.floor, pz));
            for (int k = 1; k <= 4; k++) { BlockState there = pile.get(px, next.floor + k, pz); if (there != null && !there.isAir()) pile.put(px, next.floor + k, pz, AIR); }
        }
    }

    /** Lengths of wall in the shallows, still curved. */
    private void fallen(Masonry pile, RandomSource r) {
        Hall h = halls.getFirst();
        for (int n = 6 + r.nextInt(4); n > 0; n--) {
            double a = Math.PI + 0.75 * r.nextGaussian(), d = h.r + 4 + 26 * r.nextDouble(), wide = 13 + 7 * r.nextDouble(), arc = 0.35 + 0.35 * r.nextDouble(), to = r.nextDouble() * 2 * Math.PI, tilt = 0.2 + 0.5 * r.nextDouble();
            double[] m = at(h.u + d * Math.cos(a), h.v + d * Math.sin(a));
            if (off(m[0], m[1]) < 3) continue;
            int foot = dug((int) Math.floor(m[0]), (int) Math.floor(m[1]));
            for (double t = -arc; t <= arc; t += 0.4 / wide) for (double s = 0; s < 11; s += 0.45) for (double e = 0; e < 2.4; e += 0.5) {
                double side = (wide - e) * Math.sin(t), rise = (wide - e) * Math.cos(t) - wide * Math.cos(arc), px = m[0] + side * Math.cos(to) - s * Math.sin(to) * Math.cos(tilt), pz = m[1] + side * Math.sin(to) + s * Math.cos(to) * Math.cos(tilt), y = foot + rise + s * Math.sin(tilt);
                if (wear(px, y, pz) > 0.7) continue;
                int bx = (int) Math.floor(px), by = (int) Math.floor(y), bz = (int) Math.floor(pz);
                pile.put(bx, by, bz, by <= sea + 1 && noise.hash(bx, bz + by, 912) < 0.4 ? WEED : wall(noise, bx, by, bz));
            }
        }
    }

    /** What the old world left: one tower of a bridge, two legs and what tied them, and an end of its cable. */
    private void tower(Masonry pile) {
        double tall = 62 + 20 * noise.hash(x, z, 913);
        int foot = dug((int) Math.floor(tower[0]), (int) Math.floor(tower[1])) - 2;
        double top = sea + tall, lean = 5;
        double[][] leg = new double[2][];
        for (int s = 0; s < 2; s++) {
            double o = (s * 2 - 1) * 6.5, ox = -o * Math.sin(up), oz = o * Math.cos(up);
            leg[s] = new double[]{tower[0] + ox, tower[1] + oz};
            Kigume.tube(pile, new double[]{leg[s][0], foot, leg[s][1]}, new double[]{leg[s][0] + lean * Math.cos(up + 1), top - 9 * s, leg[s][1] + lean * Math.sin(up + 1)}, 2.1, RED, false);
        }
        for (double y : new double[]{6, 0.33 * tall, 0.6 * tall, 0.82 * tall}) {
            double t = (sea + y - foot) / (top - foot), dx = lean * t * Math.cos(up + 1), dz = lean * t * Math.sin(up + 1);
            Kigume.tube(pile, new double[]{leg[0][0] + dx, sea + y, leg[0][1] + dz}, new double[]{leg[1][0] + dx, sea + y, leg[1][1] + dz}, 1.5, RED, false);
        }
        double[] a = {leg[0][0] + lean * Math.cos(up + 1), top, leg[0][1] + lean * Math.sin(up + 1)};
        for (double t = 0; t < 1; t += 0.06) {
            double[] b = {a[0] + 2.4 * Math.sin(up), a[1] - 2.6 + 1.9 * t, a[2] - 2.4 * Math.cos(up)};
            Kigume.tube(pile, a, b, 0.8, named("waxed_exposed_copper"), false);
            a = b;
        }
    }

    /** Servants who still keep each to its floor, archers on two of them, the captain with the hoard at the top, one giant at the bottom; and in the water, a rider. */
    private void guards(Masonry pile, RandomSource r) {
        for (int i = 0; i < halls.size(); i++) {
            Hall h = halls.get(i);
            double[] p = at(h.u + 0.52 * h.r, h.v + 0.15 * h.r * h.hand);
            boolean last = i == halls.size() - 1;
            int[] weights = i == 0 ? new int[]{0, 0, 0, 1} : last ? new int[]{0, 0, 1, 0} : i % 2 == 1 ? new int[]{3, 1, 0, 0} : new int[]{1, 2, 0, 0};
            WHOSE.keepers(pile, (int) Math.floor(p[0]), h.floor + 1, (int) Math.floor(p[1]), i == 0 || last ? 1 : 3 + r.nextInt(2), i == 0 || last ? 1 : 2, weights);
            if (last) { double[] c = at(h.u + 0.8 * h.r, h.v + 3); chest(pile, r, (int) Math.floor(c[0]), h.floor + 1, (int) Math.floor(c[1]), "hoard"); }
        }
        Hall low = halls.getFirst();
        for (double d = 8; d < 90; d += 4) {
            double[] p = at(low.u - low.r - d, 8 * Math.sin(d));
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), bed = dug(px, pz);
            if (!wet(p) || bed > sea - 5 || pile.get(px, sea - 3, pz) != null) continue;
            CompoundTag shell = new CompoundTag();
            shell.putString("id", "minecraft:zombie_nautilus");
            shell.putBoolean("PersistenceRequired", true);
            ListTag riders = new ListTag();
            riders.add(WHOSE.standing("archer"));
            shell.put("Passengers", riders);
            pile.live(px, sea - 3, pz, shell);
            break;
        }
    }
}
