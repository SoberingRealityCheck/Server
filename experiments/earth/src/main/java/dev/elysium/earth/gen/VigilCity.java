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
 * The city about {@link Veillaye}: ring within ring, each let through only on the side away from the last, so that whoever came walked round
 * and round, nearer each time, all night. Every house has its door and its one window toward the light and a blind back to the rest of the
 * world. They baked and dipped candles in between; those who had finished watching lie in the outer ring, among the fields.
 */
final class VigilCity extends City {
    private static final BlockState LOG = named("spruce_log"), BOARD = named("spruce_planks"), POST = named("tuff_brick_wall"), GRAVEL = named("gravel"), PAD = named("polished_tuff"), WAX = named("honeycomb_block"), SLAB = named("polished_andesite");
    private static final BlockState[] ROOF = {named("cyan_terracotta"), named("cyan_terracotta"), named("gray_terracotta"), named("tuff"), named("cyan_terracotta")};
    private static final String[] CROPS = {"wheat", "wheat", "carrots", "wheat", "beetroots"};
    private static final double[] RINGS = {106, 136, 167, 199, 232, 266};

    private final Veillaye light;
    /** The way the gate looks, and how many rings close all round. */
    private final double way;
    private final int whole;
    private final double[] sway = new double[2];
    private final List<double[]> posts = new ArrayList<>();

    VigilCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, seed, gloom, noise, decay, land);
        RandomSource r = RandomSource.create(seed ^ 0x564947494CL);
        double wide = 302 + 14 * r.nextDouble(), first = r.nextDouble();
        for (int i = 0; i < 2; i++) sway[i] = 6.283 * r.nextDouble();
        reachOut(150, a -> wide + 12 * Math.cos(12 * a + first));
        double least = 1e9, best = 1e9, to = 0;
        for (double d : rim) least = Math.min(least, d);
        int n = 1;
        while (n < RINGS.length && 1.046 * RINGS[n] < least - 13) n++;
        whole = n;
        // The gate is where the road climbs least.
        for (int k = 0; k < 48; k++) {
            double a = k * Math.PI / 24, sum = 6 * r.nextDouble(), last = h(a, RINGS[whole - 1]);
            for (double d = RINGS[whole - 1] + 6; d < rim(a) + 24; d += 6) { sum += Math.abs(h(a, d) - last); last = h(a, d); }
            if (sum < best) { best = sum; to = a; }
        }
        way = to;
        light = new Veillaye(x, z, seed, gloom, noise, decay, land, through(0));
        heart = light;
        kingdom = Veillaye.WHOSE;
        stone = light.stone;
        streets();
        walls(r);
        plots(r);
        rails();
        fields();
    }

    // The plan ----------------------------------------------------------------------------------

    private double h(double a, double d) { double[] p = at(a, d); return eased().applyAsDouble(p[0], p[1]); }
    /** The way one goes in from a ring to the next nearer one: from side to side. */
    private double through(int ring) { return way + Math.PI * (whole - ring); }
    private double from(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }
    private double bearing(double px, double pz) { return Math.atan2(pz - z - 0.5, px - x - 0.5); }
    /** No ring is a true circle: they swell and draw in together, more the further out. */
    private double bow(int i, double a) { return RINGS[i] * (1 + 0.026 * Math.sin(2 * a + sway[0]) + 0.02 * Math.sin(3 * a + sway[1])) + 1.4 * Math.sin(7 * a + 2 * i); }
    private void lane(double half, double[] p, double[] q) { if (in(p[0], p[1]) > 11 && in(q[0], q[1]) > 11) street(half, p, q); }
    private void streets() {
        for (int i = 0; i < RINGS.length; i++) for (double a = 0; a < 2 * Math.PI; a += 0.03) lane(1.9, at(a, bow(i, a)), at(a + 0.03, bow(i, a + 0.03)));
        for (int i = 0; i < whole; i++) { double a = through(i), in = i == 0 ? 40 : bow(i - 1, a), to = bow(i, a); for (double d = in; d < to; d += 5) street(2.1, at(a, d), at(a, Math.min(to, d + 5))); }
        for (double d = bow(whole - 1, way); d < rim(way) + 16; d += 5) street(2.4, at(way, d), at(way, d + 5));
        // Where the outer rings do not close, plain ways lead on to what there is of them.
        for (int i = whole; i < RINGS.length; i++) for (int k = 0; k < 7; k++) { double a = way + 0.5 + k * 0.88; lane(1.5, at(a, bow(i - 1, a)), at(a, bow(i, a))); }
    }
    @Override protected boolean open(double px, double pz) { return from(px, pz) > 100; }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        for (int k = 0; k < 6; k++) {
            double a = way + (k + 0.5) * Math.PI / 3, wide = 8.8 + 1.2 * r.nextDouble(), still = 0.35 + 0.65 * r.nextDouble();
            double[] p = at(a, rim(a) - 3);
            int foot = floor(p[0], p[1]), high = Math.min(17 + r.nextInt(6), (int) (3.5 * (wide - 3.6)));
            double door = a + Math.PI;
            posts.add(new double[]{p[0], p[1], wide, foot, door});
            part("fort", p[0], p[1], wide + 6, foot + high + 30, w -> { drum(w, p[0], p[1], foot, wide, high, 0.62, door, door + 4 / wide, still); if (still > 0.7) bud(w.pile(), p[0], foot + high + 4, p[1], wide + 1.2, 20, 1.2, true); });
            if (still > 0.5) marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        double[] g = at(way, rim(way)), in = at(way, rim(way) - 9);
        part("gate", g[0], g[1], 17, floor(g[0], g[1]) + 32, this::gate);
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], b = a + Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI);
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = {(p[0] + q[0]) / 2, (p[1] + q[1]) / 2};
            double half = Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 4;
            part("wall", m[0], m[1], half + 2, (int) Math.max(floor(m[0], m[1]), Math.max(floor(p[0], p[1]), floor(q[0], q[1]))) + 18, w -> rampart(w.pile(), m, half));
        }
    }
    /** Stone, blind to the outside, its top drawn up in low points like the rim of a cup. */
    private void rampart(Masonry pile, double[] m, double half) {
        for (int px = (int) (m[0] - half); px <= m[0] + half; px++) for (int pz = (int) (m[1] - half); pz <= m[1] + half; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), a = bearing(cx, cz);
            if (Math.hypot(cx - m[0], cz - m[1]) > half || in < -2.4 || in > 1.8 || way(cx, cz) < 3 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            double left = noise.even(cx, cz, 23, 1260), high = 8 + 3.2 * Math.abs(Math.sin(18 * a)), stands = (left < 0.3 ? high * (0.1 + 2.4 * left) : high) + 1.2 * (noise.hash(px, pz, 1261) - 0.5);
            int foot = dug(px, pz), level = floor(cx, cz);
            for (int y = Math.min(foot, level) - 2; y <= level + stands; y++) {
                double h = Math.max(0, y - level);
                if (Math.abs(in + 0.3) > 2.1 - 0.08 * h) continue;
                pile.put(px, y, pz, h == 6 && in < -0.6 ? band() : wall(px, y, pz));
            }
        }
    }
    /** Two leaves that lean together over the road. */
    private void gate(Work w) {
        double[] m = at(way, rim(way));
        double c = Math.cos(way), s = Math.sin(way);
        int foot = floor(m[0], m[1]);
        double[] cut = {1, 0.45 + 0.5 * w.r().nextDouble()};
        for (int px = (int) m[0] - 17; px <= m[0] + 17; px++) for (int pz = (int) m[1] - 17; pz <= m[1] + 17; pz++) {
            double u = (px + 0.5 - m[0]) * c + (pz + 0.5 - m[1]) * s, v = -(px + 0.5 - m[0]) * s + (pz + 0.5 - m[1]) * c;
            for (int g = 0; g < 2; g++) for (int y = Math.min(foot, dug(px, pz)) - 3; y <= foot + 27 * cut[g] - (cut[g] < 1 ? 5 * noise.even(px, pz, 3, 1262) : 0); y++) {
                double t = Math.clamp((y - foot) / 27.0, 0, 1), o = (g == 0 ? v : -v) - (6.2 + 4.6 * Math.sin(t * 2.6) - 8.2 * Math.pow(t, 2.4)) + u * u / 26, wide = 7.2 * Math.pow(Math.max(0, Math.sin(Math.min(1, 0.3 + 0.7 * t) * Math.PI)), 0.6) + 0.5;
                if (Math.abs(u) > wide || Math.abs(o) > 1.9 - 0.7 * t) continue;
                w.pile().put(px, y, pz, o < -0.4 && noise.even(px, pz + 0.5 * y, 4, 1263) > 0.45 ? ROOF[2] : wall(px, y, pz));
            }
        }
        for (int g = -1; g <= 1; g += 2) {
            double[] f = {m[0] - 9 * c - 5 * g * s, m[1] - 9 * s + 5 * g * c};
            int px = (int) Math.floor(f[0]), pz = (int) Math.floor(f[1]);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 5, colors(), facing(way));
        }
        double[] p = at(way, rim(way) - 14);
        int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), at, dug(at[0], at[1]) + 1, 4, 2, new int[]{3, 1, 1, 0});
    }
    /** What they put over everything: a roof like a bud about to open. */
    private void bud(Masonry pile, double cx, int foot, double cz, double wide, double rise, double thick, boolean posts) {
        int n = (int) wide + 2;
        for (int px = (int) cx - n; px <= cx + n; px++) for (int pz = (int) cz - n; pz <= cz + n; pz++) {
            double q = Math.hypot(px + 0.5 - cx, pz + 0.5 - cz), a = Math.atan2(pz + 0.5 - cz, px + 0.5 - cx), rib = 0.7 * Math.abs(Math.cos(3 * a));
            if (posts && q < wide - 1.6 && q > wide - 2.8 && Math.abs(Math.IEEEremainder(a, Math.PI / 4)) * q < 0.7) for (int h = -3; h < 0; h++) pile.put(px, foot + h, pz, LOG);
            for (int h = 0; h <= rise; h++) {
                double t = h / rise, side = (wide + rib) * Math.pow(1 - t, 0.8) * (1 + 0.35 * Math.sin(Math.PI * t));
                if (q < side && q > side - thick - 0.8 && noise.even(px + h, pz, 5, 1264) < 0.74) pile.put(px, foot + h, pz, ROOF[(int) (noise.hash(px, pz + h, 1265) * 5)]);
            }
        }
    }

    /** Between a street and the next ring in stands a wall, waist high in most places by now. Beside it, candles. */
    private void rails() {
        for (int i = 0; i < RINGS.length; i++) for (double a = 0; a < 2 * Math.PI; a += 26 / RINGS[i]) {
            int ring = i;
            double from = a, to = a + 26 / RINGS[i];
            double[] m = at(a + 13 / RINGS[i], bow(i, a + 13 / RINGS[i]) - 4);
            if (in(m[0], m[1]) < 24) continue;
            part("rail", m[0], m[1], 17, floor(m[0], m[1]) + 9, w -> rail(w, ring, from, to));
        }
    }
    private void rail(Work w, int ring, double from, double to) {
        for (double a = from; a < to; a += 0.6 / RINGS[ring]) {
            double[] p = at(a, bow(ring, a) - 3.6);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), g = dug(px, pz);
            double left = noise.even(px, pz, 8, 1266);
            if (way(p[0], p[1]) < 1 || left < 0.3 || blocked(p[0], p[1], 1.4)) continue;
            int high = left > 0.62 ? 3 : left > 0.45 ? 2 : 1;
            for (int y = g; y <= g + high; y++) w.pile().put(px, y, pz, y == g + high && high > 1 ? POST : wall(px, y, pz));
        }
        for (double a = from + 4 / RINGS[ring]; a < to; a += 9 / RINGS[ring]) {
            double[] p = at(a, bow(ring, a) - 2.6);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), g = dug(px, pz);
            if (way(p[0], p[1]) < 0.3 || w.pile().get(px, g + 1, pz) != null || blocked(p[0], p[1], 0.6)) continue;
            int kind = w.r().nextInt(5);
            if (kind < 2) { w.pile().put(px, g + 1, pz, POST); w.pile().put(px, g + 2, pz, Veillaye.candle(1 + w.r().nextInt(4), w.r().nextInt(9) == 0)); }
            else if (kind < 4) w.pile().put(px, g + 1, pz, Veillaye.candle(1 + w.r().nextInt(4), false));
        }
    }
    private boolean blocked(double px, double pz, double room) { for (Lot o : lotsBy((int) Math.floor(px), (int) Math.floor(pz))) if (o.outside(px, pz) < room) return true; return false; }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"school of hours", "pilgrim hall", "pilgrim hall", "pilgrim hall", "bakery", "bakery", "candle works", "candle works", "bee house", "bee house", "granary", "granary", "bell founder", "smithy", "infirmary", "weaver"};
        for (String of : works) for (int n = 0; n < 400; n++) {
            boolean hall = of.equals("pilgrim hall") || of.equals("school of hours");
            double b = hall ? 6.8 : 5 + 0.7 * r.nextDouble(), a = hall ? 11 + 2 * r.nextDouble() : 7.4 + 1.6 * r.nextDouble();
            if (beside(r, hall ? r.nextInt(Math.min(4, RINGS.length)) : 1 + r.nextInt(RINGS.length - 1), r.nextDouble() * 6.283, of, a, b, 0.55 + 0.45 * r.nextDouble())) break;
        }
        // In rows, shoulder to shoulder, as near as each could get.
        for (int i = 0; i < RINGS.length; i++) for (double a = r.nextDouble() * 0.1; a < 2 * Math.PI; ) {
            double half = 4.6 + 1.6 * r.nextDouble();
            boolean took = r.nextInt(12) > 0 && beside(r, i, a, "home", half, 3.9 + 0.6 * r.nextDouble(), Math.clamp(0.25 + 0.9 * r.nextDouble() - (i == 0 ? 0.25 : 0), 0.05, 1));
            a += (took ? 2 * half + 2.2 : 4) / RINGS[i];
        }
        for (Lot o : lots) {
            part(o.of(), o.x(), o.z(), 1.2 * o.reach() + 4, o.floor() + (o.of().equals("home") ? 17 : 24), w -> house(w, o));
            if (!o.of().equals("home")) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())});
        }
        lots.stream().filter(o -> o.of().equals("home") && o.whole() > 0.4).limit(5).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        patrols(r, 108, 150);
    }
    private boolean beside(RandomSource r, int i, double a, String of, double half, double b, double left) {
        double[] p = at(a, bow(i, a) + 1.9 + 1.6 + b);
        for (double[] o : posts) if (Math.hypot(p[0] - o[0], p[1] - o[1]) < o[2] + half + 4) return false;
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), half, b, a + Math.PI / 2, a + Math.PI, left), 1, 8);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return Veillaye.masonry(noise, px, y, pz); }
    @Override protected BlockState paving(int px, int pz) { double one = noise.hash(px, pz, 1267); return one < 0.5 ? PAD : one < 0.8 ? named("tuff") : named("andesite"); }
    @Override protected BlockState band() { return named("chiseled_tuff_bricks"); }
    @Override protected BlockState crest() { return POST; }
    @Override protected Guards.Colors colors() { return Veillaye.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Veillaye.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "bakery", "pilgrim hall", "infirmary" -> "kitchen"; default -> null; }; }

    /** Blind walls and a tall pointed roof; the light side is open: a door, and a pane as high as the wall. */
    private void house(Work w, Lot o) {
        RandomSource r = w.r();
        boolean home = o.of().equals("home"), hall = o.b() > 6;
        double a = o.a(), b = o.b(), rise = (home ? 1.9 : 1.7) * b;
        int f = o.floor(), eave = home ? 4 : hall ? 6 : 5, n = (int) (1.1 * a) + 4;
        for (int px = (int) o.x() - n; px <= o.x() + n; px++) for (int pz = (int) o.z() - n; pz <= o.z() + n; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = o.across(cx, cz), k = Math.pow(Math.pow(Math.abs(u) / a, 2.8) + Math.pow(Math.abs(v) / b, 2.8), 1 / 2.8), out = (k - 1) * b, to = Math.cos(o.turn() + Math.PI / 2 - o.door()) * v;
            if (out > 1.4) continue;
            if (k <= 1) for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && out < -1.05 ? home ? BOARD : paving(px, pz) : wall(px, y, pz));
            for (int h = 1; h <= eave + rise + 1; h++) {
                double worn = 0.8 * wear(px, f + h, pz) + 0.035 * h, t = (h - eave) / rise, side = 1.28 * Math.pow(Math.max(0, 1 - t), 0.75) * (1 + 0.16 * Math.sin(Math.PI * Math.clamp(t, 0, 1)));
                boolean gone = worn > 0.42 + 0.6 * o.whole();
                BlockState state = null;
                if (h <= eave && k <= 1) {
                    boolean door = to > 0 && Math.abs(u) < 1.2 && h <= 3, pane = to > 0 && h > 1 && h < eave && Math.abs(Math.abs(u) - 0.52 * a) < (home ? 0.8 : 1.2);
                    state = out < -1.05 || door || pane ? AIR : gone ? null : h == eave ? band(px, pz) : wall(px, f + h, pz);
                } else if (h > eave && k < side) state = k > side - 0.3 || h > eave + rise - 1 ? gone ? null : ROOF[(int) (noise.hash(px, pz + h, 1268) * 5)] : AIR;
                if (state != null) w.pile().put(px, f + h, pz, state);
            }
        }
        furnish(w, o, 0.55 * b);
    }
    private BlockState band(int px, int pz) { return noise.hash(px, pz, 1269) < 0.8 ? PAD : named("tuff"); }

    private void furnish(Work w, Lot o, double deep) {
        RandomSource r = w.r();
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, b = deep * back, a = 0.55 * o.a();
        switch (o.of()) {
            case "school of hours" -> {
                for (int k = -3; k <= 3; k++) set(w, spot(o, k * 2, b), y, k == 0 ? named("lectern") : k % 2 == 0 ? named("bookshelf") : POST);
                for (int k = -2; k <= 2; k++) set(w, spot(o, k * 2.6, 0), y, Veillaye.candle(1 + Math.abs(k), false));
                int[] p = spot(o, a + 2, b * 0.5);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, 3, 1), y, 1, 1, new int[]{0, 0, 1, 0});
            }
            case "pilgrim hall" -> {
                for (int k = -4; k <= 4; k++) if (r.nextInt(4) > 0) set(w, spot(o, k * 1.9, b), y, named(r.nextInt(3) == 0 ? "yellow_carpet" : "gray_carpet"));
                full(w, spot(o, a, 0), y);
                keepers(w.pile(), spot(o, -3, 0), y, 3, 1, new int[]{3, 1, 0, 0});
            }
            case "bakery" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.5, b), y, k % 2 == 0 ? named("furnace") : named("bricks")); set(w, spot(o, a, 0), y, Blocks.HAY_BLOCK.defaultBlockState()); full(w, spot(o, -a, 0), y); }
            case "candle works" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.5, b), y, k % 3 == 0 ? Blocks.CAULDRON.defaultBlockState() : k % 2 == 0 ? WAX : Veillaye.candle(4, false)); full(w, spot(o, a, 0), y); }
            case "bee house" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.7, b), y, k % 2 == 0 ? named("beehive") : WAX); full(w, spot(o, a, 0), y); }
            case "granary" -> { for (int k = -3; k <= 3; k++) for (int h = 0; h < 1 + r.nextInt(3); h++) set(w, spot(o, k * 1.4, b), y + h, Blocks.HAY_BLOCK.defaultBlockState()); full(w, spot(o, a, 0), y); }
            case "bell founder" -> { set(w, spot(o, 0, b), y, named("blast_furnace")); set(w, spot(o, 2, b), y, named("bell")); set(w, spot(o, -2, b), y, Blocks.CAULDRON.defaultBlockState()); full(w, spot(o, a, 0), y); }
            case "smithy" -> { set(w, spot(o, 0, b), y, named("blast_furnace")); set(w, spot(o, 1.6, b), y, named("anvil")); set(w, spot(o, -1.6, b), y, named("grindstone")); full(w, spot(o, a, 0), y); }
            case "infirmary" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.7, b), y, k % 2 == 0 ? named("white_carpet") : Blocks.CAULDRON.defaultBlockState()); full(w, spot(o, a, 0), y); }
            case "weaver" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.6, b), y, k % 2 == 0 ? named("loom") : named("yellow_wool")); full(w, spot(o, a, 0), y); }
            default -> {
                // A candle in the window, always.
                set(w, spot(o, 0.52 * o.a(), -b), y, r.nextInt(12) == 0 ? Veillaye.candle(1, true) : Veillaye.candle(1 + r.nextInt(3), false));
                set(w, spot(o, -a, b), y, named(r.nextBoolean() ? "gray_wool" : "yellow_wool"));
                if (r.nextInt(3) > 0) set(w, spot(o, a, b), y, r.nextInt(3) == 0 ? named("crafting_table") : BARREL);
                if (r.nextInt(4) == 0) set(w, spot(o, 0, b), y, named("furnace"));
                if (r.nextInt(18) == 0) full(w, spot(o, -a, -b * 0.4), y);
            }
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    // Ground ------------------------------------------------------------------------------------

    /** Which part of the outer ring: every third is for the dead. */
    private int share(double px, double pz) { return Math.floorMod((int) Math.floor((bearing(px, pz) - way) / (Math.PI / 6)), 12); }
    private int bed(double cx, double cz) {
        double in = in(cx, cz), d = from(cx, cz);
        if (d < 118 || in < 5 || in > 44 || way(cx, cz) < 3) return -1;
        if (blocked(cx, cz, 2.5)) return -1;
        for (double[] o : posts) if (Math.hypot(cx - o[0], cz - o[1]) < o[2] + 5) return -1;
        double k = in / 6.5, edge = Math.IEEEremainder(bearing(cx, cz) - way, Math.PI / 6);
        if (Math.abs(edge) * d < 1.6 || Math.abs(k - Math.rint(k)) > 0.4) return -1;
        return (int) Math.rint(k) + 10 * share(cx, cz);
    }
    private boolean dead(int bed) { return bed / 10 % 3 == 0; }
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
            double one = noise.hash(px, pz, 1270);
            int g = dug(px, pz);
            if (dead(bed)) {
                // A stone at the head, toward the light, and a candle before it.
                double off = in(px + 0.5, pz + 0.5) - 6.5 * (bed % 10), side = Math.IEEEremainder(bearing(px + 0.5, pz + 0.5) * from(px + 0.5, pz + 0.5), 4.5);
                if (Math.abs(side) < 0.55 && Math.abs(off - 1) < 0.55 && one < 0.85) { w.pile().put(px, g + 1, pz, one < 0.2 ? PAD : POST); if (one > 0.5) w.pile().put(px, g + 2, pz, POST); }
                else if (Math.abs(side) < 0.55 && Math.abs(off) < 0.5 && one < 0.4) w.pile().put(px, g + 1, pz, Veillaye.candle(1 + (int) (8 * one), false));
                else if (one > 0.86) w.pile().put(px, g + 1, pz, named(one > 0.95 ? "oxeye_daisy" : "short_grass"));
                continue;
            }
            BlockState on = cover(px, pz);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.3 && on == null) w.pile().put(px, g + 1, pz, named("short_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed, CROPS.length)]);
            crop = crop.is(Blocks.BEETROOTS) ? crop.setValue(BlockStateProperties.AGE_3, Math.min(3, (int) (1 + 3 * one))) : crop.setValue(BlockStateProperties.AGE_7, Math.min(7, (int) (3 + 6 * one)));
            w.pile().put(px, g + 1, pz, crop);
        }
    }
    @Override protected double dig(double px, double pz, double height) {
        for (double[] o : posts) { double q = Math.hypot(px - o[0], pz - o[1]) - o[2]; if (q < 12) { double t = Math.clamp((q - 4) / 8, 0, 1); height = o[3] * (1 - t) + height * t; } }
        return height;
    }
    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, a = bearing(cx, cz), q = from(cx, cz), off = turned(a, way) * q, past = q - rim(way);
        double road = past > -20 && turned(a, way) < 1 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 1271)) / 9, (past - 30) / 16) : 1;
        return Math.clamp(Math.min(road, in(cx, cz) > -4 ? 0 : Math.min(1, (-in(cx, cz) - 5) / 10)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 1272) + 0.45 * noise.hash(px, pz, 1273);
        if (in < -8 && w >= 0) return null;
        if (w < 0 && from(cx, cz) > 46) return mix < 0.42 ? PAD : mix < 0.6 ? named("tuff") : mix < 0.74 ? GRAVEL : mix < 0.88 ? DIRT : null;
        BlockState own = light.cover(px, pz);
        if (own != null) return own;
        int bed = bed(cx, cz);
        if (bed >= 0) return dead(bed) ? mix < 0.14 ? DIRT : null : mix < 0.62 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return w < 2.5 && mix < 0.4 ? DIRT : mix < 0.12 ? named("moss_block") : mix < 0.2 ? DIRT : null;
    }
}
