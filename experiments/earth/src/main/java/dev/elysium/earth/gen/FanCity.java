package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The city about {@link Pleyamar}: a fan of streets that open from the harbor up the slope. Each flood moved the rich one street higher,
 * so the houses grow toward the top, and the lowest streets stand in the sea with their roofs out. Orchards and vines lie along the wall,
 * which comes down to the shore on both sides and goes on into the water as a mole, long broken.
 */
final class FanCity extends City {
    private static final int DRY = Integer.MIN_VALUE;
    private static final double[] RINGS = {44, 82, 120, 158, 196, 236};
    private static final BlockState TRIM = named("smooth_sandstone"), PALE = named("calcite"), PINK = named("pink_terracotta"), GRAVEL = Blocks.GRAVEL.defaultBlockState(), WEED = named("moss_block"),
            LEAF = Blocks.AZALEA_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true), BLOOM = Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true), BOLE = named("oak_log");
    private static final String[] CROPS = {"sweet_berry_bush", "sweet_berry_bush", "wheat", "beetroots"};

    private final Pleyamar halls;
    private final DoubleBinaryOperator wet;
    private final double up, way, far;
    private final int sea;
    /** Where the streets open from. */
    private final double[] harbor;
    private final List<double[]> posts = new ArrayList<>();

    /** @param wet how high water stands at a place, or less than -1000 where it is dry */
    FanCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, DoubleBinaryOperator wet) {
        super(x, z, seed, gloom, noise, decay, land);
        this.wet = remembered(x, z, WIDE + 20, wet);
        RandomSource r = RandomSource.create(seed ^ 0x46414E43495459L);
        // The way the shore is nearest, with open water behind it and the hill at its back.
        double kindest = -1e9, best = 0;
        for (int k = 0; k < 48; k++) {
            double a = k * Math.PI / 24, good = 0;
            for (double d = 40; d <= 300; d += 20) for (int s = -1; s <= 1; s++) { double[] p = at(a + Math.PI + 0.25 * s, d); if (wet(p[0], p[1])) good += 1.2 - d / 400; }
            for (int s = -1; s <= 1; s++) { double[] p = at(a + 0.4 * s, 170); good += wet(p[0], p[1]) ? -4 : Math.min(60, eased().applyAsDouble(p[0], p[1]) - base) / 25; }
            if (good > kindest) { kindest = good; best = a; }
        }
        up = best;
        int level = base - 20;
        for (double d = 20; d < 300; d += 10) { double[] p = at(up + Math.PI, d); if (wet(p[0], p[1])) { level = (int) Math.round(this.wet.applyAsDouble(p[0], p[1])); break; } }
        sea = level;
        halls = new Pleyamar(x, z, seed, gloom, noise, decay, land, this.wet, up, sea);
        heart = halls;
        kingdom = Pleyamar.WHOSE;
        stone = halls.stone;
        harbor = halls.at(-halls.shore - 12, 0);
        far = 312 + 14 * r.nextDouble();
        reachOut(96, a -> { double d = 60; while (d < 326 && fan(at(a, d))) d += 2; return d; });
        // The road comes in where the slope is kindest to it.
        double easy = 1e9, road = up + 0.8;
        for (int s = -1; s <= 1; s += 2) for (double o = 0.55; o < 1.35; o += 0.1) {
            double a = up + s * o, worst = 2 * r.nextDouble();
            double[] g = at(a, rim(a));
            if (wet(g[0], g[1])) continue;
            for (double t = 0; t < 1; t += 0.04) {
                double[] p = {g[0] + (harbor[0] - g[0]) * t * 0.6, g[1] + (harbor[1] - g[1]) * t * 0.6}, q = {g[0] + (harbor[0] - g[0]) * (t + 0.04) * 0.6, g[1] + (harbor[1] - g[1]) * (t + 0.04) * 0.6};
                worst = Math.max(worst, Math.abs(eased().applyAsDouble(p[0], p[1]) - eased().applyAsDouble(q[0], q[1])) + (wet(p[0], p[1]) ? 20 : 0));
            }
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
    private double from(double px, double pz) { return Math.hypot(px - harbor[0], pz - harbor[1]); }
    /** The way from the harbor to a place, against the way up. */
    private double turn(double px, double pz) { return Math.IEEEremainder(Math.atan2(pz - harbor[1], px - harbor[0]) - up, 2 * Math.PI); }
    private double[] spread(double turn, double d) { return new double[]{harbor[0] + d * Math.cos(up + turn), harbor[1] + d * Math.sin(up + turn)}; }
    private boolean fan(double[] p) { double d = from(p[0], p[1]); return d < far && (Math.abs(turn(p[0], p[1])) < 1.32 || d < 88); }

    @Override protected double steepest() { return 6.5; }
    @Override protected double highest() { return 130; }
    @Override protected double uneven() { return 4.6; }
    @Override protected java.util.function.IntBinaryOperator flooded() { return (px, pz) -> { double w = wet.applyAsDouble(px + 0.5, pz + 0.5); return w > -1000 ? (int) Math.round(w) : DRY; }; }
    /** Water lies as it did, with its own bed. */
    @Override double ground(int px, int pz, double natural) { return wet(px + 0.5, pz + 0.5) ? natural : super.ground(px, pz, natural); }

    private void lane(double half, double[] p, double[] q) { if (in(p[0], p[1]) > 11 && in(q[0], q[1]) > 11 && halls.off(p[0], p[1]) > 3 && halls.off(q[0], q[1]) > 3) street(half, p, q); }
    private void streets() {
        double[] g = at(way, rim(way) + 15), i = at(way, rim(way) - 14);
        street(2.4, g, i);
        // In from the gate, then down across the rings.
        double t0 = turn(i[0], i[1]), d0 = from(i[0], i[1]);
        for (double d = d0; d > 34; d -= 6) lane(2.4, spread(t0 + 0.07 * Math.sin((d0 - d) / 30), d), spread(t0 + 0.07 * Math.sin((d0 - d + 6) / 30), d - 6));
        for (double ring : RINGS) for (double t = -1.3; t < 1.3; t += 0.03) lane(ring == RINGS[2] ? 2 : 1.5, spread(t, ring + 3 * Math.sin(5 * t + ring)), spread(t + 0.03, ring + 3 * Math.sin(5 * t + 0.15 + ring)));
        for (double t : new double[]{-1.12, -0.72, -0.36, 0.36, 0.72, 1.12}) if (Math.abs(t - t0) > 0.16) for (double d = 34; d < 262; d += 6) lane(1.4, spread(t + 0.05 * Math.sin(d / 26), d), spread(t + 0.05 * Math.sin((d + 6) / 26), d + 6));
    }
    @Override protected boolean open(double px, double pz) { return halls.off(px, pz) > 7; }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        // One where the wall meets the shore on either hand, and more above.
        List<Double> stands = new ArrayList<>();
        for (int s = -1; s <= 1; s += 2) for (double o = 0.3; o < Math.PI; o += 0.02) { double a = up + s * o; double[] p = at(a, rim(a)); if (wet(p[0], p[1])) { stands.add(a - s * 0.07); break; } }
        for (double o : new double[]{0, 0.62, -0.62, 1.15, -1.15}) if (turned(up + o, way) > 0.2 && stands.stream().allMatch(a -> turned(a, up + o) > 0.35)) stands.add(up + o);
        for (double a : stands) {
            double wide = 8.8 + 1.6 * r.nextDouble(), whole = 0.4 + 0.6 * r.nextDouble();
            double[] p = at(a, rim(a));
            if (wet(p[0], p[1]) || turned(a, way) * rim(a) < 26) continue;
            int foot = floor(p[0], p[1]), high = 13 + r.nextInt(5);
            posts.add(new double[]{p[0], p[1], wide, foot});
            part("fort", p[0], p[1], wide + 6, foot + high + 14, w -> { drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, whole); eaves(w, p[0], p[1], foot + high - 2, wide, whole); });
            marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        double d = rim(way);
        double[] g = at(way, d), in = at(way, d - 7);
        part("gate", g[0], g[1], 15, floor(g[0], g[1]) + 24, w -> gate(w, d));
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], span = Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI), b = a + span;
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = at(a + span / 2, rim(a + span / 2));
            boolean mole = wet(m[0], m[1]);
            part(mole ? "mole" : "wall", m[0], m[1], Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 7, Math.max(sea + 8, (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(q[0], q[1])) + 24), w -> rampart(w.pile(), a, span));
        }
    }

    /** A length of wall with blind arches outside and a cap of tile. Where it goes into the water it is a bank of stone, and more gap than bank. */
    private void rampart(Masonry pile, double from, double span) {
        double length = Math.abs(span) * rim(from + span / 2);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) for (double off = -6; off <= 6; off += 0.5) {
            double[] p = at(from + span * t, rim(from + span * t) - off);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), here = Math.atan2(cz - z - 0.5, cx - x - 0.5);
            if (way(cx, cz) < 1 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            double[] line = at(here, rim(here));
            int foot = dug(px, pz);
            double left = noise.even(cx, cz, 26, 921);
            if (wet(line[0], line[1])) {
                // The harbor's mouth, and what waves have taken.
                if (Math.abs(turned(here, up + Math.PI)) * rim(here) < 20 || left < 0.42 || foot < sea - 30) continue;
                double top = sea + 3.4 - Math.max(0, Math.abs(in) - 1.8) * 1.1 + 2.5 * (noise.even(cx, cz, 5, 922) - 0.6);
                for (int y = foot; y <= top; y++) pile.put(px, y, pz, y <= sea + 1 && noise.hash(px, pz + y, 923) < 0.4 ? WEED : wall(px, y, pz));
                continue;
            }
            // It goes down a slope in steps.
            int level = (int) Math.round(eased().applyAsDouble(line[0], line[1]) / 3) * 3;
            double stands = (left < 0.32 ? 10 * (0.15 + 1.8 * left) : 99) + 4 * (noise.even(cx, cz, 5, 924) - 0.5), bay = Math.abs(Math.IEEEremainder(here * 250, 6.5));
            if (Math.abs(in) > 4) continue;
            for (int y = Math.min(foot, level) - 2; y <= level + 16; y++) {
                double u = y - level;
                if (u > stands) break;
                BlockState state = null;
                if (u <= 11) {
                    if (Math.abs(in) < 2.2 + (u < 0 ? 0.6 : 0)) state = u == 10 ? TRIM : wall(px, y, pz);
                    // Outside is where in is less than nothing.
                    if (in < -1.1 && bay < 2 && u > 0 && u < 6 + Math.sqrt(Math.max(0, 4 - bay * bay))) state = null;
                } else if (Math.abs(in) < 4.2 - 1.15 * (u - 11.4) && Math.abs(in) > 2.6 - 1.15 * (u - 11.4) && noise.even(px, pz, 4, 925) < 0.72) state = Pleyamar.tile(noise, px, y, pz);
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }

    /** Three arches side by side, the middle one for the road. */
    private void gate(Work w, double d) {
        double[] m = at(way, d);
        int foot = floor(m[0], m[1]);
        double c = Math.cos(way), s = Math.sin(way);
        for (int px = (int) m[0] - 14; px <= m[0] + 14; px++) for (int pz = (int) m[1] - 14; pz <= m[1] + 14; pz++) {
            double dx = px + 0.5 - m[0], dz = pz + 0.5 - m[1], out = dx * c + dz * s, side = -dx * s + dz * c, bow = out + side * side / 40;
            if (Math.abs(side) > 11.5 || Math.abs(bow) > 5) continue;
            double tall = 17 - 0.45 * Math.abs(side), gone = 22 - 12 * Math.max(0, wear(px, 0, pz) - 0.55) * 3;
            for (int y = Math.min(dug(px, pz), foot) - 1; y <= foot + 22; y++) {
                double u = y - foot;
                boolean road = Math.abs(side) < 3.4 && u > 0 && u < 8 + Math.sqrt(Math.max(0, 11.6 - side * side)), foots = Math.abs(Math.abs(side) - 7) < 1.8 && u > 0 && u < 4.5 + Math.sqrt(Math.max(0, 3.3 - Math.pow(Math.abs(side) - 7, 2)));
                BlockState state = null;
                if (Math.abs(bow) < 3 && u <= tall) state = road || foots ? AIR : u > gone ? null : Math.abs(u - tall + 2) < 0.6 ? TRIM : u == 9 && Math.abs(side) > 4.5 ? PALE : wall(px, y, pz);
                else if (u > tall - 1 && Math.abs(bow) < 5 - 1.1 * (u - tall + 1) && Math.abs(bow) > 3.3 - 1.1 * (u - tall + 1) && wear(px, y, pz) < 0.6) state = Pleyamar.tile(noise, px, y, pz);
                if (state != null) w.pile().put(px, y, pz, state);
            }
        }
        for (int k = -1; k <= 1; k += 2) {
            double[] p = {m[0] - 8 * c - 5.5 * k * s, m[1] - 8 * s + 5.5 * k * c};
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 4, colors(), facing(way));
        }
        double[] p = at(way, d - 13);
        int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), at, dug(at[0], at[1]) + 1, 4 + w.r().nextInt(2), 2, new int[]{3, 1, 1, 0});
    }

    /** A ring of tile about the top of something round. */
    private void eaves(Work w, double cx, double cz, int foot, double wide, double whole) {
        int reach = (int) wide + 5;
        for (int px = (int) cx - reach; px <= cx + reach; px++) for (int pz = (int) cz - reach; pz <= cz + reach; pz++) {
            double q = Math.hypot(px + 0.5 - cx, pz + 0.5 - cz);
            for (int k = 0; k <= 4; k++) if (q < wide + 3.4 - 0.9 * k && q > wide + 1.2 - 0.9 * k && wear(px, foot, pz) < 0.35 + 0.4 * whole && w.pile().get(px, foot + k, pz) == null) w.pile().put(px, foot + k, pz, Pleyamar.tile(noise, px, foot + k, pz));
        }
    }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"high court", "tide library", "orchard house", "inn", "dye house", "fish loft", "granary", "boat shed", "orchard house", "dye house", "fish loft", "inn"};
        int[] ring = {4, 3, 5, 2, 2, 1, 4, 1, 5, 3, 1, 3};
        for (int k = 0; k < works.length; k++) for (int n = 0; n < 160; n++) {
            boolean court = works[k].equals("high court");
            if (beside(r, ring[k] - (n > 90 ? 1 : 0), works[k], court ? 13 : 9 + r.nextDouble(), court ? 11 : 6.6 + 0.6 * r.nextDouble(), 0.55 + 0.45 * r.nextDouble())) break;
        }
        for (int n = 0; n < 4000; n++) {
            int k = r.nextInt(6);
            // Each street's houses are a little larger than those below it, and better kept.
            beside(r, k, "home", 4.6 + 0.42 * k + 1.3 * r.nextDouble(), 4 + 0.36 * k + 0.8 * r.nextDouble(), 0.12 + 0.1 * k + 0.75 * r.nextDouble());
        }
        for (Lot o : lots) {
            part(o.of(), o.x(), o.z(), 1.3 * o.reach() + 3, o.floor() + 20, w -> house(w, o));
            if (!o.of().equals("home") && dry(o)) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x() + (o.b() + 1.5) * Math.cos(o.door())), o.floor() + 1, (int) Math.floor(o.z() + (o.b() + 1.5) * Math.sin(o.door()))});
        }
        lots.stream().filter(o -> o.of().equals("home") && dry(o)).limit(3).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        patrols(r, 60, 240);
    }
    private boolean dry(Lot o) { return o.floor() > sea + 1; }

    private boolean beside(RandomSource r, int n, String of, double a, double b, double whole) {
        double ring = RINGS[n], t = 2.6 * (r.nextDouble() - 0.5);
        int out = r.nextBoolean() ? 1 : -1;
        double[] p = spread(t, ring + 3 * Math.sin(5 * t + ring) + out * (b + 2.8 + r.nextDouble()));
        if (field(p[0], p[1])) return false;
        int floor = floor(p[0], p[1]);
        boolean under = wet(p[0], p[1]);
        // Down there only what still shows; and nothing right at the edge, half on the bed and half on the bank.
        if (under ? sea - floor > 6 : floor < sea + 1) return false;
        double from = up + turn(p[0], p[1]);
        return settle(new Lot(of, p[0], p[1], floor, a, b, from + Math.PI / 2 + 0.16 * (r.nextDouble() - 0.5), out > 0 ? from + Math.PI : from, Math.min(1, whole)), 1.4, 8);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return Pleyamar.wall(noise, px, y, pz); }
    @Override protected BlockState paving(int px, int pz) { double one = noise.hash(px, pz, 926); return one < 0.55 ? named("polished_granite") : one < 0.85 ? named("terracotta") : named("granite"); }
    @Override protected BlockState band() { return TRIM; }
    @Override protected BlockState crest() { return TRIM; }
    @Override protected Guards.Colors colors() { return Pleyamar.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Pleyamar.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return dry(o) ? switch (o.of()) { case "inn", "fish loft" -> "kitchen"; default -> null; } : null; }

    /** A house with rounded corners and arched windows under a low roof of tile. The side to the sea goes first. */
    private void house(Work w, Lot o) {
        boolean home = o.of().equals("home"), open = o.of().equals("boat shed") || o.of().equals("fish loft") || o.of().equals("high court");
        double least = Math.min(o.a(), o.b()), edge = 1.15 / least;
        int f = o.floor(), eave = home ? 4 : 6, reach = (int) (1.25 * o.reach()) + 2, bays = Math.max(6, (int) (1.4 * o.reach()));
        BlockState plaster = w.r().nextInt(3) == 0 ? PINK : null;
        double top = eave + 0.62 * least + 1;
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = o.across(cx, cz), k = Math.pow(Math.pow(Math.abs(u) / o.a(), 2.8) + Math.pow(Math.abs(v) / o.b(), 2.8), 1 / 2.8), a = Math.atan2(v / o.b(), u / o.a());
            if (k > 1.26) continue;
            double to = Math.cos(o.turn() - o.door()) * u + Math.cos(o.turn() + Math.PI / 2 - o.door()) * v, side = Math.abs(-Math.sin(o.turn() - o.door()) * u - Math.sin(o.turn() + Math.PI / 2 - o.door()) * v);
            // Blocks toward the sea from its middle.
            double down = -((cx - o.x()) * Math.cos(up) + (cz - o.z()) * Math.sin(up));
            if (k <= 1) for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && k < 1 - edge ? paving(px, pz) : wall(px, y, pz));
            double bar = Math.abs(Math.IEEEremainder(a * bays / (2 * Math.PI), 1)) * 2 * Math.PI * least / bays;
            for (int h = 1; h <= top; h++) {
                boolean gone = down / least + 1.6 * (wear(px, f + h, pz) - 0.5) + 0.07 * h > -0.55 + 2 * o.whole();
                BlockState state = null;
                if (k <= 1 && k > 1 - edge && h <= eave) {
                    boolean door = to > 0 && side < 1.5 && h <= 3, window = open ? bar < 1.4 && h < eave - 1 : bar < 0.6 && h >= 2 && h <= 3;
                    state = door || window ? AIR : gone ? null : h == eave ? TRIM : plaster != null && h > 1 ? plaster : wall(px, f + h, pz);
                }
                double out = 1.24 - (h - eave) * 0.62 / (0.62 * 0.62 * least + 1) / 1.6, roof = eave + (1.24 - k) * least * 0.62;
                if (state == null && h >= eave && h <= roof && h > roof - 1.6 && !gone && wear(px, f, pz) < 0.45 + 0.5 * o.whole()) state = Pleyamar.tile(noise, px, f + h, pz);
                if (state == null) { if (k < 1 - edge && h < roof) state = AIR; else continue; }
                w.pile().put(px, f + h, pz, state);
            }
        }
        furnish(w, o);
    }

    private void furnish(Work w, Lot o) {
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, a = 0.6 * o.a(), b = 0.52 * o.b() * back;
        RandomSource r = w.r();
        // Under water only what does not float.
        if (!dry(o)) { if (r.nextInt(3) == 0) set(w, spot(o, a, b * 0.5), y, Blocks.DECORATED_POT.defaultBlockState()); if (r.nextInt(12) == 0) full(w, spot(o, -a, 0), y); return; }
        switch (o.of()) {
            case "high court" -> {
                for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.7, b), y, k == 0 ? named("chiseled_sandstone") : named("pink_carpet"));
                set(w, spot(o, 0, b), y + 1, Blocks.DECORATED_POT.defaultBlockState());
                int[] p = spot(o, a, b * 0.6);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, 1, 0), y, 1, 1, new int[]{0, 0, 1, 0});
                keepers(w.pile(), spot(o, -5, -b * 0.4), y, 3, 1, new int[]{3, 1, 0, 0});
            }
            case "tide library" -> {
                for (int k = -3; k <= 3; k++) for (int h = 0; h < 1 + r.nextInt(3); h++) set(w, spot(o, k * 1.5, b), y + h, named("bookshelf"));
                set(w, spot(o, 0, 0), y, named("lectern")); set(w, spot(o, a, 0), y, named("cartography_table"));
                full(w, spot(o, -a, 0), y);
            }
            case "orchard house" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.4, b), y, r.nextInt(3) == 0 ? BARREL : named("composter")); full(w, spot(o, a, 0), y); keepers(w.pile(), spot(o, -1, 0), y, 3, 1, new int[]{3, 1, 0, 0}); }
            case "dye house" -> { String[] of = {"pink_wool", "light_blue_wool", "white_wool", "cyan_wool"}; for (int k = -2; k <= 2; k++) { set(w, spot(o, k * 2, b), y, Blocks.CAULDRON.defaultBlockState()); set(w, spot(o, k * 2 + 1, b), y, named(of[r.nextInt(4)])); } set(w, spot(o, a, 0), y, named("loom")); full(w, spot(o, -a, 0), y); }
            case "fish loft" -> { for (int k = -2; k <= 2; k++) { set(w, spot(o, k * 2, b), y, BARREL); if (r.nextBoolean()) set(w, spot(o, k * 2, b), y + 1, BARREL); } set(w, spot(o, a, 0), y, named("smoker")); full(w, spot(o, -a, 0), y); }
            case "granary" -> { for (int k = -3; k <= 3; k++) { set(w, spot(o, k * 1.4, b), y, Blocks.HAY_BLOCK.defaultBlockState()); if (r.nextInt(3) > 0) set(w, spot(o, k * 1.4, b), y + 1, Blocks.HAY_BLOCK.defaultBlockState()); } full(w, spot(o, a, 0), y); full(w, spot(o, -a, 0), y); }
            case "boat shed" -> { for (int k = -4; k <= 4; k++) { double rib = 1.6 * Math.cos(k * 0.34); for (int s = -1; s <= 1; s += 2) set(w, spot(o, k, s * rib), y, k % 2 == 0 ? PLANK : named("oak_slab")); set(w, spot(o, k, 0), y, named("oak_slab")); } full(w, spot(o, 0, b), y); }
            case "inn" -> { for (int k = -1; k <= 1; k++) set(w, spot(o, k * 2.6, b), y, named(k == 0 ? "pink_carpet" : "white_carpet")); set(w, spot(o, 0, 0), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)); set(w, spot(o, a, 0), y, Blocks.CAULDRON.defaultBlockState()); full(w, spot(o, -a, b * 0.5), y); }
            default -> {
                // The same furniture everywhere.
                set(w, spot(o, 0, b), y, named("chiseled_sandstone"));
                set(w, spot(o, a, b * 0.6), y, named("pink_carpet"));
                if (r.nextInt(3) > 0) set(w, spot(o, -a, b * 0.6), y, named("bookshelf"));
                if (r.nextInt(3) == 0) set(w, spot(o, 0, b), y + 1, Blocks.DECORATED_POT.defaultBlockState());
                if (r.nextInt(16) == 0) full(w, spot(o, -a, 0), y);
            }
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y) || flooded().applyAsInt(p[0], p[1]) >= y && w.pile().solid(p[0], y - 1, p[1])) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    // Orchards and vines -------------------------------------------------------------------------

    private boolean field(double px, double pz) { double d = from(px, pz), t = Math.abs(turn(px, pz)); return d > RINGS[5] + 16 + 8 && t < 1.2; }
    /** Which part of the band along the wall: trees in one, rows in the next. */
    private boolean orchard(double px, double pz) { return Math.floorMod((int) Math.floor((turn(px, pz) + 3) / 0.34), 2) == 0; }
    private int bed(double cx, double cz) {
        if (!field(cx, cz) || in(cx, cz) < 11 || way(cx, cz) < 2 || wet(cx, cz) || orchard(cx, cz)) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < 3) return -1;
        double k = (from(cx, cz) + 2 * noise.at(cx, cz, 20, 927)) / 5;
        return Math.abs(k - Math.rint(k)) > 0.33 ? -1 : 500 + (int) Math.rint(k);
    }
    private void fields() {
        int size = 28;
        for (int i = -WIDE; i < WIDE; i += size) for (int j = -WIDE; j < WIDE; j += size) {
            int px0 = x + i, pz0 = z + j;
            double mx = px0 + size / 2.0, mz = pz0 + size / 2.0;
            boolean any = false;
            for (int k = 0; k < 36 && !any; k++) any = bed(px0 + 2 + k % 6 * 5, pz0 + 2 + k / 6 * 5) >= 0;
            if (any) part("field", mx, mz, size * 0.72, floor(mx, mz) + 26, w -> grown(w, px0, pz0, size));
        }
        RandomSource r = RandomSource.create(seed ^ 0x4F5243484152444CL);
        for (double d = RINGS[5] + 28; d < far - 14; d += 9) for (double t = -1.2; t < 1.2; t += 9 / d) {
            double[] p = spread(t + 0.012 * r.nextGaussian(), d + 1.2 * r.nextGaussian());
            if (r.nextInt(5) == 0 || !field(p[0], p[1]) || !orchard(p[0], p[1]) || in(p[0], p[1]) < 13 || way(p[0], p[1]) < 4 || wet(p[0], p[1])) continue;
            part("tree", p[0], p[1], 4, floor(p[0], p[1]) + 12, w -> tree(w, p));
        }
    }
    private void tree(Work w, double[] p) {
        int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), foot = dug(px, pz), tall = 3 + w.r().nextInt(2);
        double wide = 2.1 + 0.9 * w.r().nextDouble();
        boolean dead = w.r().nextInt(6) == 0;
        for (int k = 1; k <= tall; k++) w.pile().put(px, foot + k, pz, BOLE);
        if (!dead) for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) for (int h = -1; h <= 2; h++) if (Math.sqrt(i * i + j * j + 2.2 * h * h) < wide + 0.6 * (noise.hash(px + i + 9L * h, pz + j, 928) - 0.5) && w.pile().get(px + i, foot + tall + h, pz + j) == null) w.pile().put(px + i, foot + tall + h, pz + j, noise.hash(px + i, pz + j + 7L * h, 929) < 0.45 ? BLOOM : LEAF);
    }
    private void grown(Work w, int px0, int pz0, int size) {
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int bed = bed(px + 0.5, pz + 0.5);
            if (bed < 0) continue;
            BlockState on = cover(px, pz);
            double one = noise.hash(px, pz, 930);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.3) w.pile().put(px, dug(px, pz) + 1, pz, named("short_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed, CROPS.length)]);
            crop = crop.is(Blocks.SWEET_BERRY_BUSH) ? crop.setValue(BlockStateProperties.AGE_3, 1 + (int) (2.9 * one)) : crop.is(Blocks.BEETROOTS) ? crop.setValue(BlockStateProperties.AGE_3, Math.min(3, (int) (1 + 3 * one))) : crop.setValue(BlockStateProperties.AGE_7, Math.min(7, (int) (3 + 6 * one)));
            w.pile().put(px, dug(px, pz) + 1, pz, crop);
        }
    }

    @Override protected double dig(double px, double pz, double height) {
        for (double[] o : posts) { double q = Math.hypot(px - o[0], pz - o[1]) - o[2]; if (q < 12) { double t = Math.clamp((q - 4) / 8, 0, 1); height = o[3] * (1 - t) + height * t; } }
        return height;
    }
    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, a = Math.atan2(cz - z, cx - x), q = Math.hypot(cx - x, cz - z), off = turned(a, way) * q, past = q - rim(way);
        double road = past > -20 && turned(a, way) < 1 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 931)) / 9, (past - 30) / 16) : 1;
        return Math.clamp(Math.min(road, super.trees(px, pz)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 932) + 0.45 * noise.hash(px, pz, 933);
        if (in < -8 && w >= 0) return null;
        if (w < 0) return mix < 0.4 ? named("polished_granite") : mix < 0.6 ? named("terracotta") : mix < 0.8 ? GRAVEL : named("granite");
        if (wet(cx, cz)) return null;
        BlockState own = halls.cover(px, pz);
        if (own != null) return own;
        if (bed(cx, cz) >= 0) return mix < 0.66 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return w < 2.5 && mix < 0.45 ? DIRT : mix < 0.2 ? DIRT : null;
    }
}
