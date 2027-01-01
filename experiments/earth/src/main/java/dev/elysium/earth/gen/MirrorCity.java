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
 * The city about {@link Azogar}, and its reflection. A long water runs through the middle, and what stands on one side of it stands on the
 * other too, street for street and door for door. But only one side was lived in. On the other there is nothing behind the fronts except the
 * beams that hold them up, and the fields there are raked gravel. By now they fall down differently.
 */
final class MirrorCity extends City {
    private static final BlockState TRIM = named("white_terracotta"), PALE = named("smooth_quartz"), BEAM = named("dark_oak_log"), BOARD = named("dark_oak_planks"), RAKED = named("light_gray_concrete_powder"), GRAVEL = named("gravel"), PAVE = named("polished_granite");
    private static final BlockState[] ROOF = {named("terracotta"), named("terracotta"), named("red_terracotta"), named("terracotta"), named("brown_terracotta")};
    private static final String[] CROPS = {"wheat", "wheat", "potatoes", "wheat", "beetroots"}, CLOTH = {"purple_wool", "white_wool", "purple_wool", "gray_wool"};
    private static final double[] ROWS = {40, 78, 116, 154, 192};
    private static final double WATER_WIDE = 7.5, FROM = 74;

    /** One pool of the long water. */
    private record Basin(double from, double to, int level) {}

    private final Azogar court;
    /** The way the long water runs, and the side of it that is real. */
    private final double turn, way;
    private final int real;
    private final double wave;
    private final List<Basin> basins = new ArrayList<>();
    private final List<double[]> posts = new ArrayList<>();

    MirrorCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, seed, gloom, noise, decay, land);
        RandomSource r = RandomSource.create(seed ^ 0x4D4952524F52L);
        double kindest = 1e9, best = 0;
        for (int k = 0; k < 48; k++) {
            double a = k * Math.PI / 24, sum = 4 * r.nextDouble();
            for (int s = 0; s < 2; s++) { double last = h(a + s * Math.PI, 60); for (double d = 66; d < (s == 0 ? 320 : 240); d += 6) { double h = h(a + s * Math.PI, d); sum += Math.abs(h - last); last = h; } }
            if (sum < kindest) { kindest = sum; best = a; }
        }
        turn = way = best;
        real = r.nextBoolean() ? 1 : -1;
        wave = r.nextDouble() * 6.283;
        court = new Azogar(x, z, seed, gloom, noise, decay, land, way);
        heart = court;
        kingdom = Azogar.WHOSE;
        stone = court.stone;
        double wide = 300 + 18 * r.nextDouble();
        reachOut(130, a -> Math.min(328, wide * Math.pow(Math.pow(Math.abs(Math.cos(a - turn)), 3) + Math.pow(1.22 * Math.abs(Math.sin(a - turn)), 3), -1 / 3.0)));
        for (int s = -1; s <= 1; s += 2) for (double d = FROM; d + 22 < Math.min(rim(turn + (s < 0 ? Math.PI : 0)) - 42, 232); d += 27) {
            int low = Integer.MAX_VALUE;
            for (double u = d; u <= d + 22; u += 4) for (double v = -9; v <= 9; v += 6) { double[] p = on(s * u, v); low = Math.min(low, (int) Math.round(court.ground((int) p[0], (int) p[1], eased().applyAsDouble(p[0], p[1])))); }
            basins.add(new Basin(s > 0 ? d : -d - 22, s > 0 ? d + 22 : -d, low));
        }
        streets();
        walls(r);
        plots(r);
        for (Basin b : basins) { double[] m = on((b.from + b.to) / 2, 0); part("water", m[0], m[1], 19, b.level + 9, w -> water(w, b)); }
        figures(r);
        fields();
    }

    // The plan ----------------------------------------------------------------------------------

    private double h(double a, double d) { double[] p = at(a, d); return eased().applyAsDouble(p[0], p[1]); }
    /** @param u along the water, toward the gate  @param v across it, positive to the side that is real */
    private double[] on(double u, double v) { double c = Math.cos(turn), s = Math.sin(turn), o = v * real; return new double[]{x + 0.5 + u * c - o * s, z + 0.5 + u * s + o * c}; }
    private double u(double px, double pz) { return (px - x - 0.5) * Math.cos(turn) + (pz - z - 0.5) * Math.sin(turn); }
    private double v(double px, double pz) { return real * (-(px - x - 0.5) * Math.sin(turn) + (pz - z - 0.5) * Math.cos(turn)); }
    private double from(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }
    private double row(int i, double u) { return ROWS[i] + 7 * Math.sin(u / 52 + wave) * Math.min(1, (i + 1) / 2.0); }
    private static final double[] ACROSS = {-236, -170, -108, 108, 170, 236};

    private void lane(double half, double[] p, double[] q) { if (in(p[0], p[1]) > 9 && in(q[0], q[1]) > 9 && from(p[0], p[1]) > 44 && from(q[0], q[1]) > 44) street(half, p, q); }
    private void streets() {
        for (int s = -1; s <= 1; s += 2) {
            // A walk on both sides of the water, and from the gate to where they part.
            for (double u = -300; u < 300; u += 6) lane(2.1, on(u, s * 14), on(u + 6, s * 14));
            for (int i = 0; i < ROWS.length; i++) for (double u = -300; u < 300; u += 6) lane(1.7, on(u, s * row(i, u)), on(u + 6, s * row(i, u + 6)));
            for (double c : ACROSS) for (double v = 14; v < 200; v += 6) lane(1.6, on(c + 5 * Math.sin(v / 40), s * v), on(c + 5 * Math.sin((v + 6) / 40), s * (v + 6)));
            for (double v = 44; v < 200; v += 6) lane(1.7, on(4 * Math.sin(v / 40), s * v), on(4 * Math.sin((v + 6) / 40), s * (v + 6)));
        }
        double end = rim(way) + 16, start = last(1) + 7;
        for (double u = start; u < end; u += 5) street(2.4, on(u, 0), on(u + 5, 0));
        street(2.2, on(start, -14), on(start, 14));
        double back = last(-1) - 7;
        lane(2, on(back, -14), on(back, 14));
        // Round the court.
        for (double a = 0; a < 6.283; a += 0.06) street(1.8, at(a, 62), at(a + 0.06, 62));
    }
    /** Where the water ends on that side. */
    private double last(int s) { double d = s * FROM; for (Basin b : basins) if (b.from * s > 0 || b.to * s > 0) d = s > 0 ? Math.max(d, b.to) : Math.min(d, b.from); return d; }
    @Override protected boolean open(double px, double pz) { return from(px, pz) > 72 && Math.abs(v(px, pz)) > 17; }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        for (int s = 0; s < 3; s++) for (int g = -1; g <= 1; g += 2) {
            double o = s == 0 ? 0.62 : s == 1 ? Math.PI / 2 : Math.PI - 0.62, a = turn + g * real * o;
            double wide = 8.8, still = 0.35 + 0.65 * r.nextDouble();
            double[] p = at(a, rim(a) - 3);
            int foot = floor(p[0], p[1]), high = 17;
            // Those on the other side are fronts too, seen from inside: nothing is in them.
            posts.add(new double[]{p[0], p[1], wide, foot, a + Math.PI});
            if (g > 0) part("fort", p[0], p[1], wide + 6, foot + high + 14, w -> drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, still));
            else part("mock fort", p[0], p[1], wide + 6, foot + high + 14, w -> mock(w, p, foot, wide, high, a + Math.PI));
            if (g > 0) marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        double[] g = at(way, rim(way)), in = at(way, rim(way) - 9);
        part("gate", g[0], g[1], 17, floor(g[0], g[1]) + 30, this::gate);
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], b = a + Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI);
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = {(p[0] + q[0]) / 2, (p[1] + q[1]) / 2};
            double half = Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 4;
            part("wall", m[0], m[1], half + 2, (int) Math.max(floor(m[0], m[1]), Math.max(floor(p[0], p[1]), floor(q[0], q[1]))) + 18, w -> rampart(w.pile(), m, half));
        }
    }
    /** Rose stone with blind arches in it and a pale crest; on the far side it is one stone thick. */
    private void rampart(Masonry pile, double[] m, double half) {
        for (int px = (int) (m[0] - half); px <= m[0] + half; px++) for (int pz = (int) (m[1] - half); pz <= m[1] + half; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), thick = v(cx, cz) > -12 ? 1.9 : 0.95;
            if (Math.hypot(cx - m[0], cz - m[1]) > half || in < -2.4 || in > 2 || way(cx, cz) < 1 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            double a = Math.atan2(cz - z - 0.5, cx - x - 0.5), bay = Math.abs(Math.IEEEremainder(a * rim(a), 9)), left = noise.even(cx, cz, 23, 1350), stands = left < 0.32 ? 10 * (0.1 + 2.4 * left) : 11;
            int foot = dug(px, pz), level = floor(cx, cz);
            for (int y = Math.min(foot, level) - 2; y <= level + stands; y++) {
                int h = y - level;
                if (Math.abs(in + 0.2) > (h > 9 ? 0.8 : thick)) continue;
                if (thick > 1 && in < -1.1 && h > 1 && h < 5 + Math.sqrt(Math.max(0, 7 - bay * bay)) && bay < 2.7) continue;
                pile.put(px, y, pz, h == 9 || h > 9 && bay < 2.5 ? TRIM : wall(px, y, pz));
            }
            // What holds it up, on the far side.
            if (thick < 1 && in > 0.8 && bay < 0.5) for (int h = 0; h <= 7; h++) if (Math.abs(in - 0.6 - (7 - h) * 0.2) < 0.7) pile.put(px, foot + 1 + h, pz, BEAM);
        }
    }
    private void mock(Work w, double[] p, int foot, double wide, int high, double door) {
        int n = (int) wide + 2;
        for (int px = (int) p[0] - n; px <= p[0] + n; px++) for (int pz = (int) p[1] - n; pz <= p[1] + n; pz++) {
            double q = Math.hypot(px + 0.5 - p[0], pz + 0.5 - p[1]), a = Math.atan2(pz + 0.5 - p[1], px + 0.5 - p[0]), off = turned(a, door);
            if (q > wide || q < wide - 1.2 || off > 1.7) continue;
            for (int y = Math.min(foot, dug(px, pz)) - 1; y <= foot + high - 7 * noise.even(px, pz, 4, 1351); y++) {
                int h = y - foot;
                if (h > 0 && h < 5 && off * q < 1.6) continue;
                w.pile().put(px, y, pz, h == high - 3 ? TRIM : wall(px, y, pz));
            }
            if (Math.abs(off - 0.9) * q < 0.6) Kigume.tube(w.pile(), new double[]{p[0] + 2 * Math.cos(a), dug((int) p[0], (int) p[1]), p[1] + 2 * Math.sin(a)}, new double[]{px + 0.5, foot + 10, pz + 0.5}, 0.6, BEAM, false);
        }
    }
    /** An arch and its reflection: the upper half stands, the lower is drawn in pale stone on the road. */
    private void gate(Work w) {
        double[] m = at(way, rim(way));
        double c = Math.cos(way), s = Math.sin(way);
        int foot = floor(m[0], m[1]);
        for (int px = (int) m[0] - 16; px <= m[0] + 16; px++) for (int pz = (int) m[1] - 16; pz <= m[1] + 16; pz++) {
            double u = (px + 0.5 - m[0]) * c + (pz + 0.5 - m[1]) * s, v = -(px + 0.5 - m[0]) * s + (pz + 0.5 - m[1]) * c;
            for (int y = Math.min(foot, dug(px, pz)) - 2; y <= foot + 19; y++) {
                double q = Math.hypot(v, Math.max(0, y - foot) * 0.8), deep = 3.4 - 0.1 * Math.max(0, y - foot);
                if (q < 6.6 || q > 13 || Math.abs(u) > deep || v * real < 0 && q > 9 && noise.even(px + 0.4 * y, pz, 5, 1352) > 0.5) continue;
                w.pile().put(px, y, pz, q < 7.8 || q > 12 ? TRIM : wall(px, y, pz));
            }
        }
        for (int g = -1; g <= 1; g += 2) {
            int px = (int) Math.floor(m[0] - 7 * c - 5 * g * s), pz = (int) Math.floor(m[1] - 7 * s + 5 * g * c);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 5, colors(), facing(way));
        }
        double[] p = at(way, rim(way) - 14);
        int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), at, dug(at[0], at[1]) + 1, 4, 2, new int[]{3, 1, 1, 0});
    }

    // The water ---------------------------------------------------------------------------------

    private void water(Work w, Basin b) {
        double[] m = on((b.from + b.to) / 2, 0);
        for (int px = (int) m[0] - 19; px <= m[0] + 19; px++) for (int pz = (int) m[1] - 19; pz <= m[1] + 19; pz++) {
            double e = edge(b, px + 0.5, pz + 0.5);
            if (e < -2.2) continue;
            int g = dug(px, pz);
            if (e > 0) { for (int y = g + 1; y <= b.level; y++) w.pile().put(px, y, pz, WATER); w.pile().put(px, g, pz, noise.hash(px, pz, 1353) < 0.7 ? PALE : named("light_gray_concrete")); w.pile().put(px, g - 1, pz, wall(px, g - 1, pz)); }
            else for (int y = b.level - 4; y <= b.level + 1; y++) if (y <= b.level || e > -1.2) w.pile().put(px, y, pz, y > b.level ? TRIM : wall(px, y, pz));
        }
    }
    /** Blocks inside a pool's edge. */
    private double edge(Basin b, double px, double pz) {
        double u = Math.abs(u(px, pz) - (b.from + b.to) / 2) / ((b.to - b.from) / 2), v = Math.abs(v(px, pz)) / WATER_WIDE;
        return (1 - Math.pow(Math.pow(u, 4) + Math.pow(v, 4), 0.25)) * WATER_WIDE;
    }
    private Basin by(double px, double pz) {
        if (Math.abs(v(px, pz)) > WATER_WIDE + 4) return null;
        double u = u(px, pz);
        for (Basin b : basins) if (u > b.from - 2.6 && u < b.to + 2.6 && edge(b, px, pz) > -2.4) return b;
        return null;
    }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"silver refinery", "silver refinery", "mask maker", "mask maker", "mirror maker", "observatory", "dance hall", "dance hall", "wardrobe", "wardrobe", "assay house", "granary", "granary", "bakery", "smithy", "paint house", "infirmary"};
        for (String of : works) for (int n = 0; n < 400; n++) {
            boolean hall = of.equals("dance hall") || of.equals("observatory");
            double b = hall ? 7 : 5.2 + 0.6 * r.nextDouble(), a = hall ? 11 + 1.4 * r.nextDouble() : 8 + 1.6 * r.nextDouble();
            if (beside(r, r.nextInt(hall ? 2 : ROWS.length), 520 * (r.nextDouble() - 0.5), of, a, b, 0.55 + 0.45 * r.nextDouble())) break;
        }
        for (int n = 0; n < 5200; n++) beside(r, r.nextInt(ROWS.length), 560 * (r.nextDouble() - 0.5), "home", 4.8 + 1.8 * r.nextDouble(), 3.8 + 0.7 * r.nextDouble(), r.nextDouble());
        // And the same again over the water, where the ground lets it.
        for (Lot o : new ArrayList<>(lots)) {
            double[] p = on(u(o.x(), o.z()), -v(o.x(), o.z()));
            settle(new Lot("front", p[0], p[1], floor(p[0], p[1]), o.a(), o.b(), 2 * turn - o.turn(), 2 * turn - o.door(), Math.clamp(1.1 - o.whole() + 0.4 * (r.nextDouble() - 0.5), 0.1, 1)), 0.8, 8);
        }
        for (Lot o : lots) {
            boolean front = o.of().equals("front");
            part(o.of(), o.x(), o.z(), 1.2 * o.reach() + 4, o.floor() + 20, w -> { if (front) front(w, o); else house(w, o); });
            if (!front && !o.of().equals("home")) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())});
        }
        lots.stream().filter(o -> o.of().equals("home") && o.whole() > 0.4).limit(4).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        lots.stream().filter(o -> o.of().equals("front")).limit(2).forEach(o -> { int[] p = spot(o, 0, 0); marks.put("behind a front " + marks.size(), new int[]{p[0], dug(p[0], p[1]) + 1, p[1]}); });
        patrols(r, 90, 150);
    }
    private boolean beside(RandomSource r, int i, double u, String of, double half, double b, double left) {
        int out = r.nextBoolean() ? 1 : -1;
        double lean = (row(i, u + 3) - row(i, u - 3)) / 6;
        double[] p = on(u, row(i, u) + out * (b + 3.1 + 0.8 * r.nextDouble()));
        for (double[] o : posts) if (Math.hypot(p[0] - o[0], p[1] - o[1]) < o[2] + half + 4) return false;
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), half, b, turn + real * Math.atan(lean), turn - out * real * Math.PI / 2, Math.min(1, left)), 1.2, 8);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return Azogar.masonry(noise, px, y, pz); }
    @Override protected BlockState paving(int px, int pz) { return (px + pz & 1) == 0 ? PAVE : noise.hash(px, pz, 1354) < 0.8 ? TRIM : PAVE; }
    @Override protected BlockState band() { return TRIM; }
    @Override protected BlockState crest() { return TRIM; }
    @Override protected Guards.Colors colors() { return Azogar.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Azogar.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "bakery", "dance hall", "infirmary" -> "kitchen"; default -> null; }; }

    private double to(Lot o, double cx, double cz) { return Math.cos(o.turn() + Math.PI / 2 - o.door()) * o.across(cx, cz); }
    /** The face it shows the street: an arch in the middle, windows with pale frames, a crest that rises to a leaf's tip. Null for none. */
    private BlockState face(Lot o, double u, int h, int eave, int px, int y, int pz) {
        boolean wide = o.b() > 6;
        double door = wide ? 2.2 : 1.3, side = Math.abs(Math.abs(u) - 0.58 * o.a()), crest = eave + 3.4 * Math.pow(Math.max(0, 1 - Math.abs(u) / (0.9 * o.a())), 0.7);
        if (h > crest) return null;
        if (h > 0 && h <= (wide ? 4 : 3) && Math.abs(u) < door || h > 1 && h < eave - 1 && side < 0.8) return AIR;
        return h == eave || h > crest - 1 || Math.abs(u) < door + 1 && h <= (wide ? 5 : 4) || h > 0 && h < eave && side < 1.7 ? TRIM : wall(px, y, pz);
    }
    private void house(Work w, Lot o) {
        boolean home = o.of().equals("home"), hall = o.b() > 6;
        double a = o.a(), b = o.b();
        int f = o.floor(), eave = home ? 4 + (int) (1.6 * noise.hash((int) o.x(), (int) o.z(), 1355)) : hall ? 7 : 5, n = (int) (1.1 * a) + 3;
        for (int px = (int) o.x() - n; px <= o.x() + n; px++) for (int pz = (int) o.z() - n; pz <= o.z() + n; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = to(o, cx, cz), k = Math.pow(Math.pow(Math.abs(u) / a, 4) + Math.pow(Math.abs(v) / b, 4), 0.25), out = (k - 1) * b;
            if (k > 1) continue;
            boolean front = v > 0 && b * Math.pow(Math.max(0, 1 - Math.pow(Math.abs(u) / a, 4)), 0.25) - v < 1.05;
            for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && out < -1.05 ? home ? named("terracotta") : paving(px, pz) : wall(px, y, pz));
            for (int h = 1; h <= eave + 5; h++) {
                boolean gone = 0.8 * wear(px, f + h, pz) + 0.045 * h > 0.4 + 0.6 * o.whole();
                BlockState state = null;
                if (front) { state = face(o, u, h, eave, px, f + h, pz); if (gone && state != AIR) state = null; }
                else if (h < eave) state = out < -1.05 ? AIR : gone ? null : h == 2 && Math.abs(Math.IEEEremainder(u, 5)) < 0.6 ? AIR : wall(px, f + h, pz);
                // A flat roof with its beams, a rim about it, and a low dome over the bigger ones.
                else if (h == eave) state = gone ? null : out < -1.05 ? Math.floorMod((int) Math.floor(u), 3) == 0 ? BEAM : ROOF[(int) (noise.hash(px, pz, 1356) * 5)] : TRIM;
                else if (h == eave + 1 && out > -1.05) state = gone || noise.hash(px, pz, 1357) < 0.2 ? null : wall(px, f + h, pz);
                else if (!home) { double q = Math.hypot(u, v) / (0.74 * b), t = (h - eave) / (hall ? 5.0 : 3.6), s = q * q + t * t; if (s < 1.05 && s > 0.62 && !gone) state = Azogar.mirror(noise, px, f + h, pz); }
                if (state != null) w.pile().put(px, f + h, pz, state);
            }
        }
        furnish(w, o, 0.5 * b);
    }
    /** What stands for it on the other side: the same face, a stone thick, and beams behind. */
    private void front(Work w, Lot o) {
        double a = o.a(), b = o.b();
        int f = o.floor(), eave = b > 6 ? 7 : b > 5 ? 5 : 4, n = (int) (1.1 * a) + 3;
        for (int px = (int) o.x() - n; px <= o.x() + n; px++) for (int pz = (int) o.z() - n; pz <= o.z() + n; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = to(o, cx, cz), edge = b * Math.pow(Math.max(0, 1 - Math.pow(Math.min(1, Math.abs(u) / a), 4)), 0.25) - v;
            if (v < 0 || Math.abs(u) > a || edge < 0 || edge > 1.05) continue;
            for (int y = Math.min(dug(px, pz), f) - 1; y <= f + eave + 4; y++) {
                int h = y - f;
                boolean gone = h > 0 && 0.8 * wear(px, y, pz) + 0.06 * h > 0.42 + 0.55 * o.whole();
                BlockState state = h <= 0 ? wall(px, y, pz) : face(o, u, h, eave, px, y, pz);
                if (state != null && !gone) w.pile().put(px, y, pz, state);
            }
        }
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? 1 : -1;
        for (int g = -1; g <= 1; g += 2) {
            int[] p = spot(o, 0.8 * g * a, back * (0.86 * b - 1.6)), q = spot(o, 0.8 * g * a, back * (0.86 * b - 5));
            if (o.whole() < 0.3 && g > 0) continue;
            Kigume.tube(w.pile(), new double[]{q[0] + 0.5, dug(q[0], q[1]), q[1] + 0.5}, new double[]{p[0] + 0.5, f + eave - 0.5, p[1] + 0.5}, 0.55, BEAM, false);
        }
    }

    private void furnish(Work w, Lot o, double deep) {
        RandomSource r = w.r();
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, b = deep * back, a = 0.52 * o.a();
        BlockState cauldron = Blocks.CAULDRON.defaultBlockState();
        switch (o.of()) {
            case "silver refinery" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.5, b), y, k % 3 == 0 ? named("blast_furnace") : k % 2 == 0 ? cauldron : named("light_gray_concrete")); full(w, spot(o, a, 0), y); }
            case "mask maker" -> { set(w, spot(o, 0, b), y, named("smithing_table")); for (int k = -2; k <= 2; k++) if (k != 0) set(w, spot(o, k * 1.8, b), y, k % 2 == 0 ? named("skeleton_skull") : named("chiseled_quartz_block")); full(w, spot(o, a, 0), y); }
            case "mirror maker" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.5, b), y, k % 2 == 0 ? PALE : cauldron); full(w, spot(o, a, 0), y); }
            case "observatory" -> {
                for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.9, b), y, k == 0 ? named("lectern") : named("bookshelf"));
                int[] p = spot(o, a + 1.4, 0);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, 2, 0), y, 1, 1, new int[]{0, 0, 1, 0});
            }
            case "dance hall" -> {
                // They are still at it.
                for (int k = 0; k < 7; k++) { int[] p = spot(o, 5.5 * Math.cos(k * 0.9), 3 * Math.sin(k * 0.9)); if (free(w, p, y)) w.pile().live(p[0], y, p[1], Azogar.figure(r, r.nextDouble() * 6.283)); }
                keepers(w.pile(), spot(o, 0, 0), y, 3, 2, new int[]{3, 1, 0, 0});
                full(w, spot(o, a + 1, b), y);
            }
            case "wardrobe" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.5, b), y, k % 3 == 0 ? named("loom") : named(CLOTH[Math.floorMod(k, 4)])); int[] p = spot(o, a, 0); if (free(w, p, y)) w.pile().live(p[0], y, p[1], Azogar.figure(r, o.door())); full(w, spot(o, -a, 0), y); }
            case "assay house" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.7, b), y, k % 2 == 0 ? named("lectern") : named("grindstone")); full(w, spot(o, a, 0), y); }
            case "granary" -> { for (int k = -3; k <= 3; k++) for (int h = 0; h < 1 + r.nextInt(2); h++) set(w, spot(o, k * 1.4, b), y + h, Blocks.HAY_BLOCK.defaultBlockState()); full(w, spot(o, a, 0), y); }
            case "bakery" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.6, b), y, k % 2 == 0 ? named("furnace") : named("bricks")); full(w, spot(o, a, 0), y); }
            case "smithy" -> { set(w, spot(o, 0, b), y, named("blast_furnace")); set(w, spot(o, 1.6, b), y, named("anvil")); set(w, spot(o, -1.6, b), y, named("grindstone")); full(w, spot(o, a, 0), y); }
            case "paint house" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.5, b), y, k % 2 == 0 ? cauldron : named(k > 0 ? "pink_terracotta" : "white_terracotta")); full(w, spot(o, a, 0), y); }
            case "infirmary" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.7, b), y, k % 2 == 0 ? named("white_carpet") : cauldron); full(w, spot(o, a, 0), y); }
            default -> {
                set(w, spot(o, -a, b), y, named(CLOTH[r.nextInt(4)]));
                if (r.nextInt(3) > 0) set(w, spot(o, a, b), y, r.nextInt(3) == 0 ? named("crafting_table") : BARREL);
                if (r.nextInt(4) == 0) set(w, spot(o, 0, b), y, named("furnace"));
                if (r.nextInt(16) == 0) full(w, spot(o, a, -b * 0.5), y);
            }
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }
    /** Along the water, in twos, on either side: some of them facing one another across it still. */
    private void figures(RandomSource r) {
        for (Basin b : basins) for (int s = -1; s <= 1; s += 2) {
            if (r.nextInt(4) == 0) continue;
            double[] p = on((b.from + b.to) / 2, s * 10.6);
            double facing = turn - s * real * Math.PI / 2;
            part("figure", p[0], p[1], 2, floor(p[0], p[1]) + 6, w -> {
                int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), g = dug(px, pz);
                w.pile().put(px, g + 1, pz, PALE);
                w.pile().live(px, g + 2, pz, Azogar.figure(w.r(), facing));
            });
        }
    }

    // Ground ------------------------------------------------------------------------------------

    private boolean blocked(double px, double pz, double room) { for (Lot o : lotsBy((int) Math.floor(px), (int) Math.floor(pz))) if (o.outside(px, pz) < room) return true; return false; }
    private int bed(double cx, double cz) {
        double in = in(cx, cz), d = from(cx, cz), v = Math.abs(v(cx, cz));
        if (d < 100 || in < 5 || in > 40 || v < 46 || way(cx, cz) < 3 || blocked(cx, cz, 2.5)) return -1;
        for (double[] o : posts) if (Math.hypot(cx - o[0], cz - o[1]) < o[2] + 5) return -1;
        double k = in / 6.5;
        return Math.abs(k - Math.rint(k)) > 0.4 ? -1 : 40 + (int) Math.rint(k);
    }
    private void fields() {
        int size = 28;
        for (int i = -WIDE; i < WIDE; i += size) for (int j = -WIDE; j < WIDE; j += size) {
            int px0 = x + i, pz0 = z + j;
            double mx = px0 + size / 2.0, mz = pz0 + size / 2.0;
            boolean any = false;
            for (int k = 0; k < 64 && !any; k++) any = bed(px0 + 2 + k % 8 * 3.4, pz0 + 2 + k / 8 * 3.4) >= 0;
            if (any && v(mx, mz) > -30) part("field", mx, mz, size * 0.72, floor(mx, mz) + 26, w -> grown(w, px0, pz0, size));
        }
    }
    private void grown(Work w, int px0, int pz0, int size) {
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int bed = bed(px + 0.5, pz + 0.5);
            if (bed < 0 || v(px + 0.5, pz + 0.5) < 0) continue;
            BlockState on = cover(px, pz);
            double one = noise.hash(px, pz, 1358);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.3 && on == null) w.pile().put(px, dug(px, pz) + 1, pz, named("short_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed, CROPS.length)]);
            crop = crop.is(Blocks.BEETROOTS) ? crop.setValue(BlockStateProperties.AGE_3, Math.min(3, (int) (1 + 3 * one))) : crop.setValue(BlockStateProperties.AGE_7, Math.min(7, (int) (3 + 6 * one)));
            w.pile().put(px, dug(px, pz) + 1, pz, crop);
        }
    }
    @Override protected double dig(double px, double pz, double height) {
        for (double[] o : posts) { double q = Math.hypot(px - o[0], pz - o[1]) - o[2]; if (q < 12) { double t = Math.clamp((q - 4) / 8, 0, 1); height = o[3] * (1 - t) + height * t; } }
        Basin b = by(px, pz);
        return b == null ? height : edge(b, px, pz) > 0 ? b.level - 3 : b.level;
    }
    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, a = Math.atan2(cz - z, cx - x), q = from(cx, cz), off = turned(a, way) * q, past = q - rim(way);
        double road = past > -20 && turned(a, way) < 1 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 1359)) / 9, (past - 30) / 16) : 1;
        return Math.clamp(Math.min(road, in(cx, cz) > -4 ? 0 : Math.min(1, (-in(cx, cz) - 5) / 10)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 1360) + 0.45 * noise.hash(px, pz, 1361);
        if (in < -8 && w >= 0) return null;
        if (w < 0) return mix < 0.4 ? PAVE : mix < 0.52 ? TRIM : mix < 0.7 ? named("terracotta") : mix < 0.86 ? GRAVEL : DIRT;
        BlockState own = court.cover(px, pz);
        if (own != null) return own;
        int bed = bed(cx, cz);
        if (bed >= 0) return v(cx, cz) < 0 ? mix < 0.7 ? (bed & 1) == 0 ? RAKED : GRAVEL : null : mix < 0.62 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return w < 2.5 && mix < 0.4 ? named("terracotta") : mix < 0.2 ? DIRT : null;
    }
}
