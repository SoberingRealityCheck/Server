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
 * The city of those who held the river ({@link Battour}): levee behind levee, each raised when the river had won the last. The houses
 * stand end-on along the dry foot of each, narrow vaults of brick with a chimney; behind the last levee every household had one furrow's
 * width of land and all the length it could plough. Brickworks fed it all. The river has been through each levee once, never where it was mended.
 *
 * <p>The seed draws how the levees wander, where each gave way and how far the sand was carried, and who lived where.
 */
final class LeveeCity extends City {
    private static final int DRY = Integer.MIN_VALUE;
    private static final double[] LINES = {112, 168, 224};
    private static final double STRIP = 11;
    private static final BlockState TRIM = named("calcite"), RUST = named("waxed_exposed_copper"), LOG = named("dark_oak_log"), BOARD = named("dark_oak_planks"), GRAVEL = Blocks.GRAVEL.defaultBlockState(), CLAY = Blocks.CLAY.defaultBlockState(),
            TURF = named("grass_block"), SAND = named("sand"), MUD = named("mud"), PACKED = named("packed_mud"), BRICK = named("bricks"), HAY = Blocks.HAY_BLOCK.defaultBlockState();
    private static final String[] CROPS = {"wheat", "potatoes", "beetroots", "wheat", "carrots"};

    private final Battour bend;
    private final DoubleBinaryOperator wet;
    private final double up, way, lane, far;
    private final int side;
    /** Where along itself each levee broke, and how wide by half. */
    private final double[][] broke = new double[LINES.length][];
    private final List<double[]> posts = new ArrayList<>();

    LeveeCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, DoubleBinaryOperator water) {
        super(x, z, seed, gloom, noise, decay, land);
        wet = remembered(x, z, WIDE + 20, water);
        RandomSource r = RandomSource.create(seed ^ 0x4C455645454CL);
        double kindest = -1e9, best = 0;
        for (int k = 0; k < 48; k++) {
            double a = k * Math.PI / 24, good = 0;
            for (double d = 60; d <= 320; d += 20) for (int s = -2; s <= 2; s++) { double[] p = at(a + Math.PI + 0.25 * s, d), q = at(a + 0.3 * s, d); good += (wet(p[0], p[1]) ? 1 : 0) - (wet(q[0], q[1]) ? 4 : 0); }
            if (good > kindest) { kindest = good; best = a; }
        }
        up = best;
        bend = new Battour(x, z, seed, gloom, noise, decay, land, wet, up);
        heart = bend;
        kingdom = Battour.WHOSE;
        stone = bend.stone;
        far = 306 + 18 * r.nextDouble();
        reachOut(100, a -> { double d = 70; while (d < far && !wet(at(a, d)[0], at(a, d)[1]) && !wet(at(a, d + 14)[0], at(a, d + 14)[1])) d += 2; return d; });
        int[] foot = bend.approach();
        lane = v(foot[0] + 0.5, foot[1] + 0.5);
        side = lane > 0 ? 1 : -1;
        double turn = up;
        for (double t = -1.5; t < 1.5; t += 0.005) { double[] p = at(up + t, rim(up + t)); if (Math.abs(v(p[0], p[1]) - lane) < 1.5 && u(p[0], p[1]) > 0) turn = up + t; }
        way = turn;
        for (int k = 0; k < LINES.length; k++) broke[k] = new double[]{-side * (10 + 70 * r.nextDouble()) + (k == 1 ? side * 40 : 0), 9 + 7 * r.nextDouble()};
        streets();
        walls(r);
        plots(r);
        fields();
    }

    // The plan ----------------------------------------------------------------------------------

    private boolean wet(double px, double pz) { return wet.applyAsDouble(px, pz) > -1000; }
    private double u(double px, double pz) { return bend.u(px, pz); }
    private double v(double px, double pz) { return bend.v(px, pz); }
    private double from(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }
    /** The line of a levee: they bow a little round the bend, and wander. */
    private double line(int k, double v) { return LINES[k] - 0.0011 * v * v + 6 * Math.sin(v / 47 + 2 * k + seed % 7) + 3 * Math.sin(v / 19 + k); }
    /** Blocks landward of a levee's middle, nearly. */
    private double behind(int k, double px, double pz) { return u(px, pz) - line(k, v(px, pz)); }
    @Override protected double steepest() { return 5; }
    @Override protected double uneven() { return 3.4; }
    @Override protected java.util.function.IntBinaryOperator flooded() { return (px, pz) -> { double w = wet.applyAsDouble(px + 0.5, pz + 0.5); return w > -1000 ? (int) Math.round(w) : DRY; }; }
    @Override double ground(int px, int pz, double natural) { return wet(px + 0.5, pz + 0.5) ? natural : super.ground(px, pz, natural); }

    private void lane(double half, double[] p, double[] q) { if (in(p[0], p[1]) > 10 && in(q[0], q[1]) > 10 && from(p[0], p[1]) > 88 && !wet(p[0], p[1])) street(half, p, q); }
    /** The ways through: the road, and lanes over the levees. */
    private double[] crossings() { return new double[]{lane, lane - side * 82, lane - side * 170, lane + side * 78, lane - side * 245}; }
    private void streets() {
        double[] g = at(way, rim(way) + 15), i = at(way, rim(way) - 14);
        street(2.5, g, i);
        double[] c = crossings();
        for (int k = 0; k < c.length; k++) for (double d = k == 0 ? 36 : 84; d < 330; d += 5) {
            double bend0 = k == 0 ? 0 : 3 * Math.sin(d / 25 + k), bend1 = k == 0 ? 0 : 3 * Math.sin((d + 5) / 25 + k);
            double[] p = bend.at(d, c[k] + bend0), q = bend.at(d + 5, c[k] + bend1);
            lane(k == 0 ? 2.5 : 1.5, p, q);
        }
        // One along the dry foot of each levee, and one more behind the houses.
        for (int k = 0; k < LINES.length; k++) for (double v = -320; v < 320; v += 5) lane(1.6, bend.at(line(k, v) + 28, v), bend.at(line(k, v + 5) + 28, v + 5));
    }
    @Override protected boolean open(double px, double pz) {
        if (from(px, pz) < 104) return false;
        for (int k = 0; k < LINES.length; k++) if (Math.abs(behind(k, px, pz)) < 9.5) return false;
        return true;
    }

    // Levees and walls ---------------------------------------------------------------------------

    private void walls(RandomSource r) {
        // Where the wall comes down to the river on either hand, by the road, and between.
        List<Double> stands = new ArrayList<>();
        for (int s = -1; s <= 1; s += 2) for (double o = 0.3; o < Math.PI; o += 0.02) { double a = up + s * o; double[] p = at(a, rim(a) + 16); if (wet(p[0], p[1])) { stands.add(a - s * 0.1); break; } }
        stands.add(way + 0.085); stands.add(way - 0.085);
        for (double o : new double[]{0.5, -0.5, 1.1, -1.1}) if (stands.stream().allMatch(a -> turned(a, up + o) > 0.3)) stands.add(up + o);
        for (double a : stands) {
            double wide = 8.4 + 1.4 * r.nextDouble(), whole = 0.35 + 0.65 * r.nextDouble();
            double[] p = at(a, rim(a));
            if (wet(p[0], p[1]) || rim(a) < 112) continue;
            int foot = floor(p[0], p[1]), high = 12 + r.nextInt(6);
            posts.add(new double[]{p[0], p[1], wide, foot, a});
            part("fort", p[0], p[1], wide + 5, foot + high + 12, w -> drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, whole));
            marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        double[] g = at(way, rim(way)), in = at(way, rim(way) - 8);
        part("gate", g[0], g[1], 16, floor(g[0], g[1]) + 26, this::gate);
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], span = Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI), b = a + span;
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = at(a + span / 2, rim(a + span / 2));
            // The river side has the great wall and no other.
            if (Math.cos(a + span / 2 - up) < -0.2 && rim(a + span / 2) < 150) continue;
            part("wall", m[0], m[1], Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 10, (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(q[0], q[1])) + 18, w -> rampart(w.pile(), a, span));
        }
        for (int k = 0; k < LINES.length; k++) {
            int which = k;
            for (double v = -320; v < 320; v += 22) {
                double from = v;
                double[] m = bend.at(line(k, v + 11), v + 11);
                if (in(m[0], m[1]) < -4 || from(m[0], m[1]) < 100) continue;
                part("levee", m[0], m[1], 21, floor(m[0], m[1]) + 16, w -> levee(w.pile(), which, from));
            }
        }
        double v = lane - side * 40;
        double[] top = bend.at(line(1, v), v);
        if (in(top[0], top[1]) > 25 && Math.abs(v - broke[1][0]) > broke[1][1] + 22) marks.put("levee", new int[]{(int) Math.floor(top[0]), dug((int) Math.floor(top[0]), (int) Math.floor(top[1])) + 6, (int) Math.floor(top[1])});
    }

    /** How high a levee still stands at a place: down to nothing where the river came through and where a way goes over. */
    private double levels(int k, double v, double worn) {
        double b = (v - broke[k][0]) / broke[k][1];
        return (7.6 + 0.8 * k) * (1 - Math.exp(-b * b * b * b)) * Math.min(1, 0.72 + 0.6 * worn);
    }
    private void levee(Masonry pile, int k, double v0) {
        for (int px = (int) bend.at(line(k, v0 + 11), v0 + 11)[0] - 20, x1 = px + 41; px < x1; px++) for (int pz = (int) bend.at(line(k, v0 + 11), v0 + 11)[1] - 20, z1 = pz + 41; pz < z1; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, v = v(cx, cz), off = behind(k, cx, cz), w = way(cx, cz);
            if (v < v0 || v >= v0 + 22 || Math.abs(off) > 12 || in(cx, cz) < 6 || from(cx, cz) < 100 || wet(cx, cz)) continue;
            double[] mid = bend.at(line(k, v), v);
            double worn = noise.even(cx, cz, 24, 1111), high = levels(k, v, worn);
            int foot = dug(px, pz), level = floor(mid[0], mid[1]);
            // Brick to the river, turf to the houses.
            double top = high - (off < 0 ? Math.max(0, -off - 2) * 2.2 : Math.max(0, off - 2.4) * 0.85);
            // Lanes go over in an easy cut.
            top = Math.min(top, Math.max(0, w) * 0.9);
            boolean faced = off < -1.2 && noise.even(cx, cz, 9, 1112) < 0.66;
            for (int y = Math.min(foot, level) - 1; y <= level + top - 0.5; y++) {
                double u = level + top - y;
                pile.put(px, y, pz, faced ? wall(px, y, pz) : u < 1.5 ? Math.abs(off) < 1.6 && noise.hash(px, pz, 1113) < 0.6 ? BRICK : TURF : u < 3 ? DIRT : PACKED);
            }
            // A parapet along the crown, and shallow buttresses under it.
            if (faced && off < -1.2 && off > -2.3 && high > 5 && top > 5 && Math.floorMod((int) Math.floor(v), 7) < 5 && w > 6) pile.put(px, level + (int) Math.floor(top + 0.5), pz, TRIM);
        }
    }

    /** The outer wall: brick on a bank of its own clay, bellied like the great one, and through in places. */
    private void rampart(Masonry pile, double from, double span) {
        double length = Math.abs(span) * rim(from + span / 2);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) for (double off = -7; off <= 9; off += 0.5) {
            double[] p = at(from + span * t, rim(from + span * t) - off);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), here = Math.atan2(cz - z - 0.5, cx - x - 0.5);
            if (wet(cx, cz) || w < 1 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            if (in > 0 && posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] + 12 && Math.abs(-(cx - o[0]) * Math.sin(o[4]) + (cz - o[1]) * Math.cos(o[4])) < 4)) continue;
            double[] line = at(here, rim(here));
            int foot = dug(px, pz), level = floor(line[0], line[1]);
            double left = noise.even(line[0], line[1], 28, 1114), whole = left < 0.36 ? 11 * Math.max(0, left - 0.16) / 0.2 : 11, bay = Math.abs(Math.IEEEremainder(here * rim(here), 8));
            double stands = whole + 1.5 * (noise.hash(px, pz, 1115) - 0.5), bank = Math.min(7, whole - 2) - Math.max(0, in - 2) * 0.95;
            for (int y = Math.min(foot, level) - 2; y <= level + 14; y++) {
                double h = y - level, lean = 2.2 * Math.pow(Math.clamp(h / 11, 0, 1), 2.4);
                BlockState state = null;
                // Its head curls outward, over whoever stands there.
                if (h <= stands && in > -2 - lean && in < 1.6 - lean) state = Math.abs(h - 8) < 0.6 ? TRIM : wall(px, y, pz);
                else if (h <= Math.min(7, stands - 3) && in > -4.2 + 0.25 * h && in <= -2 && bay < 1.3) state = wall(px, y, pz);
                else if (in >= 1.5 && in < 9 && h <= Math.min(bank, 0.9 * Math.max(0, w))) state = h > bank - 1 ? TURF : DIRT;
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }

    /** One great arch of brick with the two halves of its crest curling to each other over the road. */
    private void gate(Work w) {
        double[] m = at(way, rim(way));
        int foot = floor(m[0], m[1]);
        double lean = Math.atan2(rim(way + 0.03) - rim(way - 0.03), 0.06 * rim(way)), out = way - lean, c = Math.cos(out), s = Math.sin(out);
        for (int px = (int) m[0] - 15; px <= m[0] + 15; px++) for (int pz = (int) m[1] - 15; pz <= m[1] + 15; pz++) {
            double dx = px + 0.5 - m[0], dz = pz + 0.5 - m[1], o = dx * c + dz * s, q = -dx * s + dz * c;
            if (Math.abs(q) > 12 || Math.abs(o) > 5) continue;
            for (int y = Math.min(dug(px, pz), foot) - 1; y <= foot + 22; y++) {
                double h = y - foot, inner = 4.2 - (h > 9 ? 0.09 * (h - 9) * (h - 9) : 0), outer = 11 - 0.02 * h * h, deep = 4 - 0.09 * h;
                BlockState state = null;
                if (h <= 0) state = Math.abs(q) < 11 ? h == 0 && Math.abs(q) < 4 ? paving(px, pz) : wall(px, y, pz) : null;
                else if (Math.abs(q) < inner && h < 16) state = AIR;
                else if (Math.abs(q) < outer - Math.max(0, h - 12) * 0.9 && Math.abs(o) < deep && h < (q * side > 0 ? 18 : 14.5) + 3 * (wear(px, 0, pz) - 0.5)) state = Math.floorMod((int) h, 6) == 5 ? TRIM : wall(px, y, pz);
                if (state != null) w.pile().put(px, y, pz, state);
            }
        }
        for (int g = -1; g <= 1; g += 2) {
            int px = (int) Math.floor(m[0] - 7 * c - 6 * g * s), pz = (int) Math.floor(m[1] - 7 * s + 6 * g * c);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 5, colors(), facing(way));
        }
        double[] p = at(way, rim(way) - 14);
        int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), at, dug(at[0], at[1]) + 1, 4 + w.r().nextInt(2), 2, new int[]{3, 1, 1, 0});
    }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"assembly", "pump house", "kiln", "kiln", "kiln", "kiln", "drying shed", "drying shed", "smokehouse", "smokehouse", "sand store", "granary", "granary", "boat house", "bakehouse", "kiln", "smokehouse"};
        for (String of : works) for (int n = 0; n < 220; n++) {
            boolean round = round(of), hall = of.equals("assembly");
            double a = hall ? 12 : of.equals("pump house") ? 8.6 : round ? 5.4 + 1.2 * r.nextDouble() : 7 + 0.8 * r.nextDouble(), b = hall ? 8.6 : round ? a : 5 + 0.7 * r.nextDouble();
            // The kilns stand together, by the clay.
            double v = of.equals("kiln") || of.equals("drying shed") ? -side * (60 + 90 * r.nextDouble()) : 460 * (r.nextDouble() - 0.5);
            if (beside(r, hall ? 2 : r.nextInt(3), v, of, a, b, 0.55 + 0.45 * r.nextDouble())) break;
        }
        for (int n = 0; n < 4200; n++) beside(r, r.nextInt(3), 620 * (r.nextDouble() - 0.5), "home", 5.4 + 1.5 * r.nextDouble(), 3.3 + 0.5 * r.nextDouble(), r.nextDouble());
        for (Lot o : lots) {
            part(o.of(), o.x(), o.z(), 1.15 * o.reach() + 4, o.floor() + (round(o.of()) ? 24 : 18), w -> { if (round(o.of())) dome(w, o); else vault(w, o); });
            if (!o.of().equals("home")) marks.putIfAbsent(o.of(), before(o));
        }
        lots.stream().filter(o -> o.of().equals("home") && o.whole() > 0.35).limit(3).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 2, (int) Math.floor(o.z())}));
        patrols(r, 110, 180);
    }
    private static boolean round(String of) { return of.equals("kiln") || of.equals("smokehouse") || of.equals("pump house"); }
    private int[] before(Lot o) { return new int[]{(int) Math.floor(o.x()), o.floor() + (round(o.of()) ? 1 : 2), (int) Math.floor(o.z())}; }
    /** On one side or the other of the street behind a levee, end-on to it. */
    private boolean beside(RandomSource r, int k, double v, String of, double a, double b, double whole) {
        int out = r.nextBoolean() ? 1 : -1;
        double u = line(k, v) + 28 + out * (a + 4.4 + 0.5 * r.nextDouble());
        double[] p = bend.at(u, v);
        if (wet(p[0], p[1]) || floor(p[0], p[1]) > base + 30) return false;
        double slope = Math.atan2(line(k, v + 2) - line(k, v - 2), 4), door = up - slope + (out > 0 ? Math.PI : 0) + 0.06 * (r.nextDouble() - 0.5);
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), a, b, door, door, Math.min(1, whole)), 1.5, 11);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return Battour.brick(noise, px, y, pz); }
    @Override protected BlockState paving(int px, int pz) { double one = noise.hash(px, pz, 1116); return one < 0.6 ? BRICK : one < 0.85 ? named("mud_bricks") : PACKED; }
    @Override protected BlockState band() { return TRIM; }
    @Override protected BlockState crest() { return named("mud_bricks"); }
    @Override protected Guards.Colors colors() { return Battour.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Battour.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "bakehouse", "smokehouse", "assembly" -> "kitchen"; default -> null; }; }

    /** A narrow vault, open at the end to the street under a porch, round at the back, a step up from the wet. */
    private void vault(Work w, Lot o) {
        boolean home = o.of().equals("home"), shed = o.of().equals("drying shed") || o.of().equals("boat house"), hall = o.of().equals("assembly");
        double spring = home ? 2.4 : 3.4, b = o.b(), rise = home ? b * 1.02 : b * 0.95;
        int f = o.floor() + 1, reach = (int) (1.1 * o.reach()) + 4;
        BlockState wash = home && w.r().nextInt(4) == 0 ? named(w.r().nextBoolean() ? "white_terracotta" : "light_blue_terracotta") : null;
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = o.across(cx, cz), back = Math.max(0, -u - o.a() + b) / b, wide = back >= 1 ? 0 : b * Math.sqrt(1 - back * back);
            if (u > o.a() + 2.6 || Math.abs(v) > b + 0.4 || wide <= 0) continue;
            boolean porch = u > o.a() - 1, inside = Math.abs(v) < wide - 1.05 && u < o.a() - 1.6;
            if (Math.abs(v) <= wide && u <= o.a() + 1.7) for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y < f ? wall(px, y, pz) : inside ? Math.floorMod((int) Math.floor(u), 5) == 0 ? BRICK : BOARD : porch ? BOARD : wall(px, y, pz));
            // A step to the porch, all across.
            else if (Math.abs(v) < 2 && u > o.a() + 1.7) { for (int y = Math.min(dug(px, pz), f - 1); y < f; y++) w.pile().put(px, y, pz, BRICK); continue; }
            if (Math.abs(v) > wide || u > o.a() + 1.7) continue;
            for (int h = 1; h <= spring + rise + 1; h++) {
                double arch = h <= spring ? 0 : (h - spring) / rise, edge = arch >= 1 ? 0 : wide * Math.sqrt(1 - arch * arch), deep = 1.05 + (arch > 0.75 ? 1.4 : 0);
                double worn = 0.75 * wear(px, f + h, pz) + 0.05 * h + 0.13 * Math.max(0, -u / o.a());
                boolean gone = worn > 0.36 + 0.62 * o.whole();
                BlockState state = null;
                if (porch) { if (h <= spring + 1 && Math.abs(Math.abs(v) - wide + 0.7) < 0.6 && u > o.a() + 0.7) state = LOG; else if (h == (int) spring + 2 && Math.abs(v) < wide && !gone) state = BOARD; }
                else if (Math.abs(v) <= edge) {
                    boolean front = u > o.a() - 2.05;
                    if (front && (Math.abs(v) < 1.3 && h <= 3 || shed && Math.abs(v) < wide - 1.4 && h <= spring + 1)) state = AIR;
                    else if (h <= 3 && h >= 2 && Math.abs(v) > edge - deep && Math.abs(Math.IEEEremainder(u, shed ? 2 : 4.2)) < 0.6 && u > -o.a() + b) state = AIR;
                    else if (front || Math.abs(v) > edge - deep || h > spring + rise - 1.2) state = gone ? null : front && h > spring && Math.abs(v) > edge - 1.2 ? TRIM : wash != null && h <= spring && h > 1 ? wash : Math.floorMod((int) Math.floor(u), 5) == 0 && h > spring ? named("mud_bricks") : wall(px, f + h, pz);
                    else state = AIR;
                }
                if (state != null) w.pile().put(px, f + h, pz, state);
            }
        }
        // A chimney at the back shoulder, if it stands.
        if (!shed && o.whole() > 0.3) { int[] p = spot(o, -o.a() + b + 1, (b - 0.6)); for (int y = dug(p[0], p[1]); y <= f + spring + rise + 2 + w.r().nextInt(3); y++) w.pile().put(p[0], y, p[1], wall(p[0], y, p[1])); }
        furnish(w, o, f + 1, hall);
    }

    /** A bottle of brick: kilns and smokehouses; and the pump house with its wheel. */
    private void dome(Work w, Lot o) {
        boolean pump = o.of().equals("pump house");
        double b = o.b(), high = pump ? 11 : 11 + 5 * w.r().nextDouble();
        int f = o.floor(), n = (int) b + 3;
        for (int px = (int) o.x() - n; px <= o.x() + n; px++) for (int pz = (int) o.z() - n; pz <= o.z() + n; pz++) {
            double dx = px + 0.5 - o.x(), dz = pz + 0.5 - o.z(), q = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
            for (int y = Math.min(dug(px, pz), f) - 1; y <= f + high; y++) {
                double t = Math.max(0, y - f) / high, wide = pump ? b * Math.sqrt(Math.max(0, 1 - Math.pow(t * 0.96, 3))) : b * (0.27 + 0.73 * Math.pow(Math.max(0, Math.cos(Math.min(1, t * 1.35) * Math.PI / 2)), 0.9));
                if (q > wide) continue;
                BlockState state;
                if (y <= f) state = q < b - 1 ? named("mud_bricks") : wall(px, y, pz);
                else if (q < wide - 1.15 && !(pump && t > 0.93)) state = AIR;
                else if (turned(a, o.door()) * q < 1.5 && y <= f + 3) state = AIR;
                else if (!pump && y == f + 2 && Math.abs(Math.IEEEremainder(a - o.door(), Math.PI / 3)) * q < 0.6) state = AIR;
                else if (0.7 * wear(px, y, pz) + 0.45 * t > 0.45 + 0.75 * o.whole()) continue;
                else state = Math.abs(y - f - (int) (0.55 * high)) == 0 ? TRIM : wall(px, y, pz);
                w.pile().put(px, y, pz, state);
            }
        }
        if (pump) {
            // The wheel stands out of its side, as high as the roof.
            double turn = o.door() + Math.PI / 2, cx = o.x() + (b + 1.4) * Math.cos(turn), cz = o.z() + (b + 1.4) * Math.sin(turn), wide = 7.4;
            for (double t = 0; t < 2 * Math.PI; t += 0.07) for (double q = 0; q <= wide; q += 0.5) {
                if (q < wide - 1 && q > 1.2 && Math.abs(Math.IEEEremainder(t, Math.PI / 4)) * q > 0.4) continue;
                if (t > 1 && t < 1.8 && q > 3) continue;
                int px = (int) Math.floor(cx + q * Math.cos(t) * Math.cos(o.door())), pz = (int) Math.floor(cz + q * Math.cos(t) * Math.sin(o.door())), y = (int) Math.floor(f + 5.5 + q * Math.sin(t));
                if (y > dug(px, pz)) w.pile().put(px, y, pz, q > wide - 1 || q <= 1.2 ? RUST : LOG);
            }
        }
        furnish(w, o, f + 1, false);
    }

    private void furnish(Work w, Lot o, int y, boolean hall) {
        RandomSource r = w.r();
        double a = 0.55 * o.a(), b = Math.max(0.6, o.b() - 2);
        int s = r.nextBoolean() ? 1 : -1;
        switch (o.of()) {
            case "assembly" -> {
                for (int k = -2; k <= 3; k++) for (int g = -1; g <= 1; g += 2) set(w, spot(o, k * 2, g * (b - 1)), y, k % 2 == 0 ? BOARD : named("brown_carpet"));
                set(w, spot(o, -a - 1, 0), y, named("lectern"));
                int[] p = spot(o, -a, b - 1);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, -2, 0), y, 1, 1, new int[]{0, 0, 1, 0});
                keepers(w.pile(), spot(o, 5, 0), y, 3, 1, new int[]{3, 1, 0, 0});
            }
            case "pump house" -> { for (int k = 0; k < 5; k++) set(w, spot(o, 2 * Math.cos(k * 1.26), 2 * Math.sin(k * 1.26)), y, k % 2 == 0 ? RUST : Blocks.CAULDRON.defaultBlockState()); full(w, spot(o, -4, 2), y); keepers(w.pile(), spot(o, 0, 0), y, 3, 1, new int[]{3, 1, 0, 0}); }
            case "kiln" -> { for (int k = 0; k < 14; k++) { int[] p = spot(o, (r.nextDouble() - 0.7) * o.a(), (r.nextDouble() - 0.5) * 1.4 * o.b()); for (int h = 0; h < 1 + r.nextInt(3); h++) set(w, p, y + h, r.nextInt(5) == 0 ? CLAY : BRICK); } set(w, spot(o, -1, 0), y, named("blast_furnace")); if (r.nextBoolean()) full(w, spot(o, 1, b * 0.8), y); }
            case "drying shed" -> { for (double k = -a - 1; k <= a; k += 2) for (int g = -1; g <= 1; g += 2) for (int h = 0; h < 1 + r.nextInt(3); h++) set(w, spot(o, k, g * b), y + h, r.nextInt(3) == 0 ? CLAY : named("mud_bricks")); full(w, spot(o, -a - 1, 0), y); }
            case "smokehouse" -> { set(w, spot(o, 0, 0), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)); set(w, spot(o, -2, 1), y, named("smoker")); full(w, spot(o, -1, -2), y); }
            case "sand store" -> { for (double k = -a - 1; k <= a; k += 1.5) for (int g = -1; g <= 1; g += 2) for (int h = 0; h < 1 + r.nextInt(3); h++) set(w, spot(o, k, g * b), y + h, r.nextInt(4) == 0 ? named("white_wool") : SAND); full(w, spot(o, -a, 0), y); }
            case "granary" -> { for (double k = -a - 1; k <= a; k += 1.4) for (int h = 0; h < 1 + r.nextInt(2); h++) set(w, spot(o, k, s * b), y + h, HAY); full(w, spot(o, 0, -s * b), y); full(w, spot(o, -a, -s * b), y); }
            case "boat house" -> { for (int k = -4; k <= 4; k++) { double rib = 1.6 * Math.cos(k * 0.34); for (int g = -1; g <= 1; g += 2) set(w, spot(o, k, g * rib), y, BOARD); } full(w, spot(o, a, s * b), y); }
            case "bakehouse" -> { for (int k = -2; k <= 1; k++) set(w, spot(o, k * 1.6, s * b), y, k % 2 == 0 ? named("furnace") : BARREL); set(w, spot(o, a, -s * b), y, HAY); full(w, spot(o, -a, -s * b), y); }
            default -> {
                set(w, spot(o, -a, s * b), y, named(r.nextBoolean() ? "brown_carpet" : "light_blue_carpet"));
                set(w, spot(o, -a - 1, s * b), y, HAY);
                if (r.nextInt(3) > 0) set(w, spot(o, 0, s * b), y, r.nextInt(3) == 0 ? named("crafting_table") : BARREL);
                if (r.nextInt(4) == 0) set(w, spot(o, a, -s * b), y, r.nextBoolean() ? CLAY : BRICK);
                if (r.nextInt(16) == 0) full(w, spot(o, -a, -s * b), y);
            }
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    // Strips ------------------------------------------------------------------------------------

    private int bed(double cx, double cz) {
        double past = behind(LINES.length - 1, cx, cz);
        if (past < 48 && !(behind(0, cx, cz) < -15 && from(cx, cz) > 108 || past < -14 && behind(1, cx, cz) > 46 || behind(1, cx, cz) < -13 && behind(0, cx, cz) > 46)) return -1;
        if (in(cx, cz) < 12 || way(cx, cz) < 2.5 || from(cx, cz) < 104) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < 3) return -1;
        double k = (v(cx, cz) + 3 * Math.sin(u(cx, cz) / 40)) / STRIP;
        return Math.abs(k - Math.rint(k)) > 0.43 ? -1 : 500 + (int) Math.rint(k);
    }
    /** Sand the river carried through a break, thinning as it goes. */
    private double sand(double cx, double cz) {
        double most = 0;
        for (int k = 0; k < LINES.length; k++) {
            double d = behind(k, cx, cz), v = Math.abs(v(cx, cz) - broke[k][0]);
            if (d > -14 && d < 60) most = Math.max(most, 1.25 - d / 52 - v / (broke[k][1] + 0.75 * Math.max(0, d)));
        }
        return most;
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
            double one = noise.hash(px, pz, 1117);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.3 && on == null) w.pile().put(px, dug(px, pz) + 1, pz, named("short_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed * 7, CROPS.length)]);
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
        double road = past > -20 && turned(a, way) < 1 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 1118)) / 9, (past - 30) / 16) : 1;
        return Math.clamp(Math.min(road, super.trees(px, pz)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 1119) + 0.45 * noise.hash(px, pz, 1120);
        if (wet(cx, cz) || in < -8 && w >= 0) return null;
        if (w < 0) return mix < 0.55 ? BRICK : mix < 0.7 ? named("mud_bricks") : mix < 0.85 ? PACKED : GRAVEL;
        BlockState own = bend.cover(px, pz);
        if (own != null) return own;
        double sand = sand(cx, cz);
        if (sand > 0 && mix < 0.35 + 0.5 * sand) return noise.hash(px, pz, 1121) < 0.75 ? SAND : GRAVEL;
        if (bed(cx, cz) >= 0) return mix < 0.64 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return w < 2.5 && mix < 0.45 ? DIRT : mix < 0.12 ? PACKED : null;
    }
}
