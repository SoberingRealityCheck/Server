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
 * The city of the toll takers, round their locked harbor ({@link Kuparsaar}): a star with a fort in every point, streets in rings about the
 * water, and a bar across each street that leads out of one ring into the next. They lived under their old boats, keel up on walls of
 * stone. Smelters stand among them, and in the points, under the forts, is what little they grew for themselves.
 *
 * <p>The seed turns nothing about the star, since the canal does, but draws who lived where, which boats have rotted and what has fallen.
 */
final class StarCity extends City {
    private static final int DRY = Integer.MIN_VALUE, POINTS = 7;
    private static final double[] RINGS = {108, 141, 174, 207};
    private static final BlockState SEAM = Kuparsaar.SEAM, LAMP = named("lantern"), CHAIN = named("iron_chain"), POST = named("stripped_spruce_log"), BOARD = named("spruce_planks"), GRAVEL = Blocks.GRAVEL.defaultBlockState(), ORE = named("raw_copper_block"),
            HAY = Blocks.HAY_BLOCK.defaultBlockState();
    private static final String[] CROPS = {"wheat", "potatoes", "beetroots", "potatoes"};

    private final Kuparsaar harbor;
    private final DoubleBinaryOperator wet;
    private final double up, way;
    private final List<double[]> posts = new ArrayList<>();

    StarCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, DoubleBinaryOperator water) {
        super(x, z, seed, gloom, noise, decay, land);
        wet = remembered(x, z, WIDE + 20, water);
        RandomSource r = RandomSource.create(seed ^ 0x5354415243495459L);
        // The canal goes the shortest way out.
        double kindest = -1e9, best = 0;
        for (int k = 0; k < 72; k++) {
            double a = k * Math.PI / 36, good = 0;
            for (double d = 80; d <= 320; d += 10) for (int s = -1; s <= 1; s++) { double[] p = at(a + Math.PI + 0.12 * s, d); good += wet(p[0], p[1]) ? 1.5 - d / 320 : 0; }
            if (good > kindest) { kindest = good; best = a; }
        }
        up = best;
        harbor = new Kuparsaar(x, z, seed, gloom, noise, decay, land, wet, up);
        heart = harbor;
        kingdom = Kuparsaar.WHOSE;
        stone = harbor.stone;
        reachOut(112, a -> { double d = 90; while (d < 322 && !wet(at(a, d)[0], at(a, d)[1]) && !wet(at(a, d + 14)[0], at(a, d + 14)[1])) d += 2; return Math.max(112, d); });
        for (int i = 0; i < rim.length; i++) rim[i] = Math.min(rim[i], star(i * 2 * Math.PI / rim.length));
        // The road comes in at the notch with the easiest ground.
        double easy = 1e9, road = up;
        for (int k = 1; k < POINTS; k++) {
            double a = up + Math.PI + k * 2 * Math.PI / POINTS, worst = 2 * r.nextDouble();
            if (rim(a) < 200) continue;
            for (double d = 100; d < rim(a) + 16; d += 6) { double[] p = at(a, d), q = at(a, d + 6); worst = Math.max(worst, Math.abs(eased().applyAsDouble(p[0], p[1]) - eased().applyAsDouble(q[0], q[1]))); }
            if (worst < easy) { easy = worst; road = a; }
        }
        way = road;
        streets();
        walls(r);
        plots(r);
        fields();
    }

    // The plan ----------------------------------------------------------------------------------

    private boolean wet(double px, double pz) { return wet.applyAsDouble(px, pz) > -1000; }
    private double from(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }
    private double bearing(double px, double pz) { return Math.atan2(pz - z - 0.5, px - x - 0.5); }
    /** The star: a notch where the canal goes out, and a point across from it. */
    private double star(double a) { double t = (a - up - Math.PI) / (2 * Math.PI / POINTS); return 226 + 92 * Math.pow(2 * Math.abs(t - Math.rint(t)), 1.15); }
    private double point(int k) { return up + Math.PI + (k + 0.5) * 2 * Math.PI / POINTS; }
    @Override protected double steepest() { return 5; }
    @Override protected double uneven() { return 3.6; }
    @Override protected java.util.function.IntBinaryOperator flooded() { return harbor::sea; }
    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (wet(cx, cz)) return natural;
        // By the water the harbor's own word goes, also beyond the wall.
        return harbor.canal(cx, cz) || from(cx, cz) < Kuparsaar.POOL + 4 ? harbor.ground(px, pz, natural) : super.ground(px, pz, natural);
    }
    private boolean canalside(double px, double pz, double room) { return harbor.u(px, pz) < 0 && Math.abs(harbor.v(px, pz)) < Kuparsaar.CANAL + room; }

    private void lane(double half, double[] p, double[] q) { if (in(p[0], p[1]) > 10 && in(q[0], q[1]) > 10 && from(q[0], q[1]) > 88 && !wet(p[0], p[1]) && !wet(q[0], q[1]) && !canalside(p[0], p[1], 5) && !canalside(q[0], q[1], 5)) street(half, p, q); }
    private void streets() {
        street(2.4, at(way, rim(way) + 15), at(way, rim(way) - 14));
        for (double d = rim(way) - 14; d > 91; d -= 6) lane(2.4, at(way, d), at(way, Math.max(90, d - 6)));
        for (double ring : RINGS) for (double a = 0; a < 2 * Math.PI; a += 0.03) lane(ring == RINGS[1] ? 2.1 : 1.6, at(a, ring + 2 * Math.sin(5 * a)), at(a + 0.03, ring + 2 * Math.sin(5 * a + 0.15)));
        // On from the innermost ring to the causeway, wherever that is.
        int[] foot = harbor.approach();
        double[] f = {foot[0] + 0.5, foot[1] + 0.5};
        double a = bearing(f[0], f[1]);
        lane(2.2, f, at(a, RINGS[0] + 2 * Math.sin(5 * a)));
        for (int k = 0; k < POINTS; k++) for (double d = 90; d < 292; d += 6) lane(1.6, at(point(k) + 0.03 * Math.sin(d / 28 + k), d), at(point(k) + 0.03 * Math.sin((d + 6) / 28 + k), d + 6));
    }
    @Override protected boolean open(double px, double pz) { return from(px, pz) > 95 && !canalside(px, pz, 5); }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        for (int k = 0; k < POINTS; k++) {
            double a = point(k), wide = 9.4 + 1.6 * r.nextDouble(), whole = 0.35 + 0.65 * r.nextDouble(), d = rim(a) - 5;
            double[] p = at(a, d);
            if (wet(p[0], p[1]) || rim(a) < 190) continue;
            int foot = floor(p[0], p[1]), high = 13 + r.nextInt(6);
            posts.add(new double[]{p[0], p[1], wide, foot, a});
            part("fort", p[0], p[1], wide + 6, foot + high + 14, w -> { drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, whole); skirt(w, p[0], p[1], foot + high - 3, wide, whole); });
            marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        double[] g = at(way, rim(way)), in = at(way, rim(way) - 8);
        part("gate", g[0], g[1], 15, floor(g[0], g[1]) + 24, this::gate);
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], span = Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI), b = a + span;
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = at(a + span / 2, rim(a + span / 2));
            part("wall", m[0], m[1], Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 9, (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(q[0], q[1])) + 20, w -> rampart(w.pile(), a, span));
        }
        // The chain over the canal, between two posts of stone.
        double c = Math.min(harbor.mouth - 4, rim(up + Math.PI)), sag = 2 + 2 * r.nextDouble();
        double[] m = harbor.at(-c, 0);
        part("chain", m[0], m[1], 17, harbor.floor + 18, w -> chain(w, c, sag));
        // A bar on each way out from one ring to the next.
        for (int k = -1; k < POINTS; k++) for (int n = 0; n < 2; n++) {
            double a = k < 0 ? way : point(k) + 0.03 * Math.sin((n == 0 ? 157 : 190) / 28.0 + k), d = (RINGS[n + 1] + RINGS[n + 2]) / 2;
            double[] t = at(a, d);
            if (in(t[0], t[1]) < 16 || way(t[0], t[1]) > -1 || r.nextInt(5) == 0) continue;
            double left = r.nextDouble();
            part("toll", t[0], t[1], 8, floor(t[0], t[1]) + 14, w -> toll(w, t, a, left));
        }
    }

    /** Stone that leans in, a walk along it, and over the walk what is left of a ridge of copper, like a long keel. */
    private void rampart(Masonry pile, double from, double span) {
        double length = Math.abs(span) * rim(from + span / 2) * 1.2;
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) for (double off = -7; off <= 7; off += 0.5) {
            double[] p = at(from + span * t, rim(from + span * t) - off);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), here = bearing(cx, cz);
            if (Math.abs(in) > 4.6 || wet(cx, cz) || way(cx, cz) < 1 || canalside(cx, cz, 3) || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            double[] line = at(here, rim(here));
            int foot = dug(px, pz), level = floor(line[0], line[1]);
            double left = noise.even(cx, cz, 25, 1160), stands = (left < 0.34 ? 11 * (0.1 + 2 * left) : 99) + 3 * (noise.even(cx, cz, 4, 1161) - 0.5);
            for (int y = Math.min(foot, level) - 2; y <= level + 15; y++) {
                double h = y - level;
                if (h > stands) break;
                BlockState state = null;
                if (h <= 9) { if (in > -3.4 + 0.18 * Math.max(0, h) && in < 2.2) state = h == 9 && in < -0.8 ? SEAM : wall(px, y, pz); }
                else if (h <= 10.5 && in < -0.6 && in > -2) state = Math.floorMod((int) Math.floor(here * rim(here)), 6) < 4 ? wall(px, y, pz) : null;
                else if (h > 11 && Math.abs(Math.abs(in) - (4.4 - 1.05 * (h - 11))) < 0.75 && noise.even(px, pz, 5, 1162) < 0.5) state = Kuparsaar.copper(noise, px, y, pz);
                else if (h > 9 && h <= 12 && Math.floorMod((int) Math.floor(here * rim(here)), 8) == 0 && Math.abs(in - 1.6) < 0.6 && noise.even(px, pz, 5, 1162) < 0.55) state = POST;
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }
    /** A skirt of copper about a fort's head. */
    private void skirt(Work w, double cx, double cz, int foot, double wide, double whole) {
        int n = (int) wide + 5;
        for (int px = (int) cx - n; px <= cx + n; px++) for (int pz = (int) cz - n; pz <= cz + n; pz++) {
            double q = Math.hypot(px + 0.5 - cx, pz + 0.5 - cz);
            for (int k = 0; k <= 3; k++) if (q < wide + 3 - 0.8 * k && q > wide + 0.9 - 0.8 * k && wear(px, foot, pz) < 0.35 + 0.4 * whole && w.pile().get(px, foot + k, pz) == null) w.pile().put(px, foot + k, pz, Kuparsaar.copper(noise, px, foot + k, pz));
        }
    }
    /** The upturned bow of a ship, set on end over the road. */
    private void gate(Work w) {
        double[] m = at(way, rim(way));
        int foot = floor(m[0], m[1]);
        double c = Math.cos(way), s = Math.sin(way);
        for (int px = (int) m[0] - 14; px <= m[0] + 14; px++) for (int pz = (int) m[1] - 14; pz <= m[1] + 14; pz++) {
            double o = (px + 0.5 - m[0]) * c + (pz + 0.5 - m[1]) * s, q = -(px + 0.5 - m[0]) * s + (pz + 0.5 - m[1]) * c;
            if (Math.abs(q) > 10 || Math.abs(o) > 6) continue;
            for (int y = Math.min(dug(px, pz), foot) - 1; y <= foot + 20; y++) {
                double h = y - foot, inner = h < 9 ? 3.6 * Math.sqrt(Math.max(0, 1 - Math.pow(h / 9, 3))) + 0.3 : 0, outer = 8.6 * Math.sqrt(Math.max(0, 1 - Math.pow(Math.max(0, h) / 18.5, 2.4)));
                BlockState state = null;
                if (h <= 0) state = Math.abs(q) < 8.6 && Math.abs(o) < 5 ? h == 0 && Math.abs(q) < 3.6 ? paving(px, pz) : wall(px, y, pz) : null;
                else if (h < 9 && Math.abs(q) < inner) state = AIR;
                else if (Math.abs(q) < outer && Math.abs(o) < 4.6 - 0.12 * h) {
                    boolean plate = h > 7 || Math.abs(q) > outer - 1.5;
                    state = plate ? noise.even(px + 3.0 * y, pz, 4, 1163) < 0.66 ? Math.abs(q) < 0.8 ? SEAM : Kuparsaar.copper(noise, px, y, pz) : h < 8 ? wall(px, y, pz) : null : wall(px, y, pz);
                }
                if (state != null) w.pile().put(px, y, pz, state);
            }
        }
        for (int g = -1; g <= 1; g += 2) {
            int px = (int) Math.floor(m[0] - 8 * c - 6 * g * s), pz = (int) Math.floor(m[1] - 8 * s + 6 * g * c);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 4, colors(), facing(way));
        }
        double[] p = at(way, rim(way) - 14);
        int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), at, dug(at[0], at[1]) + 1, 4 + w.r().nextInt(2), 2, new int[]{2, 2, 1, 0});
    }
    private void chain(Work w, double d, double sag) {
        for (int g = -1; g <= 1; g += 2) {
            double[] p = harbor.at(-d, g * (Kuparsaar.CANAL + 2.6));
            int foot = dug((int) Math.floor(p[0]), (int) Math.floor(p[1]));
            for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) for (int y = Math.min(foot, harbor.sea) - 3; y <= foot + 9; y++) {
                double q = Math.hypot(i, j), wide = 2.6 - 0.09 * Math.max(0, y - foot) + (y > foot + 7 ? 1 : 0);
                if (q < wide) w.pile().put((int) Math.floor(p[0]) + i, y, (int) Math.floor(p[1]) + j, y == foot + 9 ? SEAM : wall((int) p[0] + i, y, (int) p[1] + j));
            }
            // It has come down on one side.
            if (g > 0) continue;
            for (double v = -Kuparsaar.CANAL - 1; v < 5; v += 0.5) {
                double[] q = harbor.at(-d, v);
                double t = (v + 8) / 13;
                int px = (int) Math.floor(q[0]), pz = (int) Math.floor(q[1]), y = (int) Math.floor(foot + 6 - (foot + 6 - harbor.sea + 1) * Math.pow(t, 0.7) + 0.0 * sag);
                if (y > harbor.sea && w.pile().get(px, y, pz) == null) for (int k = 0; k < 3; k++) if (w.pile().get(px, y + k, pz) == null) w.pile().put(px, y + k, pz, CHAIN);
            }
        }
    }
    /** Two posts, a beam with a lamp, and a copper box for the coin. */
    private void toll(Work w, double[] m, double a, double left) {
        double c = Math.cos(a), s = Math.sin(a);
        int foot = floor(m[0], m[1]);
        for (int g = -1; g <= 1; g += 2) {
            double px = m[0] - 4.4 * g * s, pz = m[1] + 4.4 * g * c;
            int high = left > 0.4 || g > 0 ? 6 : 2;
            for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) for (int y = Math.min(foot, dug((int) px + i, (int) pz + j)) - 1; y <= foot + high; y++) if (Math.hypot(i, j) < 1.7 - 0.06 * (y - foot)) w.pile().put((int) Math.floor(px) + i, y, (int) Math.floor(pz) + j, y == foot + high ? SEAM : wall((int) px + i, y, (int) pz + j));
        }
        if (left > 0.4) for (double q = -4.4; q <= 4.4; q += 0.5) for (int k = 0; k < 2; k++) {
            int px = (int) Math.floor(m[0] - q * s), pz = (int) Math.floor(m[1] + q * c), y = foot + 6 + k + (int) (1.6 * Math.cos(q / 3));
            w.pile().put(px, y, pz, Kuparsaar.copper(noise, px, y, pz));
            if (Math.abs(q) < 0.3 && k == 0) w.pile().put(px, y - 1, pz, LAMP.setValue(BlockStateProperties.HANGING, true));
        }
        int bx = (int) Math.floor(m[0] - 4.4 * s + 2.4 * c), bz = (int) Math.floor(m[1] + 4.4 * c + 2.4 * s), y = dug(bx, bz) + 1;
        if (w.pile().get(bx, y, bz) == null) { if (w.r().nextInt(3) == 0) store(w.pile(), w.r(), bx, y, bz, BARREL, "barrel", "elysium_atlas:chests/court/store"); else w.pile().put(bx, y, bz, named("waxed_exposed_copper")); }
    }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"counting house", "smelter", "smelter", "smelter", "chain house", "ore dock", "ore dock", "bell court", "chart house", "cooperage", "rope loft", "fish house", "fish house", "granary", "smelter", "rope loft", "tavern"};
        for (String of : works) for (int n = 0; n < 260; n++) {
            boolean hall = of.equals("counting house") || of.equals("bell court"), round = of.equals("smelter");
            double b = hall ? 7.6 : round ? 6 + r.nextDouble() : 5.6 + 0.6 * r.nextDouble(), a = hall ? 13 : round ? b : 9 + 1.5 * r.nextDouble();
            // Chains and ore belong by the canal.
            double t = of.equals("chain house") || of.equals("ore dock") ? up + Math.PI + (r.nextBoolean() ? 1 : -1) * (0.12 + 0.3 * r.nextDouble() + n * 0.002) : r.nextDouble() * 2 * Math.PI;
            if (beside(r, hall ? 1 : r.nextInt(n > 60 ? 4 : 3), t, of, a, b, 0.55 + 0.45 * r.nextDouble())) break;
        }
        for (int n = 0; n < 5200; n++) beside(r, r.nextInt(4), r.nextDouble() * 2 * Math.PI, "home", 5.4 + 2 * r.nextDouble(), 3.7 + 0.7 * r.nextDouble(), r.nextDouble());
        for (Lot o : lots) {
            part(o.of(), o.x(), o.z(), 1.2 * o.reach() + 4, o.floor() + 24, w -> { if (o.of().equals("smelter")) smelter(w, o); else house(w, o); });
            if (!o.of().equals("home")) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())});
        }
        lots.stream().filter(o -> o.of().equals("home") && o.whole() > 0.3).limit(3).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        patrols(r, 105, 150);
    }
    private boolean beside(RandomSource r, int k, double t, String of, double a, double b, double whole) {
        int out = r.nextBoolean() ? 1 : -1;
        double[] p = at(t, RINGS[k] + 2 * Math.sin(5 * t) + out * (b + 3 + 1.2 * r.nextDouble()));
        if (wet(p[0], p[1]) || floor(p[0], p[1]) < harbor.sea + 2) return false;
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), a, b, t + Math.PI / 2 + 0.12 * (r.nextDouble() - 0.5), out > 0 ? t + Math.PI : t, Math.min(1, whole)), 1.3, 9);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return Kuparsaar.masonry(noise, px, y, pz); }
    @Override protected BlockState paving(int px, int pz) { double one = noise.hash(px, pz, 1164); return one < 0.5 ? named("polished_andesite") : one < 0.8 ? named("stone_bricks") : named("andesite"); }
    @Override protected BlockState band() { return SEAM; }
    @Override protected BlockState crest() { return SEAM; }
    @Override protected Guards.Colors colors() { return Kuparsaar.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Kuparsaar.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "tavern", "fish house", "counting house" -> "kitchen"; default -> null; }; }

    /** Stone below, sharp at both ends like what is on it: a boat, keel up, plated with copper by those who could. */
    private void house(Work w, Lot o) {
        boolean home = o.of().equals("home"), plated = !home || w.r().nextInt(3) > 0;
        double a = o.a(), b = o.b(), deep = home ? b * 1.05 : b * 0.95;
        int f = o.floor(), eave = home ? 3 : 5, n = (int) (1.15 * a) + 4;
        for (int px = (int) o.x() - n; px <= o.x() + n; px++) for (int pz = (int) o.z() - n; pz <= o.z() + n; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = o.across(cx, cz), wide = b * (1 - Math.pow(Math.min(1, Math.abs(u) / a), 3)), over = (b + 1.2) * (1 - Math.pow(Math.min(1, Math.abs(u) / (a + 1.6)), 2.6));
            double to = Math.cos(o.turn() + Math.PI / 2 - o.door()) * v;
            boolean shell = Math.abs(v) <= wide, inside = Math.abs(v) < wide - 1.05 && Math.abs(u) < a - 1.5;
            if (over < 0.4 || Math.abs(v) > over) continue;
            if (shell) for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && inside ? home ? BOARD : paving(px, pz) : wall(px, y, pz));
            for (int h = 1; h <= eave + deep + 1.5; h++) {
                double worn = 0.8 * wear(px, f + h, pz) + 0.04 * h;
                boolean gone = worn > 0.34 + 0.6 * o.whole();
                BlockState state = null;
                if (h <= eave && shell) {
                    boolean door = to > 0 && Math.abs(u) < 1.4 && h <= 3, window = h == 2 && Math.abs(Math.IEEEremainder(u - 1.7, 3.4)) < 0.6 && Math.abs(u) < a * 0.75 && !inside;
                    state = inside || door || window ? AIR : gone ? null : wall(px, f + h, pz);
                } else if (h > eave - 0.5) {
                    double k = (h - eave) / deep, arch = Math.pow(Math.abs(v) / over, 2.2) + Math.pow(Math.max(0, k), 2.2), in = over < 1.6 ? 9 : Math.pow(Math.abs(v) / Math.max(0.3, over - 1.2), 2.2) + Math.pow(Math.max(0, k) * deep / Math.max(0.5, deep - 1.1), 2.2);
                    boolean keel = Math.abs(v) < 0.6 && h > eave + deep - 1 && Math.abs(u) < a;
                    if (keel && !gone) state = plated ? SEAM : POST;
                    else if (arch < 1.02) {
                        if (in >= 1) state = !gone ? plated ? Kuparsaar.copper(noise, px, f + h, pz) : BOARD : Math.abs(Math.IEEEremainder(u, 3)) < 0.5 && worn < 0.5 + 0.6 * o.whole() ? POST : null;
                        else state = AIR;
                    }
                }
                if (state != null) w.pile().put(px, f + h, pz, state);
            }
        }
        furnish(w, o);
    }
    /** A fat drum with fire doors all round and a stack that leans a little. */
    private void smelter(Work w, Lot o) {
        RandomSource r = w.r();
        double b = o.b(), lean = 0.1 * (r.nextDouble() - 0.5), high = 15 + 6 * r.nextDouble() * o.whole();
        int f = o.floor(), n = (int) b + 4;
        for (int px = (int) o.x() - n; px <= o.x() + n; px++) for (int pz = (int) o.z() - n; pz <= o.z() + n; pz++) for (int y = Math.min(dug(px, pz), f) - 1; y <= f + high; y++) {
            double h = Math.max(0, y - f), dx = px + 0.5 - o.x() - lean * Math.max(0, h - 5), dz = pz + 0.5 - o.z(), q = Math.hypot(dx, dz), a = Math.atan2(dz, dx), wide = h < 5 ? b : h < 9 ? b - (b - 2.7) * (h - 4) / 5 : 2.7 - 0.03 * (h - 9);
            if (q > wide) continue;
            BlockState state;
            if (y <= f) state = q < b - 1 ? paving(px, pz) : wall(px, y, pz);
            else if (q < wide - 1.2) state = AIR;
            else if (h <= 3 && Math.abs(Math.IEEEremainder(a - o.door(), Math.PI * 2 / 3)) * q < 1.4) state = AIR;
            else if (0.7 * wear(px, y, pz) + 0.02 * h > 0.4 + 0.6 * o.whole()) continue;
            else state = h == 4 || h > high - 1 ? SEAM : h > 5 && h < 9 ? Kuparsaar.copper(noise, px, y, pz) : wall(px, y, pz);
            w.pile().put(px, y, pz, state);
        }
        furnish(w, o);
    }

    private void furnish(Work w, Lot o) {
        RandomSource r = w.r();
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, a = 0.5 * o.a(), b = 0.45 * o.b() * back;
        switch (o.of()) {
            case "counting house" -> {
                for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.7, b), y, k % 2 == 0 ? named("lectern") : named("bookshelf"));
                int[] p = spot(o, a + 1, 0);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, 1, 0), y, 1, 1, new int[]{0, 0, 1, 0});
                keepers(w.pile(), spot(o, -5, 0), y, 3, 1, new int[]{2, 2, 0, 0});
            }
            case "bell court" -> { set(w, spot(o, 0, b), y, SEAM); set(w, spot(o, 0, b), y + 1, Blocks.BELL.defaultBlockState()); for (int k = -2; k <= 2; k++) if (k != 0) set(w, spot(o, k * 2.2, b), y, named("cyan_carpet")); full(w, spot(o, a, 0), y); keepers(w.pile(), spot(o, -4, 0), y, 3, 1, new int[]{2, 2, 0, 0}); }
            case "smelter" -> { set(w, spot(o, 0, 0), y, named("blast_furnace")); for (int k = 0; k < 9; k++) set(w, spot(o, 3 * Math.cos(k * 0.7), 3 * Math.sin(k * 0.7)), y, r.nextInt(3) == 0 ? ORE : r.nextBoolean() ? GRAVEL : named("copper_ore")); full(w, spot(o, -2, 1), y); }
            case "chain house" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.5, b), y, k == 0 ? named("smithing_table") : CHAIN); set(w, spot(o, a, 0), y, named("anvil")); full(w, spot(o, -a, 0), y); }
            case "ore dock" -> { for (int k = -4; k <= 4; k++) for (int h = 0; h < 1 + r.nextInt(2); h++) set(w, spot(o, k * 1.3, b), y + h, r.nextInt(3) == 0 ? ORE : named("copper_ore")); full(w, spot(o, a, 0), y); }
            case "chart house" -> { set(w, spot(o, 0, b), y, named("cartography_table")); for (int k = -2; k <= 2; k++) if (k != 0) set(w, spot(o, k * 1.8, b), y, named("bookshelf")); full(w, spot(o, a, 0), y); }
            case "cooperage" -> { for (int k = -3; k <= 3; k++) for (int h = 0; h < 1 + r.nextInt(2); h++) set(w, spot(o, k * 1.5, b), y + h, BARREL); set(w, spot(o, a, 0), y, named("stonecutter")); full(w, spot(o, -a, 0), y); }
            case "rope loft" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.5, b), y, k % 2 == 0 ? named("loom") : named("cyan_wool")); full(w, spot(o, a, 0), y); }
            case "fish house" -> { set(w, spot(o, 0, b), y, named("smoker")); for (int k = -2; k <= 2; k++) if (k != 0) set(w, spot(o, k * 1.7, b), y, BARREL); full(w, spot(o, a, 0), y); }
            case "granary" -> { for (int k = -3; k <= 3; k++) for (int h = 0; h < 1 + r.nextInt(2); h++) set(w, spot(o, k * 1.5, b), y + h, HAY); full(w, spot(o, a, 0), y); }
            case "tavern" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.8, b), y, k % 2 == 0 ? BARREL : named("light_gray_carpet")); set(w, spot(o, a, 0), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)); full(w, spot(o, -a, 0), y); }
            default -> {
                set(w, spot(o, -a, b), y, named(r.nextBoolean() ? "cyan_carpet" : "light_gray_carpet"));
                if (r.nextInt(3) > 0) set(w, spot(o, a, b), y, r.nextInt(3) == 0 ? named("crafting_table") : BARREL);
                if (r.nextInt(5) == 0) set(w, spot(o, 0, b), y, r.nextBoolean() ? ORE : named("furnace"));
                if (r.nextInt(16) == 0) full(w, spot(o, -a - 1, 0), y);
            }
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    // Ground ------------------------------------------------------------------------------------

    private int bed(double cx, double cz) {
        double d = from(cx, cz);
        if (d < RINGS[3] + 17 || in(cx, cz) < 9 || way(cx, cz) < 2.5 || wet(cx, cz)) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < 3) return -1;
        for (double[] o : posts) if (Math.hypot(cx - o[0], cz - o[1]) < o[2] + 5) return -1;
        // Furrows lie along the walls, so they meet in every point.
        double k = (in(cx, cz) + 1.2 * noise.at(cx, cz, 18, 1165)) / 6;
        return Math.abs(k - Math.rint(k)) > 0.36 ? -1 : 500 + (int) Math.rint(k);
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
            double one = noise.hash(px, pz, 1166);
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
        double road = past > -20 && turned(a, way) < 1 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 1167)) / 9, (past - 30) / 16) : 1;
        return Math.clamp(Math.min(road, super.trees(px, pz)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 1168) + 0.45 * noise.hash(px, pz, 1169);
        if (wet(cx, cz)) return null;
        if (harbor.canal(cx, cz)) return harbor.cover(px, pz);
        if (in < -8 && w >= 0) return null;
        if (w < 0) return mix < 0.5 ? named("andesite") : mix < 0.72 ? named("cobblestone") : mix < 0.88 ? GRAVEL : named("polished_andesite");
        BlockState own = harbor.cover(px, pz);
        if (own != null) return own;
        if (bed(cx, cz) >= 0) return mix < 0.64 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return w < 2.5 && mix < 0.45 ? DIRT : mix < 0.14 ? GRAVEL : null;
    }
}
