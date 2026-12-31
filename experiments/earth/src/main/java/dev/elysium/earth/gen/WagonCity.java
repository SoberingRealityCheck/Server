package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The camp about {@link Umrith}, put up in a week and never meant to stay, by people who are still there: painted wagons drawn up
 * family by family round their fires, lanes to the four winds, pens for the herds, and a few beds of whatever ripens before they move on. Round it
 * goes whatever was to hand: stakes, ropes, hay and boards, with lookouts of lashed poles.
 */
final class WagonCity extends City {
    private static final BlockState WOOD = named("dark_oak_log"), HOOP = named("stripped_oak_log"), SPOKE = named("stripped_spruce_log"), BOARD = named("spruce_planks"), PALE = named("oak_planks"), FENCE = named("dark_oak_fence"), HAY = Blocks.HAY_BLOCK.defaultBlockState(), TURF = Blocks.GRASS_BLOCK.defaultBlockState(), RUT = named("packed_mud"), GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final double[] RINGS = {97};
    private static final int LANES = 4;
    private static final double TRACK = 83;
    private static final String[] CROPS = {"wheat", "carrots", "beetroots", "potatoes"};

    private final Umrith court;
    private final double way;
    private final Map<String, Integer> mounts;
    private final List<double[]> posts = new ArrayList<>(), pens = new ArrayList<>(), fires = new ArrayList<>();

    WagonCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, Map<String, Integer> mounts) {
        super(x, z, seed, gloom, noise, decay, land);
        this.mounts = mounts;
        RandomSource r = RandomSource.create(seed ^ 0x5741474F4EL);
        double wide = 158 + 12 * r.nextDouble(), one = 7 * r.nextDouble(), two = 7 * r.nextDouble();
        reachOut(96, a -> wide + 13 * Math.sin(2 * a + one) + 9 * Math.sin(3 * a + two));
        double turn = r.nextDouble() * 2 * Math.PI / LANES, easy = 1e9, best = 0;
        for (int k = 0; k < LANES; k++) {
            double a = turn + k * 2 * Math.PI / LANES, worst = 3 * r.nextDouble(), last = base;
            for (double d = 70; d < rim(a) + 14; d += 6) { double[] p = at(a, d); double h = eased().applyAsDouble(p[0], p[1]); worst += 0.4 * Math.abs(h - last); last = h; }
            if (worst < easy) { easy = worst; best = a; }
        }
        way = best;
        court = new Umrith(x, z, seed, gloom, noise, decay, land, way, mounts);
        heart = court;
        kingdom = Umrith.WHOSE;
        stone = court.stone;
        streets();
        walls(r);
        plots(r);
        fields(r);
        life(r);
    }

    // The plan ----------------------------------------------------------------------------------

    private double from(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }
    private double bearing(double px, double pz) { return Math.atan2(pz - z - 0.5, px - x - 0.5); }
    private double lane(int k) { return way + k * 2 * Math.PI / LANES; }
    private void streets() {
        // The lanes go out to the four winds.
        for (int k = 0; k < LANES; k++) for (double d = 74; d < rim(lane(k)) + 14; d += 6) {
            double bend = 0.02 * Math.sin(d / 30 + k), next = 0.02 * Math.sin((d + 6) / 30 + k);
            street(k == 0 ? 2.8 : 2.1, at(lane(k) + (k == 0 ? 0 : bend), d), at(lane(k) + (k == 0 ? 0 : next), d + 6));
        }
        for (double ring : RINGS) for (double t = 0; t < 2 * Math.PI; t += 0.04) if (in(at(t, ring)[0], at(t, ring)[1]) > 14 && in(at(t + 0.04, ring)[0], at(t + 0.04, ring)[1]) > 14) street(1.5, at(t, ring + 3 * Math.sin(4 * t + ring)), at(t + 0.04, ring + 3 * Math.sin(4 * t + 0.16 + ring)));
    }
    @Override protected boolean open(double px, double pz) { return from(px, pz) > 92 && pens.stream().noneMatch(p -> Math.hypot(px - p[0], pz - p[1]) < p[2] + 3); }

    // The bank ----------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        for (int k = 0; k < LANES; k++) {
            double a = lane(k) + (r.nextBoolean() ? 1 : -1) * (14 + 20 * r.nextDouble()) / rim(lane(k));
            double[] p = at(a, rim(a) - 6);
            int foot = floor(p[0], p[1]), high = 11 + r.nextInt(4);
            posts.add(new double[]{p[0], p[1], 4, foot, a});
            part("lookout", p[0], p[1], 7, foot + high + 9, w -> lookout(w, p, foot, high, a));
        }
        for (int k = 0; k < LANES; k++) {
            int which = k;
            double[] g = at(lane(k), rim(lane(k)));
            part("gate", g[0], g[1], 15, floor(g[0], g[1]) + 24, w -> gate(w, which));
        }
        double[] in = at(way, rim(way) - 8);
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 15);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], span = Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI), b = a + span;
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = at(a + span / 2, rim(a + span / 2));
            part("bank", m[0], m[1], Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 10, (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(q[0], q[1])) + 20, w -> bank(w.pile(), a, span));
        }
    }
    /** Whatever was to hand, a different thing every few paces. */
    private void bank(Masonry pile, double from, double span) {
        RandomSource r = RandomSource.create(seed ^ Double.doubleToLongBits(from));
        double length = Math.abs(span) * rim(from + span / 2);
        int kind = r.nextInt(5);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) {
            double a = from + span * t;
            double[] p = at(a, rim(a) + 1.6 * Math.sin(9 * t + from));
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), g = dug(px, pz);
            if (way(p[0], p[1]) < 2.5 || !done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double one = noise.hash(px, pz, 1073);
            int hue = (int) (1000 * noise.hash(px, pz, 1074));
            switch (kind) {
                // Stakes, cut to no length.
                case 0, 1 -> { if (one < 0.8) for (int k = 1; k <= 3 + hue / 400; k++) pile.put(px, g + k, pz, one < 0.5 ? SPOKE : WOOD); }
                // Hay for the winter, stacked where it keeps the wind off.
                case 2 -> { for (int k = 1; k <= 1 + (int) (2.4 * noise.even(px, pz, 5, 1072)); k++) pile.put(px, g + k, pz, HAY); }
                // A rope with rags on it.
                case 3 -> { pile.put(px, g + 1, pz, FENCE); if (one < 0.3) { pile.put(px, g + 2, pz, FENCE); if (one < 0.17) pile.put(px, g + 3, pz, paint(hue)); } }
                // Boards off old wagons.
                default -> { for (int k = 1; k <= 2 + (one < 0.3 ? 1 : 0); k++) pile.put(px, g + k, pz, one < 0.2 ? paint(hue) : one < 0.6 ? BOARD : PALE); }
            }
        }
    }
    private static BlockState paint(int n) { return named(Umrith.PAINT[Math.floorMod(n, Umrith.PAINT.length)] + "_wool"); }
    /** Four lashed poles, a floor of boards and a cloth against the sun. */
    private void lookout(Work w, double[] m, int foot, int high, double a) {
        for (int k = 0; k < 4; k++) {
            double t = a + Math.PI / 4 + k * Math.PI / 2;
            Kigume.tube(w.pile(), new double[]{m[0] + 4.4 * Math.cos(t), foot - 2, m[1] + 4.4 * Math.sin(t)}, new double[]{m[0] + 2.6 * Math.cos(t), foot + high + 4, m[1] + 2.6 * Math.sin(t)}, 0.62, SPOKE, false);
        }
        int mx = (int) Math.floor(m[0]), mz = (int) Math.floor(m[1]), y = foot + high, hue = w.r().nextInt(8);
        for (int i = -5; i <= 5; i++) for (int j = -5; j <= 5; j++) {
            double q = Math.hypot(i, j);
            if (q < 3.7) w.pile().put(mx + i, y, mz + j, Math.floorMod(i, 3) == 0 ? PALE : BOARD);
            if (q < 3.7 && q >= 2.8) w.pile().put(mx + i, y + 1, mz + j, FENCE);
            if (q < 4.6) w.pile().put(mx + i, y + 6 - (int) (q / 2.2), mz + j, Umrith.canvas(noise, mx + i, y, mz + j, Math.floorMod((int) Math.floor(Math.atan2(j, i) * 4 / Math.PI), 2) == 0, hue, 0));
        }
        // The ladder goes up the middle pole.
        for (int k = dug(mx, mz) + 1; k <= y; k++) { w.pile().put(mx, k, mz, SPOKE); w.pile().put(mx + 1, k, mz, Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)); }
        w.pile().put(mx, y + 1, mz, Blocks.LANTERN.defaultBlockState());
        if (Folk.soldiers()) w.pile().live(mx - 1, y + 1, mz, Umrith.WHOSE.standing("archer"));
    }
    /** Two great poles with a beam over the road, hung with cloth. */
    private void gate(Work w, int k) {
        double a = lane(k), d = rim(a), c = Math.cos(a), s = Math.sin(a);
        double[] m = at(a, d);
        int foot = floor(m[0], m[1]), high = 11 + w.r().nextInt(3);
        boolean whole = true;
        for (int g = -1; g <= 1; g += 2) {
            double px = m[0] - 5.4 * g * s, pz = m[1] + 5.4 * g * c;
            int up = whole || g > 0 && w.r().nextBoolean() ? high : 3 + w.r().nextInt(6);
            Kigume.tube(w.pile(), new double[]{px, foot - 2, pz}, new double[]{px - 0.8 * g * s, foot + up, pz + 0.8 * g * c}, 1.2, WOOD, false);
        }
        if (whole) {
            Kigume.tube(w.pile(), new double[]{m[0] + 7.5 * s, foot + high - 1, m[1] - 7.5 * c}, new double[]{m[0] - 7.5 * s, foot + high - 1, m[1] + 7.5 * c}, 0.9, WOOD, false);
            for (int i = -4; i <= 4; i++) for (int h = 2; h < 4 + w.r().nextInt(3); h++) w.pile().put((int) Math.floor(m[0] - i * s), foot + high - h, (int) Math.floor(m[1] + i * c), k == 0 ? i % 3 == 0 ? named("black_wool") : Umrith.GOLD : paint(i + 5 * k));
        }
        for (int g = -1; g <= 1; g += 2) {
            int px = (int) Math.floor(m[0] - 9 * c - 6 * g * s), pz = (int) Math.floor(m[1] - 9 * s + 6 * g * c);
            if (k == 0 || g > 0) Guards.flag(w.pile(), px, w.pile().solid(px, dug(px, pz) + 1, pz) ? dug(px, pz) + 5 : dug(px, pz) + 1, pz, 4, colors(), facing(a));
        }
        double[] p = at(a, d - 14);
        int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), at, dug(at[0], at[1]) + 1, k == 0 ? 5 : 3, 2, new int[]{3, 1, k == 0 ? 1 : 0, 0});
    }

    // Wagons ------------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        for (int n = 0; n < 600 && pens.size() < 4; n++) {
            double wide = 9 + 3 * r.nextDouble();
            double[] p = at(r.nextDouble() * 2 * Math.PI, 104 + wide + 50 * r.nextDouble());
            if (in(p[0], p[1]) < wide + 5 || pens.stream().anyMatch(q -> Math.hypot(q[0] - p[0], q[1] - p[1]) < q[2] + wide + 6) || posts.stream().anyMatch(q -> Math.hypot(q[0] - p[0], q[1] - p[1]) < wide + 9)) continue;
            boolean clear = true;
            for (double t = 0; t < 6.28; t += 0.3) clear &= way(p[0] + (wide + 2) * Math.cos(t), p[1] + (wide + 2) * Math.sin(t)) > 1;
            if (clear) pens.add(new double[]{p[0], p[1], wide, pens.size()});
        }
        market((px, pz) -> true, Umrith.PAINT, new String[]{"plains", "plains", "savanna", "desert"}, named("oak_fence"));
        String[] works = {"judge's wagon", "wheelwright", "harness maker", "smith", "kitchen wagon", "grain wagon", "song wagon", "kitchen wagon"};
        // Each family draws up round a fire of its own; whoever has a trade keeps it at the same fire.
        int kin = 22 + r.nextInt(5), trade = 0;
        for (int n = 0; n < 2500 && fires.size() < kin; n++) {
            double around = 11.5 + 2 * r.nextDouble();
            double[] c = at(r.nextDouble() * 2 * Math.PI, 104 + around + (rim(0) + 20 - 104 - around) * r.nextDouble());
            if (in(c[0], c[1]) < around + 8 || way(c[0], c[1]) < 6 || fires.stream().anyMatch(f -> Math.hypot(f[0] - c[0], f[1] - c[1]) < f[2] + around + 2.5)) continue;
            int many = 4 + r.nextInt(3), stood = 0;
            double turn = r.nextDouble() * 2 * Math.PI;
            for (int k = 0; k < many; k++) {
                String of = k == 0 && trade < works.length ? works[trade] : r.nextInt(5) < 2 ? "tent" : "home";
                boolean judge = of.startsWith("judge"), home = of.equals("home");
                double t = turn + k * 2 * Math.PI / many + 0.16 * r.nextGaussian(), a = judge ? 11 : of.equals("tent") ? 3.4 + r.nextDouble() : home ? 5.6 + 1.6 * r.nextDouble() : 8 + r.nextDouble(), b = judge ? 5.4 : of.equals("tent") ? 2.8 : home ? 3.6 + 0.5 * r.nextDouble() : 4.5, d = around - 4 + (of.equals("tent") ? a : b) + 1.2 * r.nextDouble();
                double px = c[0] + d * Math.cos(t), pz = c[1] + d * Math.sin(t);
                if (!settle(new Lot(of, px, pz, floor(px, pz), a, b, t + (of.equals("tent") ? Math.PI : Math.PI / 2) + 0.22 * r.nextGaussian(), t + Math.PI, home ? 0.5 + 0.5 * r.nextDouble() : 0.8 + 0.2 * r.nextDouble()), 1.6, 7)) continue;
                stood++;
                if (k == 0 && !home && !of.equals("tent")) trade++;
            }
            if (stood == 0) continue;
            fires.add(new double[]{c[0], c[1], around});
            part("fire", c[0], c[1], 8, floor(c[0], c[1]) + 12, w -> hearth(w, c));
        }
        for (Lot o : lots) {
            if (sold(o)) continue;
            part(o.of(), o.x(), o.z(), 1.2 * o.reach() + 3, o.floor() + 16, w -> { if (o.of().equals("tent")) tent(w, o); else wagon(w, o); });
            if (!o.of().equals("home") && o.whole() > 0.3) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x()), o.floor() + 3, (int) Math.floor(o.z())});
        }
        lots.stream().filter(o -> o.of().equals("home") && o.whole() > 0.3).limit(3).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 3, (int) Math.floor(o.z())}));
    }
    /** A fire with seats about it, a pot or a rack of meat, and washing on a line. */
    private void hearth(Work w, double[] c) {
        RandomSource r = w.r();
        int mx = (int) Math.floor(c[0]), mz = (int) Math.floor(c[1]);
        w.pile().put(mx, dug(mx, mz) + 1, mz, Folk.fire());
        if (r.nextBoolean()) w.pile().put(mx + 1, dug(mx + 1, mz) + 1, mz, Folk.fire());
        int seats = 3 + r.nextInt(3);
        double t0 = r.nextDouble() * 7;
        for (int k = 0; k < seats; k++) {
            double t = t0 + k * 2 * Math.PI / seats;
            int px = (int) Math.floor(c[0] + 3.4 * Math.cos(t)), pz = (int) Math.floor(c[1] + 3.4 * Math.sin(t));
            BlockState seat = switch (r.nextInt(4)) { case 0 -> HAY; case 1 -> BARREL; case 2 -> SPOKE.setValue(BlockStateProperties.AXIS, Direction.Axis.X); default -> named("spruce_slab"); };
            if (w.pile().get(px, dug(px, pz) + 1, pz) == null) w.pile().put(px, dug(px, pz) + 1, pz, seat);
        }
        // The line runs between two poles, rags and shirts on it.
        double a = t0 + 0.6;
        int long_ = 3 + r.nextInt(3), y = dug(mx, mz) + 3;
        for (int k = -long_; k <= long_; k++) {
            int px = (int) Math.floor(c[0] + 5.6 * Math.cos(a) - k * Math.sin(a)), pz = (int) Math.floor(c[1] + 5.6 * Math.sin(a) + k * Math.cos(a));
            if (Math.abs(k) == long_) for (int h = dug(px, pz) + 1; h <= y; h++) w.pile().put(px, h, pz, FENCE);
            else { w.pile().put(px, y, pz, FENCE); if (r.nextInt(5) > 1) w.pile().put(px, y - 1, pz, paint(r.nextInt(8))); }
        }
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return RAMMED[(int) (noise.hash(px * 5L + y, pz * 3L - y, 1075) * RAMMED.length)]; }
    private static final BlockState[] RAMMED = {named("packed_mud"), named("mud_bricks"), named("cobblestone"), named("mud_bricks"), named("coarse_dirt")};
    @Override protected BlockState paving(int px, int pz) { return noise.hash(px, pz, 1076) < 0.6 ? RUT : named("cobblestone"); }
    @Override protected BlockState band() { return HOOP; }
    @Override protected BlockState crest() { return WOOD; }
    @Override protected Guards.Colors colors() { return Umrith.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Umrith.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return o.of().equals("kitchen wagon") || o.of().equals("judge's wagon") ? "kitchen" : null; }

    /** A pole on two forks and a cloth thrown over it, open to the fire at one end. */
    private void tent(Work w, Lot o) {
        RandomSource r = w.r();
        int f = o.floor(), one = r.nextInt(8), two = r.nextInt(8), reach = (int) o.reach() + 3;
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double u = o.along(px + 0.5, pz + 0.5), v = o.across(px + 0.5, pz + 0.5);
            if (Math.abs(u) > o.a() || Math.abs(v) > 3.2) continue;
            int up = (int) Math.floor(4.3 - 1.25 * Math.abs(v));
            // Two deep, so that each row holds on to the next.
            for (int k = up; k >= Math.max(1, up - (Math.abs(v) < 0.7 ? 0 : 1)); k--) w.pile().put(px, f + k, pz, Umrith.canvas(noise, px, f + k, pz, Math.floorMod((int) Math.floor(u), 3) == 0, one, two));
                        if (o.a() - Math.abs(u) < 0.9 && u < 0) for (int k = 1; k < up; k++) w.pile().put(px, f + k, pz, paint(two));
        }
        int[] foot = spot(o, -0.5, 0.6), by = spot(o, 0.8, -0.8);
        boolean slept = Folk.bed(w.pile(), foot, f + 1, o.turn() + Math.PI, Umrith.PAINT[r.nextInt(8)]) || bedOnGround(w, foot, f + 1, o.turn() + Math.PI);
        if (slept && r.nextInt(3) > 0) w.pile().live(by[0], f + 1, by[1], Folk.villager(r, "plains", "none", r.nextInt(3) == 0));
    }
    /** The grass is its floor, so there is nothing of ours to stand it on. */
    private boolean bedOnGround(Work w, int[] foot, int y, double way) {
        for (int k = 0; k < 2; k++) { int px = foot[0] + (int) Math.round(k * Math.cos(way)), pz = foot[1] + (int) Math.round(k * Math.sin(way)); if (dug(px, pz) != y - 1) return false; w.pile().put(px, y - 1, pz, HAY); }
        return Folk.bed(w.pile(), foot, y, way, Umrith.PAINT[w.r().nextInt(8)]);
    }

    /** A bed of boards on four wheels, two blocks up, under hoops and canvas; or what the grass has left of one. */
    private void wagon(Work w, Lot o) {
        RandomSource r = w.r();
        boolean wreck = o.whole() < 0.3, home = o.of().equals("home");
        int f = o.floor(), deck = wreck ? f + 1 : f + 2, reach = (int) (1.15 * o.reach()) + 2;
        double half = o.b() - 1.2, canvas = wreck ? 0.12 : 0.3 + 0.7 * o.whole(), step = o.a() / 2.5, high = half * 1.35;
        int one = r.nextInt(3) == 0 ? 0 : r.nextInt(Umrith.PAINT.length), two = r.nextInt(3) == 0 ? 6 : r.nextInt(Umrith.PAINT.length);
        BlockState side = named(new String[]{"yellow_terracotta", "orange_terracotta", "red_terracotta", "cyan_terracotta", "green_terracotta", "spruce_planks", "spruce_planks"}[r.nextInt(7)]);
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double u = o.along(px + 0.5, pz + 0.5), v = o.across(px + 0.5, pz + 0.5);
            if (Math.abs(u) > o.a() || Math.abs(v) > half + 1.6) continue;
            double e = Math.abs(u) / o.a(), wide = half + 0.6 - 0.8 * e * e * e;
            boolean hoop = Math.abs(Math.IEEEremainder(u, step)) < 0.55, rot = wreck && noise.even(px, pz, 4, 1077) > 0.55;
            if (Math.abs(v) <= wide && !rot) w.pile().put(px, deck, pz, Math.abs(v) > wide - 0.9 || Math.abs(u) > o.a() - 0.9 ? WOOD : Math.floorMod((int) Math.floor(u), 3) == 0 ? PALE : BOARD);
            for (int h = 1; h <= high + 3; h++) {
                double arch = Math.hypot(v, (h - 1) / 1.35), over = wide + 0.3;
                BlockState state = null;
                if (h == 1 && Math.abs(v) <= wide && Math.abs(v) > wide - 0.9 && !rot && Math.abs(u) < o.a() - 1.4) state = side;
                else if (Math.abs(arch - over) < 0.6 && e < 0.98) {
                    if (hoop && (!wreck || h < 4)) state = HOOP;
                    else if (noise.even(px + 0.7 * h, pz - 0.7 * h, 5, 1078) < 0.22 + 0.8 * canvas) state = Umrith.canvas(noise, px, deck + h, pz, Math.abs(Math.IEEEremainder(u, 2 * step)) < step / 2, one, two);
                }
                if (state != null) w.pile().put(px, deck + h, pz, state);
            }
        }
        // Wheels stand outside the bed; a step leads up over the tail.
        for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) if (!wreck || r.nextInt(3) == 0) wheel(w, o, i * (o.a() - 2.6), j * (half + 1.5), f + 2, 2.1);
        if (wreck) return;
        for (int g = -1; g <= 1; g += 2) for (double v = -1; v <= 1; v += 0.5) {
            int[] tail = spot(o, g * (o.a() + 0.7), v), low = spot(o, g * (o.a() + 1.7), v);
            for (int y = Math.min(dug(tail[0], tail[1]) + 1, f + 1); y <= f + 1; y++) if (y > dug(tail[0], tail[1])) w.pile().put(tail[0], y, tail[1], WOOD);
            for (int y = dug(low[0], low[1]) + 1; y <= f; y++) w.pile().put(low[0], y, low[1], BOARD);
        }
        furnish(w, o, deck + 1, half, home);
    }
    private void wheel(Work w, Lot o, double u0, double v0, int hub, double wide) {
        for (double t = 0; t < 2 * Math.PI; t += 0.2) for (double q = 0; q <= wide; q += 0.5) {
            boolean rim = q > wide - 0.7, spoke = Math.abs(Math.IEEEremainder(t, Math.PI / 2)) < 0.12;
            if (!rim && !spoke && q > 0.4) continue;
            int[] p = spot(o, u0 + q * Math.cos(t), v0);
            int y = (int) Math.floor(hub + 0.5 + q * Math.sin(t));
            if (y > dug(p[0], p[1])) w.pile().put(p[0], y, p[1], rim ? WOOD : SPOKE);
        }
    }

    private void furnish(Work w, Lot o, int y, double half, boolean home) {
        RandomSource r = w.r();
        double side = (half - 1) * (r.nextBoolean() ? 1 : -1), a = 0.6 * o.a();
        switch (o.of()) {
            case "judge's wagon" -> {
                set(w, spot(o, -a, 0), y, named("lectern")); for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.6, side), y, k % 2 == 0 ? named("bookshelf") : named("yellow_carpet"));
                int[] p = spot(o, a, -side);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, 0, 0), y, 1, 1, new int[]{0, 0, 1, 0});
            }
            case "wheelwright" -> { set(w, spot(o, 0, side), y, named("crafting_table")); set(w, spot(o, 2, side), y, named("stonecutter")); for (int k = -3; k <= 0; k++) set(w, spot(o, k * 1.3, side), y, k % 2 == 0 ? WOOD : SPOKE); full(w, spot(o, a, side), y); }
            case "harness maker" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.7, side), y, k % 2 == 0 ? named("brown_wool") : named("loom")); full(w, spot(o, a, -side), y); }
            case "smith" -> { set(w, spot(o, 0, side), y, named("anvil")); set(w, spot(o, 2, side), y, named("blast_furnace")); set(w, spot(o, -2, side), y, named("grindstone")); full(w, spot(o, a, -side), y); }
            case "kitchen wagon" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.7, side), y, k == 0 ? named("smoker") : k % 2 == 0 ? Blocks.CAULDRON.defaultBlockState() : BARREL); full(w, spot(o, a, -side), y); }
            case "grain wagon" -> { for (int k = -3; k <= 3; k++) { set(w, spot(o, k * 1.4, side), y, HAY); if (r.nextBoolean()) set(w, spot(o, k * 1.4, side), y + 1, HAY); } full(w, spot(o, a, -side), y); full(w, spot(o, -a, -side), y); }
            case "song wagon" -> { set(w, spot(o, 0, side), y, named("note_block")); set(w, spot(o, 2, side), y, named("jukebox")); for (int k = -2; k < 0; k++) set(w, spot(o, 1.6 * k, side), y, named("yellow_carpet")); full(w, spot(o, a, -side), y); }
            default -> {
                boolean slept = Folk.bed(w.pile(), spot(o, -a - 0.5, side), y, o.turn(), Umrith.PAINT[r.nextInt(Umrith.PAINT.length)]);
                if (r.nextInt(3) == 0) slept |= Folk.bed(w.pile(), spot(o, -a - 0.5, -side), y, o.turn(), Umrith.PAINT[r.nextInt(Umrith.PAINT.length)]);
                set(w, spot(o, 0.5, 0), y, named(Umrith.PAINT[r.nextInt(Umrith.PAINT.length)] + "_carpet"));
                if (r.nextBoolean()) set(w, spot(o, a, side), y, r.nextInt(3) == 0 ? named("crafting_table") : BARREL);
                if (slept && r.nextInt(5) < 3) { int[] p = spot(o, 1.5, 0); w.pile().live(p[0], y, p[1], Folk.villager(r, "plains", "none", r.nextInt(3) == 0)); }
            }
        }
        String work = switch (o.of()) { case "wheelwright" -> "toolsmith"; case "harness maker" -> "leatherworker"; case "smith" -> "weaponsmith"; case "kitchen wagon" -> "butcher"; case "grain wagon" -> "farmer"; case "song wagon" -> "cleric"; case "judge's wagon" -> "librarian"; default -> null; };
        if (work != null) {
            int[] p = spot(o, 0.8 * a, 0);
            Folk.bed(w.pile(), spot(o, 0.9 * a, -side), y, o.turn(), "yellow");
            w.pile().live(p[0], y, p[1], Folk.villager(r, "plains", work, false));
        }
        // A light under the hoops, clear of heads.
        int[] mid = spot(o, 0, 0);
        for (int h = 3; h < 8; h++) if (w.pile().solid(mid[0], y + h + 1, mid[1])) { if (w.pile().get(mid[0], y + h, mid[1]) == null) w.pile().put(mid[0], y + h, mid[1], Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true)); break; }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    // Ground ------------------------------------------------------------------------------------

    /** Which eighth a place is in; grain in one, grass in the next. */
    private int eighth(double cx, double cz) { return Math.floorMod((int) Math.floor((bearing(cx, cz) - way) / (Math.PI / 4)), 8); }
    private int bed(double cx, double cz) {
        double d = from(cx, cz);
        if (d < 112 || in(cx, cz) < 7 || way(cx, cz) < 4 || eighth(cx, cz) != 1 && eighth(cx, cz) != 6 || noise.even(cx, cz, 24, 1092) < 0.38 || fires.stream().anyMatch(f -> Math.hypot(cx - f[0], cz - f[1]) < f[2] + 4) || pens.stream().anyMatch(p -> Math.hypot(cx - p[0], cz - p[1]) < p[2] + 3)) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < 3) return -1;
        // Strips dug by hand.
        double strip = d * Math.sin(Math.IEEEremainder(bearing(cx, cz) - way - Math.PI / 8, Math.PI / 4)) / 8 + 0.4 * noise.at(cx, cz, 30, 1079);
        return Math.abs(strip - Math.rint(strip)) > 0.42 ? -1 : 100 * eighth(cx, cz) + 50 + (int) Math.rint(strip);
    }
    private void fields(RandomSource r) {
        int size = 28;
        for (int i = -WIDE; i < WIDE; i += size) for (int j = -WIDE; j < WIDE; j += size) {
            int px0 = x + i, pz0 = z + j;
            double mx = px0 + size / 2.0, mz = pz0 + size / 2.0;
            boolean any = false;
            for (int k = 0; k < 36 && !any; k++) any = bed(px0 + 2 + k % 6 * 5, pz0 + 2 + k / 6 * 5) >= 0;
            if (any) part("field", mx, mz, size * 0.72, floor(mx, mz) + 26, w -> grown(w, px0, pz0, size));
        }
        if (mounts.isEmpty()) return;
        String animal = mounts.containsKey("minecraft:horse") ? "minecraft:horse" : mounts.keySet().stream().sorted().findFirst().orElseThrow();
        for (int k = 0; k < 2; k++) {
            double[] p = at(way + 0.5 + k * 3 + r.nextDouble(), TRACK);
            part("rider", p[0], p[1], 2, floor(p[0], p[1]) + 5, w -> { CompoundTag mount = Mounts.under(animal, Umrith.WHOSE.standing("captain"), w.r()); mount.putBoolean("PersistenceRequired", true); int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]); w.pile().live(px, dug(px, pz) + 1, pz, mount); });
        }
    }
    /** Pens for the herds, golems and cats about the lanes, and lamps along them. */
    private void life(RandomSource r) {
        String[] herds = {"horse", "cow", "sheep", "horse", "goat"};
        for (double[] p : pens) part("pen", p[0], p[1], p[2] * 1.1 + 3, floor(p[0], p[1]) + 8, w -> {
            java.util.Set<Long> done = new java.util.HashSet<>();
            for (double t = 0; t < 2 * Math.PI; t += 0.3 / p[2]) {
                double q = p[2] * (1 + 0.1 * Math.sin(3 * t + p[0]));
                int px = (int) Math.floor(p[0] + q * Math.cos(t)), pz = (int) Math.floor(p[1] + q * Math.sin(t));
                if (done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) for (int k = 1; k <= 2; k++) w.pile().put(px, dug(px, pz) + k, pz, FENCE);
            }
            int mx = (int) Math.floor(p[0]), mz = (int) Math.floor(p[1]);
            w.pile().put(mx, dug(mx, mz) + 1, mz, HAY);
            w.pile().put(mx + 2, dug(mx + 2, mz) + 1, mz, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3));
            for (int n = 4 + w.r().nextInt(3); n > 0; n--) { double t = w.r().nextDouble() * 2 * Math.PI; int px = (int) Math.floor(p[0] + 4 * Math.cos(t)), pz = (int) Math.floor(p[1] + 4 * Math.sin(t)); w.pile().live(px, dug(px, pz) + 1, pz, Folk.animal(w.r(), herds[(int) p[3]])); }
        });
        for (int k = 0; k < 7; k++) {
            double[] p = at(lane(k) + (k > 3 ? 0.5 : 0), RINGS[0] + (k > 3 ? 0 : 6));
            String kind = k < 2 ? "iron_golem" : "cat";
            part("animal", p[0], p[1], 2, floor(p[0], p[1]) + 5, w -> { int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]); w.pile().live(px, dug(px, pz) + 1, pz, being(kind, w.r())); });
        }
        for (int k = 0; k < LANES; k++) for (int n = 0; 80 + 15 * n < rim(lane(k)) - 6; n++) {
            double[] m = at(lane(k), 80 + 15 * n);
            double side = n % 2 == 0 ? 4.4 : -4.4;
            int px = (int) Math.floor(m[0] - side * Math.sin(lane(k))), pz = (int) Math.floor(m[1] + side * Math.cos(lane(k)));
            part("lamp", px, pz, 1, floor(px, pz) + 6, w -> Folk.lamp(w.pile(), px, dug(px, pz) + 1, pz, FENCE));
        }
    }
    private void grown(Work w, int px0, int pz0, int size) {
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int bed = bed(px + 0.5, pz + 0.5);
            if (bed < 0) continue;
            BlockState on = cover(px, pz);
            double one = noise.hash(px, pz, 1082);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.35) w.pile().put(px, dug(px, pz) + 1, pz, named("short_grass")); continue; }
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
        double cx = px + 0.5, cz = pz + 0.5, a = Math.atan2(cz - z, cx - x), q = Math.hypot(cx - x, cz - z), off = Math.abs(Math.IEEEremainder(a - way, 2 * Math.PI / LANES)) * q, past = q - rim(a);
        return Math.clamp(Math.min(past > -20 ? Math.max((off - 8) / 8, (past - 30) / 16) : 1, super.trees(px, pz)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 1083) + 0.45 * noise.hash(px, pz, 1084), d = from(cx, cz);
        if (in < -8 && w >= 0) return null;
        BlockState own = court.cover(px, pz);
        if (own != null) return own;
        if (w < 0) return mix < 0.4 ? RUT : mix < 0.7 ? DIRT : mix < 0.8 ? GRAVEL : null;
        // The course: hoofs have kept the grass off it, in lanes.
        if (Math.abs(d - TRACK) < 6) return Math.abs(Math.IEEEremainder(d + 2 * noise.at(cx, cz, 25, 1085), 6)) < 1.7 ? mix < 0.72 ? noise.hash(px, pz, 1086) < 0.5 ? RUT : DIRT : null : mix < 0.36 ? DIRT : null;
        if (bed(cx, cz) >= 0) return mix < 0.64 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        // Trodden bare about every fire.
        for (double[] f : fires) { double q = Math.hypot(cx - f[0], cz - f[1]); if (q < f[2] && mix < 0.95 - 0.055 * q) return noise.hash(px, pz, 1086) < 0.4 ? RUT : DIRT; }
        return w < 2.5 && mix < 0.45 ? DIRT : mix < 0.12 ? DIRT : null;
    }
}
