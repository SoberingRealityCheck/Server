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
 * The city about {@link Tealloch}: six roofed lanes run in to the great hearth, so that nobody ever crossed the snow alone. The houses
 * stand along them with a chimney each, the cattle wintered in yards and byres between, and the wall swells out in three lobes round the
 * longest lanes. People still live in it: the roofs are whole, there is smoke over every house, and each is painted as its owner likes.
 */
final class HearthCity extends City {
    private static final BlockState LOG = named("spruce_log"), DARK = named("dark_oak_log"), BOARD = named("spruce_planks"), TRIM = named("stripped_spruce_log"), FENCE = named("spruce_fence"), HAY = Blocks.HAY_BLOCK.defaultBlockState(), FIRE = Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true), GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState[] ROUGH = {named("cobblestone"), named("andesite"), named("stone"), named("cobblestone"), named("mossy_cobblestone")};
    private static final String[] CROPS = {"wheat", "wheat", "potatoes", "beetroots"};
    /** What a house is washed or painted with: its people's color, from wherever they came. */
    private static final BlockState[] PAINT = {named("calcite"), named("calcite"), named("red_terracotta"), named("yellow_terracotta"), named("light_blue_terracotta"), named("orange_terracotta"), named("green_terracotta"), named("white_terracotta")};
    private static final double RING = 104, INNER = 57;

    private final Tealloch hall;
    /** The way the longest lanes run, and the one with the gate. */
    private final double turn, way;
    private final int gate;
    private final List<double[]> posts = new ArrayList<>();

    HearthCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, seed, gloom, noise, decay, land);
        RandomSource r = RandomSource.create(seed ^ 0x48454152544843L);
        // The lobes go where the ground lets them.
        double kindest = 1e9, best = 0;
        for (int k = 0; k < 12; k++) {
            double a = k * Math.PI / 18, h = 6 * r.nextDouble();
            for (int l = 0; l < 3; l++) for (double d = 220; d < 330; d += 20) { double[] p = at(a + l * 2 * Math.PI / 3, d); h += Math.min(40, Math.abs(eased().applyAsDouble(p[0], p[1]) - base)); }
            if (h < kindest) { kindest = h; best = a; }
        }
        turn = best;
        double wide = 228 + 14 * r.nextDouble();
        reachOut(96, a -> Math.min(328, wide + 92 * Math.pow(Math.max(0, Math.cos(3 * (a - turn))), 0.8)));
        double easy = 1e9;
        int in = 0;
        for (int k = 0; k < 6; k++) {
            double worst = 3 * r.nextDouble(), last = eased().applyAsDouble(at(lane(k), INNER)[0], at(lane(k), INNER)[1]);
            for (double d = INNER; d < rim(lane(k)) + 12; d += 6) { double[] p = at(lane(k), d); double h = eased().applyAsDouble(p[0], p[1]); worst += 0.4 * Math.abs(h - last); last = h; }
            if (worst < easy) { easy = worst; in = k; }
        }
        gate = in;
        way = lane(gate);
        hall = new Tealloch(x, z, seed, gloom, noise, decay, land, way);
        heart = hall;
        kingdom = Tealloch.WHOSE;
        stone = hall.stone;
        streets();
        walls(r);
        lanes();
        market((px, pz) -> parts.stream().noneMatch(p -> p.what.equals("roofed lane") && Math.hypot(p.x - px, p.z - pz) < 11), new String[]{"red", "white", "yellow", "orange", "light_blue"}, FROM, FENCE);
        plots(r);
        yards(r);
        fields();
        life(r);
    }

    // The plan ----------------------------------------------------------------------------------

    private double lane(int k) { return turn + k * Math.PI / 3; }
    private double from(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }
    /** Its nearest lane, and how far from that one's middle line. */
    private int near(double px, double pz) { return Math.floorMod((int) Math.rint((Math.atan2(pz - z - 0.5, px - x - 0.5) - turn) / (Math.PI / 3)), 6); }
    private double aside(double px, double pz) { double a = Math.IEEEremainder(Math.atan2(pz - z - 0.5, px - x - 0.5) - turn, Math.PI / 3); return from(px, pz) * Math.sin(a); }
    /** How far out a lane is roofed. */
    private double end(int k) { return rim(lane(k)) - (k == gate ? 24 : 18); }
    /** Streets under the sky, across the lanes. */
    private double[] across(int k) { return rim(lane(k)) > 270 ? new double[]{152, 196, 240} : new double[]{152, 192}; }

    private void lane(double half, double[] p, double[] q) { if (in(p[0], p[1]) > 11 && in(q[0], q[1]) > 11) street(half, p, q); }
    private void streets() {
        for (int k = 0; k < 6; k++) {
            double a = lane(k);
            for (double d = INNER; d < end(k); d += 6) lane(2.2, at(a, d), at(a, Math.min(end(k), d + 6)));
            for (double d : across(k)) for (int s = -1; s <= 1; s += 2) for (double t = 0; t < 46; t += 5) lane(1.4, at(a + s * t / d, d + 3 * Math.sin(t / 15)), at(a + s * (t + 5) / d, d + 3 * Math.sin((t + 5) / 15)));
        }
        street(2.2, at(way, end(gate) - 2), at(way, rim(way) + 16));
        for (double t = 0; t < 2 * Math.PI; t += 0.05) lane(1.6, at(t, RING + 3 * Math.sin(5 * t)), at(t + 0.05, RING + 3 * Math.sin(5 * t + 0.25)));
    }
    @Override protected boolean open(double px, double pz) { return from(px, pz) > 66; }

    // The lanes' roofs ---------------------------------------------------------------------------

    private void lanes() {
        double size = 15;
        for (int k = 0; k < 6; k++) for (double d = INNER; d < end(k); d += size) {
            int which = k;
            double d0 = d, d1 = Math.min(end(k), d + size);
            double[] m = at(lane(k), (d0 + d1) / 2);
            part("roofed lane", m[0], m[1], 12, floor(m[0], m[1]) + 14, w -> gallery(w, which, d0, d1));
        }
    }
    private void gallery(Work w, int k, double d0, double d1) {
        double c = Math.cos(lane(k)), s = Math.sin(lane(k));
        double[] m = at(lane(k), (d0 + d1) / 2);
        for (int px = (int) m[0] - 13; px <= m[0] + 13; px++) for (int pz = (int) m[1] - 13; pz <= m[1] + 13; pz++) {
            double dx = px - x, dz = pz - z, u = dx * c + dz * s, v = Math.abs(-dx * s + dz * c);
            if (u < d0 || u >= d1 || v > 5.6) continue;
            // Open where another street goes through.
            boolean cross = Math.abs(u - RING - 3 * Math.sin(5 * lane(k))) < 3.2;
            for (double o : across(k)) cross |= Math.abs(u - o) < 2.6;
            double[] on = at(lane(k), u);
            int f = floor(on[0], on[1]), g = dug(px, pz), step = Math.floorMod((int) Math.floor(u), 9);
            boolean door = step >= 4 && step <= 6;
            if (v >= 3.4 && v < 4.4 && !cross) {
                boolean post = step == 0 || step == 8 || step == 3 || step == 7;
                int high = post ? 4 : door ? 0 : 2;
                for (int y = g + 1; y <= f + high; y++) w.pile().put(px, y, pz, post ? LOG : y == g + 1 ? wall(px, y, pz) : BOARD);
                w.pile().put(px, f + 5, pz, TRIM);
            }
            int roof = f + 5 + (int) Math.floor((5.6 - v) * 0.8);
            if (v < 3.4 || v >= 4.4 || cross) w.pile().put(px, roof, pz, BOARD);
            else w.pile().put(px, Math.max(roof, f + 6), pz, BOARD);
            w.pile().put(px, Math.max(roof, v >= 3.4 && v < 4.4 ? f + 6 : roof) + 1, pz, Tealloch.sod(noise, px, pz, -(px - on[0]) * 0 - (pz - on[1]) / 6));
            if (cross && v >= 3.4 && v < 4.4) w.pile().put(px, f + 5, pz, TRIM);
            if (v < 0.6 && step == 1 && noise.hash(px, pz, 1034) < 0.7) w.pile().put(px, roof - 1, pz, named("lantern").setValue(BlockStateProperties.HANGING, true));
        }
    }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        // One at the end of each lane but the gate's, and one on either hand of that.
        List<Double> stands = new ArrayList<>();
        for (int k = 0; k < 6; k++) if (k != gate) stands.add(lane(k));
        for (double a : stands) {
            double wide = 8.6 + 1.8 * r.nextDouble(), whole = 1;
            double[] p = at(a, rim(a) - 1);
            int foot = floor(p[0], p[1]), high = 11 + r.nextInt(5);
            BlockState[] kind = Tealloch.KINDS[r.nextInt(Tealloch.KINDS.length)];
            posts.add(new double[]{p[0], p[1], wide, foot});
            part("fort", p[0], p[1], wide + 5, foot + high + 18, w -> { drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, whole); stack(w, p[0] + (wide - 1) * Math.cos(a), p[1] + (wide - 1) * Math.sin(a), foot, high + 9, 2, kind); });
            marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        double d = rim(way);
        double[] g = at(way, d), in = at(way, d - 8);
        part("gate", g[0], g[1], 15, floor(g[0], g[1]) + 26, w -> gate(w, d));
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], span = Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI), b = a + span;
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = at(a + span / 2, rim(a + span / 2));
            part("wall", m[0], m[1], Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 7, (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(q[0], q[1])) + 18, w -> rampart(w.pile(), a, span));
        }
    }

    /** A thick wall of field stones, with a boarded walk on it under a roof of its own. */
    private void rampart(Masonry pile, double from, double span) {
        double length = Math.abs(span) * rim(from + span / 2);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) for (double off = -5; off <= 5; off += 0.5) {
            double[] p = at(from + span * t, rim(from + span * t) - off);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), here = Math.atan2(cz - z - 0.5, cx - x - 0.5);
            if (way(cx, cz) < 1 || Math.abs(in) > 4.2 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            double[] line = at(here, rim(here));
            int foot = dug(px, pz), level = floor(line[0], line[1]);
            boolean post = Math.abs(Math.IEEEremainder(here * 220, 5)) < 0.6;
            for (int y = Math.min(foot, level) - 2; y <= level + 14; y++) {
                double u = y - level;
                BlockState state = null;
                if (u <= 7) { if (Math.abs(in) < 2.7 - 0.1 * u) state = u == 7 ? BOARD : wall(px, y, pz); }
                // Boards outside, open to the city.
                else if (u <= 10) { if (in < -1 && in > -2.4) state = post ? LOG : u == 9 && Math.floorMod(px + pz, 3) == 0 ? AIR : BOARD; else if (in > 1.2 && in < 2.2 && post) state = LOG; }
                else { double roof = 11 + (3.4 - Math.abs(in)) * 0.7; if (Math.abs(in) < 3.6 && u <= roof && u > roof - 1) state = BOARD; else if (Math.abs(in) < 3.6 && u <= roof + 1 && u > roof) state = Tealloch.sod(noise, px, pz, 0); }
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }

    /** The snow gate: a deep porch with a steep roof, banners over it. */
    private void gate(Work w, double d) {
        double[] m = at(way, d);
        int foot = floor(m[0], m[1]);
        double c = Math.cos(way), s = Math.sin(way);
        for (int px = (int) m[0] - 14; px <= m[0] + 14; px++) for (int pz = (int) m[1] - 14; pz <= m[1] + 14; pz++) {
            double dx = px + 0.5 - m[0], dz = pz + 0.5 - m[1], out = dx * c + dz * s, side = Math.abs(-dx * s + dz * c), deep = 7 + 0.6 * Math.sin(side);
            if (side > 10.5 || Math.abs(out) > 9) continue;
            double roof = 17 - 1.35 * side;
            for (int y = Math.min(dug(px, pz), foot) - 1; y <= foot + 19; y++) {
                double u = y - foot;
                BlockState state = null;
                boolean arch = side < 3.6 && u > 0 && u < 5 + 3 * Math.sqrt(Math.max(0, 1 - side * side / 13));
                if (Math.abs(out) < deep && u < Math.min(9, roof - 1) && side > 3.6 && side < 9.4) state = Math.abs(out) > deep - 1.6 || side < 5 || side > 8 || u <= 0 ? wall(px, y, pz) : wall(px, y, pz);
                else if (arch) state = AIR;
                else if (u <= 0 && side < 9.4 && Math.abs(out) < deep) state = u == 0 ? paving(px, pz) : wall(px, y, pz);
                else if (Math.abs(out) < deep && u > 0 && u < roof - 1 && (Math.abs(out) > deep - 1.4 || u < 9.5) && u >= 8) state = Math.floorMod((int) (side * 2), 5) == 0 ? LOG : BOARD;
                if (u <= roof + 0.8 && u > roof - 1.2 && u > 2 && !arch) state = u > roof - 0.2 ? Tealloch.sod(noise, px, pz, 0) : DARK;
                if (state != null) w.pile().put(px, y, pz, state);
            }
        }
        for (int k = -1; k <= 1; k += 2) {
            double[] p = {m[0] - 11 * c - 6 * k * s, m[1] - 11 * s + 6 * k * c};
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 4, colors(), facing(way));
        }
        double[] p = at(way, d - 13);
        int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), at, dug(at[0], at[1]) + 1, 4 + w.r().nextInt(2), 2, new int[]{3, 1, 1, 0});
    }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"guest hall", "guest hall", "weavers", "smoke house", "smoke house", "forge", "bakery", "store", "guest hall", "sick house", "weavers", "store"};
        for (String of : works) for (int n = 0; n < 160; n++) {
            boolean guests = of.equals("guest hall");
            if (beside(r, r.nextInt(6), of, guests ? 13 + 2 * r.nextDouble() : 8 + 2 * r.nextDouble(), guests ? 6.6 : 5.4 + 0.8 * r.nextDouble(), 1)) break;
        }
        for (int n = 0; n < 2600; n++) beside(r, r.nextInt(6), "home", 5.4 + 2.2 * r.nextDouble(), 4.2 + 1.1 * r.nextDouble(), 1);
        for (Lot o : lots) {
            if (sold(o)) continue;
            part(o.of(), o.x(), o.z(), 1.2 * o.reach() + 4, o.floor() + 24, w -> house(w, o));
            if (!o.of().equals("home")) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x() + (o.b() + 1.5) * Math.cos(o.door())), o.floor() + 1, (int) Math.floor(o.z() + (o.b() + 1.5) * Math.sin(o.door()))});
        }
        lots.stream().filter(o -> o.of().equals("home")).limit(3).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        patrols(r, 76, 220);
    }

    /** A plot on a lane, on the street round the hall, or on one of the short ones. */
    private boolean beside(RandomSource r, int k, String of, double a, double b, double whole) {
        int kind = r.nextInt(5), side = r.nextBoolean() ? 1 : -1;
        double toward, along;
        double[] p;
        if (kind < 2) {
            double d = 70 + r.nextDouble() * (end(k) - 78);
            along = lane(k);
            double off = side * (b + 5.8 + r.nextDouble());
            double[] on = at(along, d);
            p = new double[]{on[0] - off * Math.sin(along), on[1] + off * Math.cos(along)};
            toward = along - side * Math.PI / 2;
        } else {
            double t, d;
            if (kind == 2) { t = r.nextDouble() * 2 * Math.PI; d = RING + 3 * Math.sin(5 * t); }
            else { double[] all = across(k); d = all[r.nextInt(all.length)]; double q = (r.nextBoolean() ? 1 : -1) * (12 + 34 * r.nextDouble()); t = lane(k) + q / d; d += 3 * Math.sin(Math.abs(q) / 15); }
            p = at(t, d + side * (b + 2.6 + r.nextDouble()));
            along = t + Math.PI / 2;
            toward = side > 0 ? t + Math.PI : t;
        }
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), a, b, along + 0.12 * (r.nextDouble() - 0.5), toward, whole), 1.8, 9);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return ROUGH[(int) (noise.hash(px * 5L + y, pz * 3L - y, 1039) * ROUGH.length)]; }
    @Override protected BlockState paving(int px, int pz) { double one = noise.hash(px, pz, 1040); return one < 0.4 ? named("cobblestone") : one < 0.7 ? GRAVEL : one < 0.85 ? named("andesite") : named("coarse_dirt"); }
    @Override protected BlockState band() { return TRIM; }
    @Override protected BlockState crest() { return named("cobblestone"); }
    @Override protected Guards.Colors colors() { return Tealloch.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Tealloch.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "guest hall", "smoke house", "bakery" -> "kitchen"; default -> null; }; }

    /** A chimney of some people's stone. */
    private void stack(Work w, double cx, double cz, int foot, int high, double wide, BlockState[] kind) {
        for (int y = foot; y <= foot + high; y++) for (int px = (int) (cx - wide) - 1; px <= cx + wide + 1; px++) for (int pz = (int) (cz - wide) - 1; pz <= cz + wide + 1; pz++) {
            double q = Math.hypot(px + 0.5 - cx, pz + 0.5 - cz), here = wide * (y > foot + high - 2 ? 1.1 : 1.15 - 0.3 * (y - foot) / high);
            if (q < here) w.pile().put(px, y, pz, q < 0.6 && y > foot + high - 3 ? AIR : kind[(int) (noise.hash(px * 5L + y, pz * 3L - y, 1041) * kind.length)]);
        }
    }

    /** Bowed sides of field stone, low, under a thick roof of turf that nearly meets the ground; a tall chimney at one end. */
    private void house(Work w, Lot o) {
        double edge = 1.3 / Math.min(o.a(), o.b()), rise = o.b() * 0.95;
        BlockState paint = PAINT[w.r().nextInt(PAINT.length)];
        int f = o.floor(), reach = (int) (1.2 * o.reach()) + 3;
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = o.across(cx, cz), k = Math.pow(Math.pow(Math.abs(u) / o.a(), 2.6) + Math.pow(Math.abs(v) / o.b(), 2.6), 1 / 2.6);
            if (k > 1.2) continue;
            double to = Math.cos(o.turn() - o.door()) * u + Math.cos(o.turn() + Math.PI / 2 - o.door()) * v, side = Math.abs(-Math.sin(o.turn() - o.door()) * u - Math.sin(o.turn() + Math.PI / 2 - o.door()) * v);
            if (k <= 1) for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && k < 1 - edge ? noise.hash(px, pz, 1042) < 0.7 ? BOARD : paving(px, pz) : wall(px, y, pz));
            double roof = 2.6 + rise * (1.2 - Math.max(Math.abs(v) / o.b(), 1.1 * k - 0.25)), mix = noise.hash(px, pz, 1044);
            boolean door = to > 0 && side < 1.4;
            for (int h = 1; h <= roof + 1.4; h++) {
                BlockState state = null;
                if (door && h <= 3 && k > 1 - edge) state = AIR;
                else if (k <= 1 && k > 1 - edge && h < roof - 0.4) state = h == 2 && Math.abs(Math.IEEEremainder(u, 4.4)) < 0.6 && !door ? named("glass") : h > 1 ? paint : wall(px, f + h, pz);
                else if (h > roof - 0.9 && h >= 2) state = h > roof + 0.1 ? Math.abs(v) < 0.9 || k > 1.13 ? paint : Tealloch.sod(noise, px, pz, -(pz + 0.5 - o.z()) / 9) : BOARD;
                else if (k < 1 - edge) state = AIR;
                if (state != null) w.pile().put(px, f + h, pz, state);
            }
            if (Math.abs(v) < 0.6 && k < 1) w.pile().put(px, f + (int) Math.floor(2.6 + rise * (1.2 - Math.max(0, 1.1 * k - 0.25))) - 1, pz, along(DARK, o.turn()));
        }
        furnish(w, o);
        int end = w.r().nextBoolean() ? 1 : -1;
        int[] c = spot(o, end * (o.a() - 1.2), 0), hearth = spot(o, end * (o.a() - 3.6), 0);
        stack(w, c[0] + 0.5, c[1] + 0.5, f - 1, (int) (4 + rise + 5 * w.r().nextDouble() + 3), o.of().equals("home") ? 1.5 : 2.1, Tealloch.KINDS[w.r().nextInt(Tealloch.KINDS.length)]);
        if (free(w, hearth, f + 1)) w.pile().put(hearth[0], f + 1, hearth[1], FIRE);
        // Smoke from the chimney: the fire that makes it sits in the flue.
        int cap = f - 1;
        while (w.pile().solid(c[0], cap + 1, c[1])) cap++;
        if (w.pile().get(c[0], cap + 1, c[1]) != null) w.pile().put(c[0], cap + 1, c[1], FIRE);
        Folk.lamp(w.pile(), (int) Math.floor(o.x() + (o.b() + 1.6) * Math.cos(o.door()) - 2.6 * Math.sin(o.door())), dug((int) Math.floor(o.x() + (o.b() + 1.6) * Math.cos(o.door()) - 2.6 * Math.sin(o.door())), (int) Math.floor(o.z() + (o.b() + 1.6) * Math.sin(o.door()) + 2.6 * Math.cos(o.door()))) + 1, (int) Math.floor(o.z() + (o.b() + 1.6) * Math.sin(o.door()) + 2.6 * Math.cos(o.door())), FENCE);
        people(w, o);
    }
    private static BlockState along(BlockState log, double a) { return log.setValue(BlockStateProperties.AXIS, Math.abs(Math.cos(a)) > Math.abs(Math.sin(a)) ? Direction.Axis.X : Direction.Axis.Z); }

    private void furnish(Work w, Lot o) {
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, a = 0.5 * o.a(), b = 0.5 * o.b() * back;
        RandomSource r = w.r();
        switch (o.of()) {
            case "guest hall" -> {
                String[] of = {"red_carpet", "white_carpet", "brown_carpet", "orange_carpet"};
                for (int k = -4; k <= 4; k++) for (int s = -1; s <= 1; s += 2) if (r.nextInt(5) > 0) set(w, spot(o, k * 1.9, 0.62 * o.b() * s), y, named(of[r.nextInt(4)]));
                full(w, spot(o, a, b), y);
                keepers(w.pile(), spot(o, 0, 0), y, 3, 1, new int[]{3, 1, 0, 0});
            }
            case "weavers" -> { for (int k = -2; k <= 2; k++) { set(w, spot(o, k * 2, b), y, named("loom")); if (r.nextBoolean()) set(w, spot(o, k * 2 + 1, b), y, named(r.nextBoolean() ? "red_wool" : "white_wool")); } full(w, spot(o, 0, 0), y); }
            case "smoke house" -> { for (int k = -2; k <= 2; k++) { set(w, spot(o, k * 1.6, b), y, k % 2 == 0 ? named("smoker") : BARREL); } set(w, spot(o, 0, 0), y, FIRE); full(w, spot(o, a, 0), y); }
            case "forge" -> { set(w, spot(o, 0, 0), y, named("anvil")); set(w, spot(o, -1, b), y, named("blast_furnace")); set(w, spot(o, 1, b), y, Blocks.CAULDRON.defaultBlockState()); set(w, spot(o, 2, b), y, named("grindstone")); full(w, spot(o, a, 0), y); }
            case "bakery" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.6, b), y, k % 2 == 0 ? named("furnace") : HAY); full(w, spot(o, 0, 0), y); }
            case "store" -> { for (int k = -2; k <= 2; k++) { set(w, spot(o, k * 1.5, b), y, r.nextBoolean() ? BARREL : HAY); if (r.nextBoolean()) set(w, spot(o, k * 1.5, b), y + 1, BARREL); } full(w, spot(o, 0, 0), y); full(w, spot(o, a, 0), y); }
            case "sick house" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.8, b), y, named("white_carpet")); set(w, spot(o, 0, 0), y, named("brewing_stand")); full(w, spot(o, a, 0), y); }
            default -> {
                set(w, spot(o, 0, b), y, HAY);
                set(w, spot(o, 1, b), y, named(r.nextBoolean() ? "red_carpet" : "brown_carpet"));
                if (r.nextBoolean()) set(w, spot(o, -a, b), y, r.nextBoolean() ? named("crafting_table") : named("composter"));
                if (r.nextInt(16) == 0) full(w, spot(o, -a, 0), y);
            }
        }
    }
    private static final String[] FROM = {"snow", "snow", "taiga", "plains", "desert", "savanna", "swamp", "jungle"}, DYES = {"red", "white", "brown", "orange", "blue", "green", "yellow"};
    /** Who lives there: one bed for each, and one with a trade where there is work. */
    private void people(Work w, Lot o) {
        RandomSource r = w.r();
        int y = o.floor() + 1, slept = 0, most = o.of().equals("guest hall") ? 6 : o.of().equals("home") ? 1 + r.nextInt(2) : 1;
        double front = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? 1 : -1;
        for (int n = 0; n < 24 && slept < most; n++) if (Folk.bed(w.pile(), spot(o, (1.3 * r.nextDouble() - 0.65) * o.a(), (r.nextBoolean() ? 0.45 : -0.5) * o.b() * front), y, o.turn(), DYES[r.nextInt(DYES.length)])) slept++;
        String work = switch (o.of()) { case "weavers" -> "shepherd"; case "smoke house" -> "butcher"; case "forge" -> r.nextBoolean() ? "armorer" : "toolsmith"; case "bakery" -> "farmer"; case "store" -> "fletcher"; case "sick house" -> "cleric"; default -> "none"; };
        int[] in = spot(o, 0, 0);
        if (w.pile().solid(in[0], y, in[1])) return;
        String from = FROM[r.nextInt(FROM.length)];
        for (int n = 0; n < slept; n++) if (n == 0 && !work.equals("none") || r.nextInt(5) < 2) w.pile().live(in[0], y, in[1], Folk.villager(r, o.of().equals("guest hall") ? FROM[r.nextInt(FROM.length)] : from, n == 0 ? work : "none", n > 0 && r.nextInt(3) == 0));
    }
    /** Golems and cats in the streets. */
    private void life(RandomSource r) {
        for (int n = 0, put = 0; n < 400 && put < 12; n++) {
            double[] p = at(r.nextDouble() * 2 * Math.PI, 70 + 150 * r.nextDouble());
            if (way(p[0], p[1]) > -0.6 || in(p[0], p[1]) < 14) continue;
            String kind = put++ < 4 ? "iron_golem" : "cat";
            part("animal", p[0], p[1], 2, floor(p[0], p[1]) + 5, w -> { int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]); w.pile().live(px, dug(px, pz) + 1, pz, being(kind, w.r())); });
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    // Yards and fields ----------------------------------------------------------------------------

    /** Pens for the winter, each with a rack of hay down the middle. */
    private void yards(RandomSource r) {
        List<double[]> pens = new ArrayList<>();
        for (int n = 0; n < 500 && pens.size() < 9; n++) {
            double a = r.nextDouble() * 2 * Math.PI, d = 118 + 90 * r.nextDouble(), wide = 8 + 5 * r.nextDouble();
            double[] p = at(a, d);
            if (Math.abs(aside(p[0], p[1])) < 34 || in(p[0], p[1]) < wide + 12 || way(p[0], p[1]) < 4 || pens.stream().anyMatch(q -> Math.hypot(q[0] - p[0], q[1] - p[1]) < q[2] + wide + 6)) continue;
            boolean clear = true;
            for (int k = 0; k < 24; k++) clear &= way(p[0] + (wide + 3) * Math.cos(k * Math.PI / 6) * (k < 12 ? 1 : 0.5), p[1] + (wide + 3) * Math.sin(k * Math.PI / 6) * (k < 12 ? 1 : 0.5)) > 1;
            for (Lot o : lots) clear &= o.outside(p[0], p[1]) > wide + 2;
            if (!clear) continue;
            pens.add(new double[]{p[0], p[1], wide});
            double phase = 6 * r.nextDouble();
            part("pen", p[0], p[1], wide + 3, floor(p[0], p[1]) + 9, w -> { pen(w, p, wide, phase); String kind = new String[]{"sheep", "cow", "goat", "sheep", "horse"}[w.r().nextInt(5)]; for (int k = 3 + w.r().nextInt(3); k > 0; k--) { double t = w.r().nextDouble() * 2 * Math.PI; int px = (int) Math.floor(p[0] + 0.5 * wide * Math.cos(t)), pz = (int) Math.floor(p[1] + 0.5 * wide * Math.sin(t)); w.pile().live(px, dug(px, pz) + 1, pz, Folk.animal(w.r(), kind)); } });
        }
        this.pens = pens;
    }
    private List<double[]> pens = List.of();
    private void pen(Work w, double[] p, double wide, double phase) {
        for (int px = (int) (p[0] - wide) - 2; px <= p[0] + wide + 2; px++) for (int pz = (int) (p[1] - wide) - 2; pz <= p[1] + wide + 2; pz++) {
            double dx = px + 0.5 - p[0], dz = pz + 0.5 - p[1], a = Math.atan2(dz, dx), edge = wide * (1 + 0.1 * Math.sin(3 * a + phase)) - Math.hypot(dx, dz);
            int g = dug(px, pz);
            if (edge > 0 && edge < 1.2) { w.pile().put(px, g + 1, pz, FENCE); w.pile().put(px, g + 2, pz, FENCE); }
            else if (Math.abs(dx * Math.sin(phase) - dz * Math.cos(phase)) < 0.6 && Math.hypot(dx, dz) < wide * 0.55 && noise.hash(px, pz, 1046) < 0.75) w.pile().put(px, g + 1, pz, HAY);
        }
    }

    private int bed(double cx, double cz) {
        double d = from(cx, cz);
        if (d < 124 || Math.abs(aside(cx, cz)) < 30 || in(cx, cz) < 12 || way(cx, cz) < 4) return -1;
        int k = near(cx, cz);
        // Rye between some of the lanes, and grass between the rest.
        if (noise.hash(k + 7 + x, z, 1047) < 0.45) return -1;
        for (double[] p : pens) if (Math.hypot(cx - p[0], cz - p[1]) < p[2] + 4) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < 3) return -1;
        double strip = (d + 3 * noise.at(cx, cz, 24, 1048)) / 9;
        return Math.abs(strip - Math.rint(strip)) > 0.42 ? -1 : 100 * k + (int) Math.rint(strip);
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
    }
    private void grown(Work w, int px0, int pz0, int size) {
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int bed = bed(px + 0.5, pz + 0.5);
            if (bed < 0) continue;
            BlockState on = cover(px, pz);
            double one = noise.hash(px, pz, 1049);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.3) w.pile().put(px, dug(px, pz) + 1, pz, named("short_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed, CROPS.length)]);
            crop = crop.is(Blocks.BEETROOTS) ? crop.setValue(BlockStateProperties.AGE_3, Math.min(3, (int) (1 + 3 * one))) : crop.setValue(BlockStateProperties.AGE_7, Math.min(7, (int) (3 + 6 * one)));
            w.pile().put(px, dug(px, pz) + 1, pz, crop);
        }
    }

    @Override protected double dig(double px, double pz, double height) {
        for (double[] o : posts) { double q = Math.hypot(px - o[0], pz - o[1]) - o[2]; if (q < 12) { double t = Math.clamp((q - 4) / 8, 0, 1); height = o[3] * (1 - t) + height * t; } }
        // The way in a lane is as high as its middle.
        double d = from(px, pz), v = Math.abs(aside(px, pz));
        if (d > 66 && v < 9) {
            int k = near(px, pz);
            if (d < end(k)) { double[] on = at(lane(k), d); double h = floor(on[0], on[1]), t = Math.clamp((v - 4.5) / 4.5, 0, 1), s = Math.clamp((d - 66) / 20, 0, 1); height += s * (1 - t) * (h - height); }
        }
        return height;
    }
    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, a = Math.atan2(cz - z, cx - x), q = Math.hypot(cx - x, cz - z), off = turned(a, way) * q, past = q - rim(way);
        double road = past > -20 && turned(a, way) < 1 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 1050)) / 9, (past - 30) / 16) : 1;
        return Math.clamp(Math.min(road, super.trees(px, pz)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 1051) + 0.45 * noise.hash(px, pz, 1052);
        if (in < -8 && w >= 0) return null;
        BlockState own = hall.cover(px, pz);
        if (own != null) return own;
        if (w < 0) return mix < 0.4 ? named("cobblestone") : mix < 0.65 ? GRAVEL : mix < 0.85 ? DIRT : named("andesite");
        for (double[] p : pens) if (Math.hypot(cx - p[0], cz - p[1]) < p[2]) return mix < 0.5 ? DIRT : mix < 0.62 ? named("podzol") : null;
        if (bed(cx, cz) >= 0) return mix < 0.62 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return w < 3 && mix < 0.45 ? DIRT : mix < 0.12 ? DIRT : null;
    }
}
