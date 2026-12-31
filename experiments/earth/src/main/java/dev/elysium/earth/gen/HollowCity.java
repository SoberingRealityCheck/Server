package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The city of the families that hid ({@link Bielden}), which is no town but four: each kin walled in its own stretch of the hollow, back to
 * back against the one mine they shared, with a gate toward the others that was barred more often than not. Along each runs a road with
 * thin towers and log houses beside it, and behind those the plots, one narrow terrace over the other up to the wall.
 *
 * <p>The land draws it: the arms go where the ground is easiest. The seed draws who built in stone and who in logs, and how each kin fared.
 */
final class HollowCity extends City {
    private static final int ARMS = 4;
    private static final double HALF = 47, YARD = 104;
    private static final BlockState LOG = named("dark_oak_log"), SPRUCE = named("spruce_log"), BOARD = named("dark_oak_planks"), PALE = named("spruce_planks"), MOSS = named("moss_block"), GRAVEL = Blocks.GRAVEL.defaultBlockState(), COAL = named("coal_ore"), HAY = Blocks.HAY_BLOCK.defaultBlockState(),
            TURF = named("grass_block");
    private static final String[] CROPS = {"potatoes", "wheat", "beetroots", "potatoes", "carrots"}, DYES = {"brown_carpet", "gray_carpet", "green_carpet", "red_carpet"};

    private final Bielden mine;
    private final double[] arm = new double[ARMS], reach = new double[ARMS], fortune = new double[ARMS];
    private final double way;
    private final List<double[]> posts = new ArrayList<>();

    HollowCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, seed, gloom, noise, decay, land);
        RandomSource r = RandomSource.create(seed ^ 0x484F4C4C4F57L);
        // Four ways out, no two alike: the turn that suits the land, and then each a little to its own side.
        double kindest = 1e9, turn = 0;
        for (int k = 0; k < 24; k++) { double sum = 0; for (int i = 0; i < ARMS; i++) sum += hard(k * Math.PI / 48 + i * Math.PI / 2); if (sum < kindest) { kindest = sum; turn = k * Math.PI / 48; } }
        for (int i = 0; i < ARMS; i++) {
            double best = 1e9;
            for (double o = -0.3; o <= 0.31; o += 0.06) { double a = turn + i * Math.PI / 2 + o, h = hard(a) + 3 * r.nextDouble(); if (h < best) { best = h; arm[i] = a; } }
            double whole = 268 + 52 * r.nextDouble(), d = 110, last = eased().applyAsDouble(at(arm[i], d)[0], at(arm[i], d)[1]);
            for (; d < whole; d += 8) { double[] p = at(arm[i], d + 8); double h = eased().applyAsDouble(p[0], p[1]); if (Math.abs(h - last) > 7.5) break; last = h; }
            reach[i] = Math.max(150, d);
            fortune[i] = 0.2 + 0.6 * r.nextDouble();
        }
        int first = 0;
        for (int i = 1; i < ARMS; i++) if (reach[i] - 2 * hard(arm[i]) > reach[first] - 2 * hard(arm[first])) first = i;
        way = arm[first];
        mine = new Bielden(x, z, seed, gloom, noise, decay, land, way);
        heart = mine;
        kingdom = Bielden.WHOSE;
        stone = mine.stone;
        for (int i = 0; i < rim.length; i++) rim[i] = line(i * 2 * Math.PI / rim.length);
        streets();
        walls(r);
        plots(r);
        fields();
    }

    // The plan ----------------------------------------------------------------------------------

    /** The steepest a way out gets, and how much it climbs. */
    private double hard(double a) {
        double worst = 0, sum = 0, last = eased().applyAsDouble(at(a, 60)[0], at(a, 60)[1]);
        for (double d = 72; d < 310; d += 12) { double[] p = at(a, d); double h = eased().applyAsDouble(p[0], p[1]); worst = Math.max(worst, Math.abs(h - last)); sum += Math.abs(h - last); last = h; }
        return worst + 0.12 * sum;
    }
    private double from(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }
    private double bearing(double px, double pz) { return Math.atan2(pz - z - 0.5, px - x - 0.5); }
    /** The wall about the yard and along both sides of every arm, with round ends. */
    private double line(double a) {
        double best = YARD + 4 * Math.sin(3 * a + arm[0]);
        for (int i = 0; i < ARMS; i++) {
            double off = turned(a, arm[i]), sin = Math.sin(off), cos = Math.cos(off), c = reach[i] - HALF;
            if (cos <= 0) continue;
            double side = HALF / Math.max(1e-6, sin), d = side * cos < c ? side : c * cos + Math.sqrt(Math.max(0, HALF * HALF - c * c * sin * sin));
            if (c * sin < HALF || side * cos < c) best = Math.max(best, d);
        }
        return best;
    }
    private int arm(double px, double pz) { int best = 0; double a = bearing(px, pz); for (int i = 1; i < ARMS; i++) if (turned(a, arm[i]) < turned(a, arm[best])) best = i; return best; }
    /** Blocks beside the road of the nearest arm. */
    private double beside(double px, double pz) { double a = turned(bearing(px, pz), arm[arm(px, pz)]); return from(px, pz) * Math.sin(Math.min(a, Math.PI / 2)); }
    private double[] on(int i, double d, double off) { double c = Math.cos(arm[i]), s = Math.sin(arm[i]); return new double[]{x + 0.5 + d * c - off * s, z + 0.5 + d * s + off * c}; }
    private double bend(int i, double d) { return 4 * Math.sin(d / 34 + 2 * i) * Math.clamp((d - 100) / 30, 0, 1); }
    @Override protected double uneven() { return 4.2; }

    private void streets() {
        for (int i = 0; i < ARMS; i++) {
            double end = reach[i] + (arm[i] == way ? 14 : -26);
            for (double d = 34; d < end; d += 5) street(arm[i] == way ? 2.3 : 1.7, on(i, d, bend(i, d)), on(i, d + 5, bend(i, d + 5)));
        }
        // Round the yard, from kin to kin.
        for (double a = 0; a < 2 * Math.PI; a += 0.05) street(1.5, at(a, 92 + 2 * Math.sin(4 * a)), at(a + 0.05, 92 + 2 * Math.sin(4 * a + 0.2)));
    }
    @Override protected boolean open(double px, double pz) { return from(px, pz) > 116; }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        for (int i = 0; i < ARMS; i++) {
            boolean road = arm[i] == way;
            // Each kin's hold, at the far end of its own.
            double d = reach[i] - 16, wide = 8.6 + 1.6 * r.nextDouble(), whole = Math.min(1, 0.3 + fortune[i] + 0.2 * r.nextDouble()), off = road ? 17 : 0;
            double[] p = on(i, d, off);
            // No higher than one turn of the stair goes.
            int foot = floor(p[0], p[1]), high = Math.min(16 + r.nextInt(9), (int) (3.5 * (wide - 3.6)));
            double door = road ? arm[i] - Math.PI / 2 : arm[i] + Math.PI;
            posts.add(new double[]{p[0], p[1], wide, foot, door});
            long hood = r.nextLong();
            part("hold", p[0], p[1], wide + 6, foot + high + 34, w -> { drum(w, p[0], p[1], foot, wide, high, 0.62, door, door + 4 / wide, whole); if (whole > 0.72) roof(w.pile(), p[0], foot + high, p[1], wide, RandomSource.create(hood)); });
            marks.putIfAbsent("hold", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
            // And its bar against the rest.
            int which = i;
            double[] m = on(i, 113, 0);
            part("bar", m[0], m[1], 54, (int) Math.max(floor(on(i, 113, 40)[0], on(i, 113, 40)[1]), Math.max(floor(m[0], m[1]), floor(on(i, 113, -40)[0], on(i, 113, -40)[1]))) + 18, w -> bar(w, which));
        }
        double[] g = at(way, rim(way)), in = at(way, rim(way) - 8);
        part("gate", g[0], g[1], 14, floor(g[0], g[1]) + 24, w -> { opening(w, at(way, rim(way)), way, true); double[] p = at(way, rim(way) - 13); int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])}; keepers(w.pile(), at, dug(at[0], at[1]) + 1, 4, 2, new int[]{3, 1, 1, 0}); });
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], b = a + Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI);
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = {(p[0] + q[0]) / 2, (p[1] + q[1]) / 2};
            double half = Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 4;
            part("wall", m[0], m[1], half + 2, (int) Math.max(floor(m[0], m[1]), Math.max(floor(p[0], p[1]), floor(q[0], q[1]))) + 20, w -> rampart(w.pile(), m, half));
        }
    }

    /** Dry stone, higher where a kin did well, and stakes along it where it did not trust to stone. */
    private void rampart(Masonry pile, double[] m, double half) {
        for (int px = (int) (m[0] - half); px <= m[0] + half; px++) for (int pz = (int) (m[1] - half); pz <= m[1] + half; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz);
            if (Math.hypot(cx - m[0], cz - m[1]) > half || in < -2.4 || in > 1.8 || way(cx, cz) < 1 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            stones(pile, px, pz, in, 5.5 + 5 * fortune[arm(cx, cz)]);
        }
    }
    private void stones(Masonry pile, int px, int pz, double in, double high) {
        double cx = px + 0.5, cz = pz + 0.5, left = noise.even(cx, cz, 21, 1190), stands = (left < 0.3 ? high * (0.1 + 2.2 * left) : high) + 1.4 * (noise.hash(px, pz, 1191) - 0.5);
        int foot = dug(px, pz), level = floor(cx, cz);
        for (int y = Math.min(foot, level) - 2; y <= level + stands; y++) { double h = y - level; if (Math.abs(in + 0.3) < 2.1 - 0.09 * Math.max(0, h)) pile.put(px, y, pz, noise.hash(px * 3L + y, pz, 1192) < 0.13 ? MOSS : wall(px, y, pz)); }
        if (in < -0.2 && in > -1.3 && left > 0.36 && noise.hash(px, pz, 1193) < 0.6) for (int k = 1; k <= 3 + (int) (2.5 * noise.hash(px, pz, 1194)); k++) pile.put(px, level + (int) Math.floor(stands) + k, pz, LOG);
    }
    /** Across an arm, where it meets the yard. */
    private void bar(Work w, int i) {
        double[] m = on(i, 113, 0);
        for (int px = (int) m[0] - 54; px <= m[0] + 54; px++) for (int pz = (int) m[1] - 54; pz <= m[1] + 54; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, c = Math.cos(arm[i]), s = Math.sin(arm[i]), u = (cx - m[0]) * c + (cz - m[1]) * s, v = -(cx - m[0]) * s + (cz - m[1]) * c, bow = u - v * v / 120;
            if (Math.abs(v) > 50 || Math.abs(bow) > 2.4 || in(cx, cz) < 1 || way(cx, cz) < 1) continue;
            stones(w.pile(), px, pz, -bow, 4.5 + 4 * fortune[i]);
        }
        double[] p = on(i, 113, bend(i, 113));
        opening(w, p, arm[i], false);
        double[] q = on(i, 122, bend(i, 122));
        int[] at = {(int) Math.floor(q[0]), (int) Math.floor(q[1])};
        if (arm[i] != way) keepers(w.pile(), at, dug(at[0], at[1]) + 1, 3, 2, new int[]{2, 1, 0, 0});
    }
    /** Two thin towers, close, with a covered bridge from one to the other: whoever came in did so under it. */
    private void opening(Work w, double[] m, double a, boolean great) {
        double c = Math.cos(a), s = Math.sin(a), wide = great ? 3.8 : 3;
        int foot = floor(m[0], m[1]), high = great ? 13 : 9;
        for (int g = -1; g <= 1; g += 2) {
            double cx = m[0] - 6.6 * g * s, cz = m[1] + 6.6 * g * c;
            int tall = g > 0 || great ? high : high - 3 - w.r().nextInt(4);
            for (int px = (int) cx - 6; px <= cx + 6; px++) for (int pz = (int) cz - 6; pz <= cz + 6; pz++) for (int y = Math.min(foot, dug(px, pz)) - 2; y <= foot + tall; y++) {
                double q = Math.hypot(px + 0.5 - cx, pz + 0.5 - cz), side = wide * (1.12 - 0.02 * Math.max(0, y - foot));
                if (q < side && Math.abs(-(px + 0.5 - m[0]) * s + (pz + 0.5 - m[1]) * c) > 2.6) w.pile().put(px, y, pz, q < side - 1.6 && y > foot ? AIR : wall(px, y, pz));
            }
            if (tall == high) Bielden.hood(w.pile(), cx, foot + tall, cz, wide - 0.6, w.r(), false);
        }
        for (double v = -5; v <= 5; v += 0.5) for (double u = -1.6; u <= 1.6; u += 0.5) {
            int px = (int) Math.floor(m[0] + u * c - v * s), pz = (int) Math.floor(m[1] + u * s + v * c);
            if (noise.even(px, pz, 3, 1195) > 0.72) continue;
            if (w.pile().get(px, foot + 6, pz) == null) w.pile().put(px, foot + 6, pz, BOARD);
            if (great && Math.abs(u) > 1.2 && w.pile().get(px, foot + 7, pz) == null) w.pile().put(px, foot + 7, pz, LOG);
        }
        for (int g = -1; g <= 1; g += 2) {
            int px = (int) Math.floor(m[0] - 5 * c - 5.5 * g * s), pz = (int) Math.floor(m[1] - 5 * s + 5.5 * g * c);
            if (great || g > 0) Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 4, colors(), facing(a));
        }
    }
    /** What is over a hold: the same dark hood, as wide as a house. */
    private void roof(Masonry pile, double cx, int foot, double cz, double wide, RandomSource r) {
        int n = (int) wide + 4;
        for (int px = (int) cx - n; px <= cx + n; px++) for (int pz = (int) cz - n; pz <= cz + n; pz++) {
            double q = Math.hypot(px + 0.5 - cx, pz + 0.5 - cz), a = Math.atan2(pz + 0.5 - cz, px + 0.5 - cx);
            for (int h = 1; h <= 20; h++) {
                double side = h < 5 ? 0 : (wide + 2.4) * Math.pow(Math.max(0, 1 - (h - 5) / 15.0), 0.85);
                BlockState state = null;
                if (h < 6 && q < wide - 0.6 && q > wide - 1.8 && Math.abs(Math.IEEEremainder(a, Math.PI / 5)) * q < 0.7) state = LOG;
                else if (h >= 5 && q < side && q > side - 1.7 && noise.even(px + h, pz, 5, 1196) < 0.72) state = r.nextInt(7) == 0 ? MOSS : r.nextInt(4) == 0 ? LOG : BOARD;
                if (state != null) pile.put(px, foot + h, pz, state);
            }
        }
    }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"moot house", "tally house", "coal store", "coal store", "smithy", "still", "still", "herb house", "weaver", "smokehouse", "smokehouse", "granary", "granary", "lamp maker", "still"};
        for (String of : works) for (int n = 0; n < 300; n++) {
            boolean hall = of.equals("moot house"), round = tower(of);
            double b = hall ? 7.4 : round ? 4.6 + 0.8 * r.nextDouble() : 5 + 0.6 * r.nextDouble(), a = hall ? 11.5 : round ? b : 7.6 + 1.4 * r.nextDouble();
            if (beside(r, r.nextInt(ARMS), hall || n < 60 ? 130 + 40 * r.nextDouble() : 120 + 190 * r.nextDouble(), 0, of, a, b, 0.55 + 0.45 * r.nextDouble())) break;
        }
        for (int n = 0; n < 5200; n++) {
            boolean stone = r.nextInt(5) < 2;
            double b = stone ? 3.3 + 0.9 * r.nextDouble() : 3.6 + 0.7 * r.nextDouble(), a = stone ? b : 5 + 1.7 * r.nextDouble();
            beside(r, r.nextInt(ARMS), 118 + 200 * r.nextDouble(), r.nextInt(2), stone ? "tower" : "home", a, b, -1);
        }
        for (Lot o : lots) {
            boolean round = tower(o.of());
            part(o.of().equals("tower") ? "home" : o.of(), o.x(), o.z(), 1.2 * o.reach() + 5, o.floor() + (round ? 44 : 18), w -> { if (round) keep(w, o); else cabin(w, o); });
            if (!o.of().equals("home") && !o.of().equals("tower")) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())});
        }
        lots.stream().filter(o -> (o.of().equals("home") || o.of().equals("tower")) && o.whole() > 0.35).limit(4).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        patrols(r, 125, 150);
    }
    private static boolean tower(String of) { return of.equals("tower") || of.equals("lamp maker") || of.equals("smokehouse"); }
    /** @param row 0 on the road, 1 behind those  @param whole or less than nothing for how its kin fared */
    private boolean beside(RandomSource r, int i, double d, int row, String of, double a, double b, double whole) {
        if (d > reach[i] - 12) return false;
        int out = r.nextBoolean() ? 1 : -1;
        double off = bend(i, d) + out * (b + 3.2 + r.nextDouble() + row * (11 + 2 * r.nextDouble()));
        double[] p = on(i, d, off);
        for (double[] o : posts) if (Math.hypot(p[0] - o[0], p[1] - o[1]) < o[2] + Math.max(a, b) + 4) return false;
        double w = whole >= 0 ? whole : fortune[i] + 0.9 * (r.nextDouble() - 0.5);
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), a, b, arm[i] + 0.25 * (r.nextDouble() - 0.5), arm[i] - out * Math.PI / 2, Math.clamp(w, 0.05, 1)), 1.3, 8);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return Bielden.masonry(noise, px, y, pz); }
    @Override protected BlockState paving(int px, int pz) { double one = noise.hash(px, pz, 1197); return one < 0.6 ? named("cobblestone") : one < 0.85 ? named("andesite") : GRAVEL; }
    @Override protected BlockState band() { return LOG; }
    @Override protected BlockState crest() { return LOG; }
    @Override protected Guards.Colors colors() { return Bielden.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Bielden.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "moot house", "smokehouse", "still" -> "kitchen"; default -> null; }; }

    /** A family's tower: one room below, and above it nothing but height. */
    private void keep(Work w, Lot o) {
        RandomSource r = w.r();
        int f = o.floor(), n = (int) o.b() + 5, high = (int) (o.of().equals("tower") ? (9 + 15 * r.nextDouble()) * (o.whole() < 0.4 ? 0.3 + o.whole() : 1) : 9);
        double leanX = 0.03 * r.nextGaussian(), leanZ = 0.03 * r.nextGaussian();
        boolean whole = o.whole() > 0.45;
        for (int y = Math.min(f, dug((int) o.x(), (int) o.z())) - 3; y <= f + high; y++) {
            double h = Math.max(0, y - f), side = o.b() * (1.05 - 0.4 * Math.pow(h / Math.max(18, high), 0.7)), cx = o.x() + leanX * h, cz = o.z() + leanZ * h;
            for (int px = (int) cx - n; px <= cx + n; px++) for (int pz = (int) cz - n; pz <= cz + n; pz++) {
                double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, q = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
                if (q > side || !whole && y > f + high - 5 * noise.even(px, pz, 3, 1198)) continue;
                BlockState state;
                if (y <= f) state = q < side - 1.3 ? BOARD : wall(px, y, pz);
                else if (q < side - 1.3) state = h == 5 && noise.hash(px, pz, 1199) < 0.75 ? BOARD : AIR;
                else if (h <= 3 && turned(a, o.door()) * q < 1.2 || h > 5 && Math.floorMod((int) h, 7) < 2 && turned(a, o.door() + 0.4 * h) * q < 0.6) state = AIR;
                else state = noise.hash(px * 3L + y, pz, 1200) < 0.1 ? MOSS : wall(px, y, pz);
                w.pile().put(px, y, pz, state);
            }
        }
        if (whole) Bielden.hood(w.pile(), o.x() + leanX * high, f + high, o.z() + leanZ * high, Math.max(1.8, o.b() * 0.6), r, false);
        furnish(w, o, 1.5);
    }
    /** Logs laid in a long round, a turf roof that has sunk in the middle, and a chimney of stone at one end. */
    private void cabin(Work w, Lot o) {
        RandomSource r = w.r();
        boolean home = o.of().equals("home");
        double a = o.a(), b = o.b(), rise = 0.95 * b;
        int f = o.floor(), eave = home ? 3 : 4, n = (int) (1.1 * a) + 4, end = r.nextBoolean() ? 1 : -1;
        for (int px = (int) o.x() - n; px <= o.x() + n; px++) for (int pz = (int) o.z() - n; pz <= o.z() + n; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = o.across(cx, cz), k = Math.pow(Math.pow(Math.abs(u) / a, 3) + Math.pow(Math.abs(v) / b, 3), 1 / 3.0), out = (k - 1) * b, to = Math.cos(o.turn() + Math.PI / 2 - o.door()) * v;
            if (out > 1.3) continue;
            if (k <= 1) for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && out < -1.05 ? home ? PALE : paving(px, pz) : wall(px, y, pz));
            for (int h = 1; h <= eave + rise + 1; h++) {
                double worn = 0.8 * wear(px, f + h, pz) + 0.05 * h, sag = 0.9 * Math.max(0, 1 - Math.abs(u) / (0.7 * a)), top = eave + (1 - Math.max(0, (Math.abs(v) + 0.25 * Math.max(0, Math.abs(u) - 0.6 * a)) / (b + 1.3))) * rise + 1 - sag;
                boolean gone = worn > 0.36 + 0.6 * o.whole();
                BlockState state = null;
                if (h <= eave && k <= 1) {
                    boolean door = to > 0 && Math.abs(u) < 1.3 && h <= 3, window = h == 2 && Math.abs(Math.abs(u) - 0.55 * a) < 0.6 && out > -1.05;
                    state = out < -1.05 || door || window ? AIR : gone ? null : (h & 1) == 0 ? SPRUCE.setValue(BlockStateProperties.AXIS, Math.abs(Math.cos(o.turn())) > 0.7 ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z) : LOG;
                } else if (h > eave && h <= top) state = h > top - 1.4 ? gone ? null : noise.hash(px, pz, 1201) < 0.55 ? h > top - 1 ? TURF : DIRT : BOARD : k < 1 && out > -1.05 && Math.abs(u) > 0.7 * a ? gone ? null : SPRUCE : AIR;
                if (state != null) w.pile().put(px, f + h, pz, state);
            }
        }
        if (o.whole() > 0.2) for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) { int[] p = spot(o, end * (a + 0.4) + i, j); int tall = (int) (eave + rise + 3 - (Math.abs(i) + Math.abs(j) > 1 ? 4 : 0)); for (int y = dug(p[0], p[1]) - 1; y <= f + tall; y++) w.pile().put(p[0], y, p[1], wall(p[0], y, p[1])); }
        furnish(w, o, 0.55 * b);
    }

    private void furnish(Work w, Lot o, double deep) {
        RandomSource r = w.r();
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, b = deep * back, a = tower(o.of()) ? 1.2 : 0.55 * o.a();
        switch (o.of()) {
            case "moot house" -> {
                for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.8, b), y, k == 0 ? named("lectern") : named(DYES[Math.floorMod(k, 4)]));
                int[] p = spot(o, a + 1, b * 0.5);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, 1, 0), y, 1, 1, new int[]{0, 0, 1, 0});
                keepers(w.pile(), spot(o, -5, 0), y, 3, 1, new int[]{3, 1, 0, 0});
            }
            case "tally house" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.6, b), y, k % 2 == 0 ? named("bookshelf") : named("lectern")); full(w, spot(o, a, 0), y); }
            case "coal store" -> { for (int k = -3; k <= 3; k++) for (int h = 0; h < 1 + r.nextInt(3); h++) set(w, spot(o, k * 1.3, b), y + h, r.nextInt(4) == 0 ? Blocks.COAL_BLOCK.defaultBlockState() : COAL); full(w, spot(o, a, 0), y); }
            case "smithy" -> { set(w, spot(o, 0, b), y, named("blast_furnace")); set(w, spot(o, 1.6, b), y, named("anvil")); set(w, spot(o, -1.6, b), y, named("grindstone")); full(w, spot(o, a, 0), y); }
            case "still" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.6, b), y, k == 0 ? named("smoker") : k % 2 == 0 ? BARREL : Blocks.CAULDRON.defaultBlockState()); full(w, spot(o, a, 0), y); }
            case "herb house" -> { set(w, spot(o, 0, b), y, named("composter")); for (int k = -2; k <= 2; k++) if (k != 0) set(w, spot(o, k * 1.5, b), y, k % 2 == 0 ? HAY : MOSS); full(w, spot(o, a, 0), y); }
            case "weaver" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.6, b), y, k % 2 == 0 ? named("loom") : named("brown_wool")); full(w, spot(o, a, 0), y); }
            case "granary" -> { for (int k = -3; k <= 3; k++) for (int h = 0; h < 1 + r.nextInt(2); h++) set(w, spot(o, k * 1.4, b), y + h, HAY); full(w, spot(o, a, 0), y); }
            case "smokehouse" -> { set(w, spot(o, 0, 0), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)); full(w, spot(o, a, b), y); }
            case "lamp maker" -> { set(w, spot(o, 0, b), y, named("crafting_table")); set(w, spot(o, a, b * 0.5), y, named("candle")); full(w, spot(o, -a, b * 0.5), y); }
            default -> {
                set(w, spot(o, -a, b), y, named(DYES[Math.floorMod(arm(o.x(), o.z()), 4)]));
                if (r.nextInt(3) > 0) set(w, spot(o, a, b), y, r.nextInt(3) == 0 ? named("crafting_table") : BARREL);
                if (r.nextInt(4) == 0) set(w, spot(o, 0, b), y, named("furnace"));
                if (r.nextInt(16) == 0) full(w, spot(o, a, -b * 0.6), y);
            }
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    // Ground ------------------------------------------------------------------------------------

    /** Three terraces on either side, along the wall. */
    private int bed(double cx, double cz) {
        double in = in(cx, cz), d = from(cx, cz);
        if (d < 124 || in < 4.5 || in > 23 || way(cx, cz) < 3 || beside(cx, cz) < 14) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < 2.5) return -1;
        for (double[] o : posts) if (Math.hypot(cx - o[0], cz - o[1]) < o[2] + 5) return -1;
        double k = (in + noise.at(cx, cz, 18, 1202)) / 6;
        return Math.abs(k - Math.rint(k)) > 0.36 ? -1 : 500 + (int) Math.rint(k) + 3 * arm(cx, cz);
    }
    private void fields() {
        int size = 28;
        for (int i = -WIDE; i < WIDE; i += size) for (int j = -WIDE; j < WIDE; j += size) {
            int px0 = x + i, pz0 = z + j;
            double mx = px0 + size / 2.0, mz = pz0 + size / 2.0;
            boolean any = false;
            for (int k = 0; k < 64 && !any; k++) any = bed(px0 + 2 + k % 8 * 3.4, pz0 + 2 + k / 8 * 3.4) >= 0;
            if (any) part("field", mx, mz, size * 0.72, floor(mx, mz) + 26, w -> grown(w, px0, pz0, size));
        }
    }
    private void grown(Work w, int px0, int pz0, int size) {
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int bed = bed(px + 0.5, pz + 0.5);
            if (bed < 0) continue;
            BlockState on = cover(px, pz);
            double one = noise.hash(px, pz, 1203);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.3 && on == null) w.pile().put(px, dug(px, pz) + 1, pz, named("short_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed, CROPS.length)]);
            crop = crop.is(Blocks.BEETROOTS) ? crop.setValue(BlockStateProperties.AGE_3, Math.min(3, (int) (1 + 3 * one))) : crop.setValue(BlockStateProperties.AGE_7, Math.min(7, (int) (3 + 6 * one)));
            w.pile().put(px, dug(px, pz) + 1, pz, crop);
        }
    }
    @Override protected double dig(double px, double pz, double height) {
        for (double[] o : posts) { double q = Math.hypot(px - o[0], pz - o[1]) - o[2]; if (q < 12) { double t = Math.clamp((q - 4) / 8, 0, 1); height = o[3] * (1 - t) + height * t; } }
        return height;
    }
    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, a = Math.atan2(cz - z, cx - x), q = Math.hypot(cx - x, cz - z), off = turned(a, way) * q, past = q - rim(way);
        double road = past > -20 && turned(a, way) < 1 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 1204)) / 9, (past - 30) / 16) : 1;
        // The woods come close up to the walls here.
        return Math.clamp(Math.min(road, in(cx, cz) > -3 ? 0 : Math.min(1, (-in(cx, cz) - 3) / 7)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 1205) + 0.45 * noise.hash(px, pz, 1206);
        if (in < -8 && w >= 0) return null;
        BlockState own = mine.cover(px, pz);
        if (w < 0 && from(cx, cz) > 28) return mix < 0.4 ? GRAVEL : mix < 0.62 ? named("cobblestone") : mix < 0.85 ? DIRT : named("mossy_cobblestone");
        if (own != null) return own;
        if (bed(cx, cz) >= 0) return mix < 0.62 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return w < 2.5 && mix < 0.45 ? DIRT : mix < 0.1 ? MOSS : mix < 0.18 ? DIRT : null;
    }
}
