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
 * The city of the healers, about the spring that is its heart ({@link Mananthal}): a flower of five petals, one for each kind of
 * care. Whoever came was washed first, so the road enters by the baths; the seed deals out the wards, the herb gardens, the
 * kitchens with their fields, and the resting ground among the other four. A stream runs down the middle of each of those, in
 * long still steps, and lanes bend out on either side of it. The wall curls outward like the rim of a petal, with a tower in every fold.
 */
final class FlowerCity extends City {
    private static final int PETALS = 5, FROM = 108, STEP = 14;
    private static final double HUB = 101, FOLD = Math.PI / PETALS;
    enum Care { BATHS, WARDS, HERBS, KITCHENS, REST }

    private static final BlockState[] CREAM = {named("smooth_sandstone"), named("smooth_sandstone"), named("sandstone"), named("cut_sandstone")}, WORN = {named("mossy_cobblestone"), named("sandstone"), named("moss_block")};
    private static final BlockState PALE = named("bone_block"), CHALK = named("calcite"), MOSS = named("moss_block"), GLOW = named("ochre_froglight"), TEAL = named("warped_planks"), GRAVEL = Blocks.GRAVEL.defaultBlockState(), SOD = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final String[] HERBS = {"cornflower", "azure_bluet", "oxeye_daisy", "allium", "dandelion", "fern", "poppy", "sweet_berry_bush"}, CROPS = {"wheat", "carrots", "potatoes", "beetroots"};

    /** A stream down a petal: which way, how it winds, how far it goes, and the height of the water in each of its steps. */
    private record Rill(double way, double phase, int to, int[] level) {}

    private final Mananthal spring;
    private final double way;
    private final Care[] care = new Care[PETALS];
    private final List<Rill> rills = new ArrayList<>();
    /** What stands in the wall's line: middle and girth. */
    private final List<double[]> posts = new ArrayList<>();

    FlowerCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, seed, gloom, noise, decay, land);
        spring = new Mananthal(x, z, seed, gloom, noise, decay, eased());
        heart = spring;
        stone = spring.stone;
        way = spring.begins();
        RandomSource r = RandomSource.create(seed ^ 0x464C4F574552L);
        List<Care> dealt = new ArrayList<>(List.of(Care.WARDS, Care.HERBS, Care.KITCHENS, Care.REST));
        care[0] = Care.BATHS;
        for (int k = 1; k < PETALS; k++) care[k] = dealt.remove(r.nextInt(dealt.size()));
        double tip = 312 + 22 * r.nextDouble(), fold = 0.56 + 0.08 * r.nextDouble();
        double[] each = new double[PETALS];
        for (int k = 0; k < PETALS; k++) each[k] = 0.93 + 0.07 * r.nextDouble();
        reachOut(126, a -> tip * each[petal(a)] * (fold + (1 - fold) * Math.pow(Math.abs(Math.cos(PETALS / 2.0 * (a - way))), 0.75)));
        streets();
        rills(r);
        walls(r);
        plots(r);
        beds();
    }

    // The plan ----------------------------------------------------------------------------------

    private int petal(double a) { return Math.floorMod((int) Math.round((a - way) / (2 * FOLD)), PETALS); }
    private double axis(int k) { return way + k * 2 * FOLD; }
    /** The way of a lane out along a petal, on one side of its middle: it swings wide, and comes back toward the tip. */
    private double lane(int k, int side, double d) { return axis(k) + side * (0.4 - 0.23 * Math.pow(d / 330, 2)); }

    /** How far out the lanes across a petal lie that reaches so far: at its tip, and once or twice on the way. */
    private static double[] cross(double rim) {
        double tip = rim - 30, long_ = tip - HUB;
        return long_ < 30 ? new double[0] : long_ < 110 ? new double[]{tip} : new double[]{HUB + 0.33 * long_, HUB + 0.68 * long_, tip};
    }

    private void streets() {
        for (int k = 0; k < 120; k++) street(1.8, at(k * Math.PI / 60, HUB), at((k + 1) * Math.PI / 60, HUB));
        List<double[]> main = new ArrayList<>(List.of(spring.end()));
        for (double d = 118; d < rim(way) + 14; d += 8) main.add(at(way + 5 / d * Math.sin(d / 24), d));
        street(2.4, main.toArray(double[][]::new));
        for (int k = 0; k < PETALS; k++) {
            double tip = rim(axis(k)) - 30;
            List<double[]> round = new ArrayList<>();
            for (int side = -1; side <= 1; side += 2) {
                List<double[]> line = new ArrayList<>();
                for (double d = HUB; d <= tip; d += 6) { double[] p = at(lane(k, side, d), d); if (in(p[0], p[1]) < 15) break; line.add(p); }
                if (line.size() > 1) street(1.5, line.toArray(double[][]::new));
            }
            // Across the petal: at its tip, and once on the way.
            for (double d : cross(rim(axis(k)))) {
                double a = lane(k, -1, d), b = lane(k, 1, d);
                for (int n = 0; n < 12; n++) { double[] p = at(a + (b - a) * n / 12, d), q = at(a + (b - a) * (n + 1) / 12, d); if (in(p[0], p[1]) > 15 && in(q[0], q[1]) > 15) street(1.5, p, q); }
            }
        }
    }

    // Water -------------------------------------------------------------------------------------

    private void rills(RandomSource r) {
        for (int k = 1; k < PETALS; k++) {
            int to = (int) rim(axis(k)) - 18, n = (to - FROM) / STEP;
            if (n < 2) continue;
            int[] level = new int[n];
            Rill made = new Rill(axis(k), 6 * r.nextDouble(), FROM + n * STEP, level);
            for (int i = 0; i < n; i++) {
                double least = 1e9;
                for (double d = FROM + i * STEP; d <= FROM + (i + 1) * STEP; d += 3.5) for (double off = -6; off <= 6; off += 4) least = Math.min(least, eased().applyAsDouble(on(made, d, off)[0], on(made, d, off)[1]));
                level[i] = (int) Math.floor(least) - 1;
            }
            rills.add(made);
        }
    }
    private static double winds(Rill s, double d) { return 4 * Math.sin((d - FROM) / 26 + s.phase); }
    private double[] on(Rill s, double d, double off) { off += winds(s, d); return new double[]{x + 0.5 + d * Math.cos(s.way) - off * Math.sin(s.way), z + 0.5 + d * Math.sin(s.way) + off * Math.cos(s.way)}; }
    private static double down(Rill s, double dx, double dz) { return dx * Math.cos(s.way) + dz * Math.sin(s.way); }
    /** Blocks from the edge of a stream's bed: negative in it. */
    private double edge(Rill s, double px, double pz) {
        double dx = px - x - 0.5, dz = pz - z - 0.5, d = down(s, dx, dz), off = -dx * Math.sin(s.way) + dz * Math.cos(s.way);
        return Math.max(Math.abs(off - winds(s, d)) - 2.6 - 0.7 * noise.even(px, pz, 9, 770), Math.max(FROM + 1.5 - d, d - s.to + 1.5));
    }
    private Rill rill(double px, double pz) {
        if (Math.hypot(px - x, pz - z) < FROM - 10) return null;
        for (Rill s : rills) if (edge(s, px, pz) < 6) return s;
        return null;
    }
    private double along(Rill s, double px, double pz) { return down(s, px - x - 0.5, pz - z - 0.5) - FROM; }
    private static int level(Rill s, double t) { return s.level[Math.clamp((int) Math.floor(t / STEP), 0, s.level.length - 1)]; }
    /** Whether water stands there: in the bed, but not on the sill of a step nor under a bridge. */
    private boolean wet(Rill s, double px, double pz) { double t = along(s, px, pz); return edge(s, px, pz) < 0 && !(t >= STEP && t % STEP < 1.2) && way(px, pz) >= 0.5; }

    @Override protected double dig(double px, double pz, double h) {
        Rill s = rill(px, pz);
        if (s == null) return h;
        double t = along(s, px, pz), e = edge(s, px, pz);
        if (wet(s, px, pz)) return level(s, t) - 2;
        // Its banks and sills are as high as the higher of two steps that meet there.
        int high = Math.max(level(s, t), Math.max(level(s, t - 2.6), level(s, t + 2.6)));
        if (e < 0 && way(px, pz) >= 0.5) return Math.max(level(s, t), level(s, t - 1.3));
        double k = Math.clamp(e / 6, 0, 1);
        return Math.max((high + 1) * (1 - k) + h * k, e < 2 ? high : -1e9);
    }
    @Override protected boolean open(double px, double pz) { Rill s = rill(px, pz); return s == null || edge(s, px, pz) > 3.5; }

    private void water(Work w, Rill s, double from) {
        double[] m = on(s, from + STEP / 2.0, 0);
        int reach = STEP;
        for (int px = (int) m[0] - reach; px <= m[0] + reach; px++) for (int pz = (int) m[1] - reach; pz <= m[1] + reach; pz++) {
            double t = along(s, px + 0.5, pz + 0.5) + FROM;
            if (t < from || t >= from + STEP || !wet(s, px + 0.5, pz + 0.5)) continue;
            int level = level(s, t - FROM);
            for (int y = dug(px, pz) + 1; y <= level; y++) w.pile().put(px, y, pz, WATER);
            if (noise.even(px, pz, 5, 771) > 0.66 && noise.hash(px, pz, 772) < 0.4) w.pile().put(px, level + 1, pz, Blocks.LILY_PAD.defaultBlockState());
        }
    }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        for (int k = 0; k < PETALS; k++) {
            double a = axis(k) + FOLD, wide = 8.8 + 1.6 * r.nextDouble(), whole = 0.5 + 0.5 * r.nextDouble();
            double[] p = at(a, rim(a));
            int foot = floor(p[0], p[1]), high = 13 + r.nextInt(5);
            posts.add(new double[]{p[0], p[1], wide});
            part("fort", p[0], p[1], wide + 4, foot + high + 9, w -> drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, whole));
            marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        // Two lilies lean their bowls together over the gate.
        double d = rim(way);
        for (int side = -1; side <= 1; side += 2) {
            double[] p = at(way + side * 9.5 / d, d);
            int foot = floor(p[0], p[1]);
            double high = 17 + 4 * r.nextDouble(), wide = 9.5 + 2 * r.nextDouble();
            posts.add(new double[]{p[0], p[1], 3});
            part("gate lily", p[0], p[1], wide + 3, foot + (int) high + 3, w -> spring.lily(w.pile(), w.r(), p[0], p[1], foot - 3, high + 3, wide));
        }
        part("gate", at(way, d)[0], at(way, d)[1], 18, floor(at(way, d)[0], at(way, d)[1]) + 8, w -> gate(w, d));
        double[] in = at(way, d - 6);
        marks.put("gate", new int[]{(int) in[0], floor(in[0], in[1]) + 1, (int) in[1]});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], span = Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI), b = a + span;
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = at(a + span / 2, rim(a + span / 2));
            part("wall", m[0], m[1], Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 9, (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(q[0], q[1])) + 18, w -> curl(w.pile(), a, span));
        }
    }

    /** A wall that leans out ever more toward its lip, like the edge of a petal, and dips between one fold of it and the next. */
    private void curl(Masonry pile, double from, double span) {
        double length = Math.abs(span) * rim(from + span / 2);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) for (double off = -7; off <= 4; off += 0.5) {
            double a = from + span * t;
            double[] p = at(a, rim(a) - off);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), here = Math.atan2(cz - z, cx - x), d = Math.hypot(cx - x, cz - z);
            if (way(cx, cz) < 1 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            int foot = dug(px, pz), level = (int) Math.round(eased().applyAsDouble(at(here, rim(here))[0], at(here, rim(here))[1]));
            double high = 9 + 3.5 * Math.abs(Math.sin(here * d / 15)), left = noise.even(cx, cz, 26, 773), stands = left < 0.33 ? high * (0.15 + 2 * left) : 99;
            stands += 3 * (noise.even(cx, cz, 5, 774) - 0.5);
            for (int y = Math.min(foot, level) - 2; y <= level + high; y++) {
                double up = Math.max(0, y - level), lean = 4.2 * Math.pow(up / 12, 2), thick = 1.35 + 1.3 * Math.exp(-up / 2.5);
                if (Math.abs(in + lean) > thick || up > stands) continue;
                pile.put(px, y, pz, up > high - 1.2 ? PALE : wall(px, y, pz));
            }
        }
    }

    private void gate(Work w, double d) {
        for (int side = -1; side <= 1; side += 2) {
            double[] p = at(way + side * 5 / d, d - 7);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 3, colors(), facing(way));
            // A basin on either hand, to wash in.
            double[] b = at(way + side * 6.5 / d, d - 13);
            int bx = (int) Math.floor(b[0]), bz = (int) Math.floor(b[1]), y = dug(bx, bz) + 1;
            if (way(bx, bz) > 1) w.pile().put(bx, y, bz, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
        }
        double[] p = at(way, d - 14);
        int[] c = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), c, dug(c[0], c[1]) + 1, 4 + w.r().nextInt(2), 2, new int[]{3, 1, 1, 0});
    }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        for (int k = 0; k < PETALS; k++) {
            Care c = care[k];
            double tip = rim(axis(k));
            // A great lily for shade in every petal, by the water, where people met.
            for (int tries = 0; tries < 60; tries++) {
                double d = HUB + (tip - HUB) * (0.35 + 0.4 * r.nextDouble());
                double[] p = at(axis(k) + (r.nextBoolean() ? 1 : -1) * (14 + 12 * r.nextDouble()) / d, d);
                if (settle(new Lot("lily", p[0], p[1], floor(p[0], p[1]), 5, 5, 0, axis(k), 1), 2, 22)) break;
            }
            String[] first = switch (c) {
                case BATHS -> new String[]{"bath", "bath", "bath", "inn", "inn"};
                case WARDS -> new String[]{"ward", "ward", "ward", "ward", "ward", "ward", "ward"};
                case HERBS -> new String[]{"still", "drying house", "still", "drying house"};
                case KITCHENS -> new String[]{"kitchen", "kitchen", "granary", "granary", "kitchen"};
                case REST -> new String[]{"wake house", "wake house"};
            };
            for (String of : first) {
                double a = switch (of) { case "ward" -> 10; case "bath" -> 9.5; case "granary" -> 6; default -> 8; }, b = switch (of) { case "bath" -> 9.5; case "granary" -> 6; default -> 6; };
                for (int tries = 0; tries < 70; tries++) if (beside(r, k, HUB + 14 + (tip - HUB - 44) * r.nextDouble(), of, a, b, 0.4 + 0.6 * r.nextDouble())) break;
            }
            double apart = c == Care.HERBS || c == Care.KITCHENS ? 30 : c == Care.REST ? 60 : 9;
            for (double d = HUB + 10; d < tip - 18; d += apart * (0.6 + 0.5 * r.nextDouble())) for (int n = 0; n < 7; n++) beside(r, k, d, "home", 4.7 + 1.5 * r.nextDouble(), 4.4 + r.nextDouble(), r.nextDouble() * 1.05);
            // And along the lanes that cross.
            for (double d : cross(tip)) for (int n = 0; n < (apart > 20 ? 3 : 16); n++) {
                double a = lane(k, -1, d) + (lane(k, 1, d) - lane(k, -1, d)) * r.nextDouble(), b = 4.4 + r.nextDouble();
                int out = r.nextBoolean() ? 1 : -1;
                double[] p = at(a, d + out * (b + 3.2 + 2 * r.nextDouble()));
                settle(new Lot("home", p[0], p[1], floor(p[0], p[1]), 4.7 + 1.5 * r.nextDouble(), b, a + Math.PI / 2, out > 0 ? a + Math.PI : a, Math.min(1, r.nextDouble() * 1.05)), 1.5, 9);
            }
            if (c == Care.REST) for (int tries = 0; tries < 2500; tries++) {
                double d = HUB + 12 + (tip - HUB - 26) * r.nextDouble();
                double[] p = at(axis(k) + (r.nextDouble() - 0.5) * 2 * FOLD, d);
                settle(new Lot("grave", p[0], p[1], floor(p[0], p[1]), 2.1, 1.4, axis(k), axis(k), r.nextDouble()), 1.6, 8);
            }
        }
        // Round the hub, looking at the spring.
        for (double a = way + 0.12; a < way + 2 * Math.PI - 0.1; a += 0.13 + 0.06 * r.nextDouble()) { double[] p = at(a, HUB + 9.5); settle(new Lot("home", p[0], p[1], floor(p[0], p[1]), 5.4, 4.6, a + Math.PI / 2, a + Math.PI, r.nextDouble()), 2, 9); }
        for (Lot o : lots) {
            int tall = switch (o.of()) { case "lily" -> 34; case "bath" -> 18; case "granary" -> 19; default -> 15; };
            double wide = o.of().equals("lily") ? 16 : Math.hypot(o.a(), o.b()) + 3;
            part(o.of(), o.x(), o.z(), wide, o.floor() + tall, w -> {
                switch (o.of()) {
                    case "lily" -> spring.lily(w.pile(), w.r(), o.x(), o.z(), o.floor() - 3, 23 + 7 * w.r().nextDouble(), 10.5 + 3.5 * w.r().nextDouble());
                    case "grave" -> grave(w, o);
                    default -> shell(w, o);
                }
            });
            if (!List.of("home", "grave", "lily").contains(o.of())) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x() + (o.b() + 2) * Math.cos(o.door())), o.floor() + 1, (int) Math.floor(o.z() + (o.b() + 2) * Math.sin(o.door()))});
        }
        lots.stream().filter(o -> o.of().equals("home")).limit(3).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        lots.stream().filter(o -> o.of().equals("ward")).limit(2).forEach(o -> marks.put("ward " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        patrols(r, HUB, 130);
    }

    /** Takes a plot by one of a petal's lanes, with its door to the lane. */
    private boolean beside(RandomSource r, int k, double d, String of, double a, double b, double whole) {
        int side = r.nextBoolean() ? 1 : -1, off = r.nextBoolean() ? 1 : -1;
        double from = lane(k, side, d) + (care[k] == Care.BATHS && r.nextInt(3) == 0 ? lane(k, -side, d) - lane(k, side, d) : 0), lean = lane(k, side, d + 2) - lane(k, side, d - 2);
        // The way the lane itself runs here, and square to it.
        double runs = from + Math.atan2(lean * d, 4), square = runs + off * Math.PI / 2, gap = b + 3.2 + 1.8 * r.nextDouble();
        double[] p = at(from, d);
        p[0] += gap * Math.cos(square); p[1] += gap * Math.sin(square);
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), a, b, runs + (r.nextDouble() - 0.5) * 0.2, square + Math.PI, Math.min(1, whole)), 1.5, 9);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) {
        double one = noise.hash(px * 7L + y, pz * 3L - y, 775);
        return noise.even(px + 0.5 * y, pz - 0.4 * y, 8, 776) > 0.78 ? WORN[(int) (one * WORN.length)] : CREAM[(int) (one * CREAM.length)];
    }
    @Override protected BlockState paving(int px, int pz) { return noise.hash(px, pz, 777) < 0.6 ? CREAM[0] : CREAM[3]; }
    @Override protected BlockState band() { return TEAL; }
    @Override protected BlockState crest() { return PALE; }
    @Override protected Guards.Colors colors() { return Mananthal.TEAL; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Mananthal.soul(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "kitchen", "inn" -> "kitchen"; default -> null; }; }

    /** A domed shell of pale stone, fluted, with an eye in its crown: every house here is one, small or great. */
    private void shell(Work w, Lot o) {
        double least = Math.min(o.a(), o.b()), straight = o.of().equals("granary") ? 8 : o.of().equals("bath") ? 4 : 2.6, dome = o.of().equals("granary") ? 7 : 0.75 * least + 0.6, high = straight + dome;
        boolean bath = o.of().equals("bath"), ring = w.r().nextInt(3) == 0 || !o.of().equals("home");
        int reach = (int) Math.hypot(o.a(), o.b()) + 2, f = o.floor(), lobes = 5 + w.r().nextInt(4);
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = o.across(cx, cz), a = Math.atan2(v / o.b(), u / o.a()), k = Math.hypot(u / o.a(), v / o.b()) / (0.95 + 0.05 * Math.abs(Math.cos(lobes * a))), to = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? v : -v;
            if (k > 1) continue;
            double over = straight + dome * Math.sqrt(1 - k * k), under = k > 1 - 1.25 / least ? -1 : straight + dome * Math.sqrt(1 - Math.pow(k / (1 - 1.25 / least), 2)) - 1.3;
            double stands = (high + 1.5) * (0.2 + 1.6 * o.whole()) * (0.5 + wear(px, 0, pz));
            for (int y = Math.min(dug(px, pz), f) - 1; y <= f + high + 1; y++) {
                int up = y - f;
                if (bath && up <= 0 && k < 0.58) { w.pile().put(px, y, pz, up == 0 || up == -1 ? WATER : CHALK); continue; }
                if (up <= 0) { w.pile().put(px, y, pz, up < 0 ? wall(px, y, pz) : bath && k < 0.7 ? CHALK : paving(px, pz)); continue; }
                BlockState state = AIR;
                if (up <= over && up > under) {
                    boolean door = to > 0 && Math.abs(u) < 1.6 && up <= (Math.abs(u) < 0.9 ? 3 : 2) && k > 0.5, window = up >= 2 && up <= 3 && k > 0.6 && !door && Math.abs(Math.sin(2.5 * a)) < 0.16, eye = k < 1.5 / least;
                    if (!door && !window && !eye && up <= stands) state = ring && Math.abs(up - straight - 0.5) < 0.6 && k > 0.8 ? TEAL : k < 2.7 / least ? PALE : wall(px, y, pz);
                } else if (up > over) continue;
                w.pile().put(px, y, pz, state);
            }
            // Two and one below a bath's water, or it would run out of the bottom.
            if (bath && k < 0.7) for (int y = f - 4; y < f - 1; y++) w.pile().put(px, y, pz, CHALK);
        }
        furnish(w, o);
    }

    private void furnish(Work w, Lot o) {
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, a = 0.62 * o.a(), b = 0.52 * o.b() * back;
        RandomSource r = w.r();
        switch (o.of()) {
            case "ward" -> {
                // Straw in two rows, a light between, and whoever is still on their round.
                for (int k = -2; k <= 2; k++) if (r.nextInt(5) > 0) { set(w, spot(o, k * 2.6, b), y, named(r.nextInt(3) == 0 ? "white_carpet" : "hay_block")); }
                set(w, spot(o, a, 0), y, named("brewing_stand")); set(w, spot(o, -a, 0), y, GLOW);
                if (o.whole() > 0.6) keepers(w.pile(), spot(o, 0.5, 0), y, 3, 1, new int[]{2, 2, 0, 0});
                if (r.nextInt(3) == 0) { int[] p = spot(o, -a, b * 0.6); if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store"); }
            }
            case "bath" -> { for (int k = 0; k < 4; k++) { double t = o.door() + Math.PI / 4 + k * Math.PI / 2 - o.turn(); set(w, spot(o, 0.77 * o.a() * Math.cos(t), 0.77 * o.b() * Math.sin(t)), y, k == 0 ? GLOW : named("cyan_carpet")); } }
            case "still" -> { set(w, spot(o, a, b * 0.5), y, named("brewing_stand")); set(w, spot(o, a - 1, b), y, Blocks.CAULDRON.defaultBlockState()); set(w, spot(o, -a, b * 0.5), y, named("composter")); barrel(w, spot(o, -a + 1.5, b), y, true); }
            case "drying house" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 2, b), y, named(k % 2 == 0 ? "hay_block" : "potted_" + HERBS[Math.floorMod(k + (int) seed, 5)])); barrel(w, spot(o, a, 0), y, false); }
            case "kitchen" -> { for (int k = -1; k <= 1; k++) set(w, spot(o, k * 2, b), y, named(k == 0 ? "furnace" : "smoker")); set(w, spot(o, a, 0), y, Blocks.CAULDRON.defaultBlockState()); barrel(w, spot(o, -a, 0), y, true); barrel(w, spot(o, -a, b * 0.6), y, false); }
            case "inn" -> { for (int k = -1; k <= 1; k++) set(w, spot(o, k * 2.6, b), y, named("cyan_carpet")); set(w, spot(o, a, 0), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)); barrel(w, spot(o, -a, 0), y, true); }
            case "granary" -> { for (int k = 0; k < 9; k++) { int[] p = spot(o, (r.nextDouble() - 0.5) * 7, b * r.nextDouble()); set(w, p, y, named("hay_block")); if (r.nextInt(2) == 0) set(w, p, y + 1, named("hay_block")); } }
            case "wake house" -> { for (int k = -1; k <= 1; k++) set(w, spot(o, k * 2.4, b), y, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 1 + r.nextInt(4))); set(w, spot(o, a, 0), y, named("flowering_azalea")); }
            default -> {
                set(w, spot(o, a, b * 0.6), y, r.nextInt(3) == 0 ? named("composter") : Blocks.CAULDRON.defaultBlockState());
                if (r.nextInt(2) == 0) set(w, spot(o, -a, b * 0.6), y, named("cyan_carpet"));
                if (r.nextInt(3) == 0) set(w, spot(o, 0, b), y, named("potted_" + HERBS[r.nextInt(6)]));
                if (r.nextInt(14) == 0) barrel(w, spot(o, -a, 0), y, true);
            }
        }
    }
    private void barrel(Work w, int[] p, int y, boolean full) {
        if (!free(w, p, y)) return;
        if (full) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); else w.pile().put(p[0], y, p[1], BARREL);
    }

    /** A low mound with a bowl at its head, where water was poured or a flower set. */
    private void grave(Work w, Lot o) {
        int[] head = spot(o, 1.4, 0);
        for (double u = -1.6; u <= 0.8; u += 0.4) for (double v = -0.9; v <= 0.9; v += 0.4) { int[] p = spot(o, u, v); int y = dug(p[0], p[1]) + 1; w.pile().put(p[0], y, p[1], noise.hash(p[0], p[1], 778) < 0.3 ? named("smooth_sandstone_slab") : named("moss_carpet")); }
        int y = dug(head[0], head[1]) + 1;
        if (o.whole() < 0.2) return;
        w.pile().put(head[0], y, head[1], PALE);
        double what = w.r().nextDouble();
        if (what < 0.5) w.pile().put(head[0], y + 1, head[1], named("potted_" + HERBS[w.r().nextInt(6)]));
        else if (what < 0.62) w.pile().put(head[0], y + 1, head[1], Blocks.CANDLE.defaultBlockState());
        else if (what < 0.75) w.pile().put(head[0], y + 1, head[1], named("moss_carpet"));
    }

    // Beds, fields and trees --------------------------------------------------------------------

    /** The bed a place is in, or -1: they lie across the petal, one kind in each. */
    private int bed(double cx, double cz) {
        double a = Math.atan2(cz - z - 0.5, cx - x - 0.5), d = Math.hypot(cx - x - 0.5, cz - z - 0.5);
        int k = petal(a);
        if (care[k] != Care.HERBS && care[k] != Care.KITCHENS || d < HUB + 16 || in(cx, cz) < 11 || way(cx, cz) < 2 || !open(cx, cz)) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < (o.of().equals("lily") ? 1 : 3)) return -1;
        double u = d * Math.cos(a - axis(k)) + 5 * Math.sin(d * Math.sin(a - axis(k)) / 22), wide = care[k] == Care.HERBS ? 5.5 : 9;
        return u % wide < 1.3 ? -1 : (int) (u / wide);
    }
    private void beds() {
        int size = 28;
        for (int i = -WIDE; i < WIDE; i += size) for (int j = -WIDE; j < WIDE; j += size) {
            int px0 = x + i, pz0 = z + j;
            double mx = px0 + size / 2.0, mz = pz0 + size / 2.0;
            Care c = care[petal(Math.atan2(mz - z, mx - x))];
            boolean any = false;
            for (int k = 0; k < 16 && !any; k++) any = bed(px0 + 2 + k % 4 * 8, pz0 + 2 + k / 4 * 8) >= 0;
            if (any) part(c == Care.HERBS ? "herbs" : "field", mx, mz, size * 0.72, floor(mx, mz) + 12, w -> grown(w, px0, pz0, size));
            else if (in(mx, mz) > 14 && Math.hypot(mx - x, mz - z) > HUB) part("trees", mx, mz, size * 0.72, floor(mx, mz) + 26, w -> tree(w, mx, mz));
        }
        for (Rill s : rills) for (int i = 0; i < s.level.length; i++) { int from = FROM + i * STEP; double[] m = on(s, from + STEP / 2.0, 0); part("stream", m[0], m[1], STEP + 2, s.level[i] + 2, w -> water(w, s, from)); }
    }
    private void grown(Work w, int px0, int pz0, int size) {
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int bed = bed(px + 0.5, pz + 0.5);
            if (bed < 0) continue;
            int y = dug(px, pz) + 1;
            BlockState on = cover(px, pz);
            double one = noise.hash(px, pz, 779);
            int kind = (int) (noise.hash(bed, petal(Math.atan2(pz - z, px - x)), 780) * 997);
            if (on == null) continue;
            if (on.is(Blocks.FARMLAND)) {
                BlockState crop = named(CROPS[kind % CROPS.length]);
                boolean beet = crop.is(Blocks.BEETROOTS);
                w.pile().put(px, y, pz, crop.setValue(beet ? BlockStateProperties.AGE_3 : BlockStateProperties.AGE_7, Math.min(beet ? 3 : 7, (int) ((beet ? 3 : 7) * (0.45 + 0.8 * one)))));
            } else if (on == SOD && one < 0.18 + 0.5 * noise.even(px, pz, 6, 781)) {
                // Sown in rows once; each has strayed into its neighbors' beds.
                String herb = HERBS[(noise.hash(px, pz, 782) < 0.12 ? kind + 1 : kind) % HERBS.length];
                BlockState plant = named(care[petal(Math.atan2(pz - z, px - x))] == Care.HERBS ? herb : "short_grass");
                w.pile().put(px, y, pz, plant.is(Blocks.SWEET_BERRY_BUSH) ? plant.setValue(BlockStateProperties.AGE_3, 1 + (int) (2.9 * one / 0.68)) : plant);
            }
        }
    }
    /** A cypress wherever one has found room: many in the resting ground, few elsewhere. */
    private void tree(Work w, double mx, double mz) {
        boolean rest = care[petal(Math.atan2(mz - z, mx - x))] == Care.REST;
        for (int n = rest ? 3 : 1; n > 0; n--) for (int tries = 0; tries < 6; tries++) {
            double px = mx + 24 * (w.r().nextDouble() - 0.5), pz = mz + 24 * (w.r().nextDouble() - 0.5);
            if (way(px, pz) < 4 || in(px, pz) < 12 || !open(px, pz) || lotsBy((int) Math.floor(px), (int) Math.floor(pz)).stream().anyMatch(o -> o.outside(px, pz) < (o.of().equals("grave") ? 2 : o.of().equals("lily") ? 9 : 5))) continue;
            spring.cypress(w.pile(), w.r(), px, pz, dug((int) Math.floor(px), (int) Math.floor(pz)) - 1, 10 + w.r().nextInt(9), 6 * w.r().nextDouble());
            break;
        }
    }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 783) + 0.45 * noise.hash(px, pz, 784);
        if (in < -8) return null;
        Rill s = rill(cx, cz);
        double w = way(cx, cz);
        if (w < 0) return mix < 0.45 ? CREAM[2] : mix < 0.62 ? CREAM[3] : mix < 0.86 ? GRAVEL : null;
        if (s != null) {
            if (wet(s, cx, cz)) return mix < 0.5 ? Blocks.SAND.defaultBlockState() : mix < 0.75 ? GRAVEL : Blocks.CLAY.defaultBlockState();
            double e = edge(s, cx, cz);
            if (e < 0) return CREAM[3];
            if (e < 1.4 && mix < 0.7) return mix < 0.4 ? CHALK : CREAM[2];
        }
        for (Lot o : lotsBy(px, pz)) if (!o.of().equals("grave") && o.outside(cx, cz) < 1.2) return mix < 0.4 ? CREAM[2] : mix < 0.6 ? MOSS : mix < 0.75 ? GRAVEL : null;
        if (Math.hypot(cx - x, cz - z) < HUB - 6) { BlockState own = heart.cover(px, pz); if (own != null) return own; }
        int bed = bed(cx, cz);
        if (bed >= 0) return care[petal(Math.atan2(cz - z, cx - x))] == Care.KITCHENS && noise.even(px, pz, 11, 785) > 0.42 ? Blocks.FARMLAND.defaultBlockState() : SOD;
        return w < 1.5 && mix < 0.5 || mix < 0.16 ? MOSS : null;
    }

    /** The wood keeps back from the road before the gate, so that the lilies there are seen from it. */
    @Override double trees(int px, int pz) {
        double a = Math.IEEEremainder(Math.atan2(pz - z, px - x) - way, 2 * Math.PI), d = Math.hypot(px - x, pz - z);
        if (Math.abs(a) > 0.5 || d < 60) return super.trees(px, pz);
        double beside = Math.abs(d * Math.sin(a)) + 4 * noise.at(px, pz, 13, 786), past = d * Math.cos(a) - rim(way);
        return Math.min(super.trees(px, pz), Math.clamp(Math.max((beside - 11) / 9, (past - 34) / 16), 0, 1));
    }

    @Override String plan() { return "petals " + java.util.Arrays.toString(care) + " from " + (int) Math.toDegrees(way) + " " + super.plan(); }
}
