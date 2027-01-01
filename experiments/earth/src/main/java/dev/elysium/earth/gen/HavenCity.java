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
 * The city about {@link Boukane}: two arms of wall that close on the harbor's mouth. Whoever could lived over the water, on piers, a step from
 * a boat; behind them two streets with everything a raid needs before and after; and the fields at the back, along the wall, out of sight of
 * the ships. No two houses had the same door: they were all somebody else's.
 */
final class HavenCity extends City {
    private static final BlockState POST = named("stripped_jungle_log"), LOG = named("jungle_log"), BOARD = named("jungle_planks"), SAND = named("sand"), LAMP = Blocks.LANTERN.defaultBlockState(), LEAF = Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
    private static final BlockState[] THATCH = {named("packed_mud"), named("jungle_planks"), named("jungle_planks"), named("stripped_jungle_log"), named("muddy_mangrove_roots")}, FLOOR = {named("jungle_planks"), named("jungle_planks"), named("spruce_planks")};
    private static final String[] CROPS = {"wheat", "potatoes", "carrots", "potatoes"}, CLOTH = {"light_blue_wool", "white_wool", "red_wool", "yellow_wool", "green_wool", "purple_wool"};
    private static final double[] RINGS = {142, 178, 216};

    private final Boukane harbor;
    private final DoubleBinaryOperator wet;
    private final double up, way;
    private final List<double[]> posts = new ArrayList<>();

    HavenCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, DoubleBinaryOperator water) {
        super(x, z, seed, gloom, noise, decay, land);
        wet = remembered(x, z, WIDE + 20, water);
        RandomSource r = RandomSource.create(seed ^ 0x484156454EL);
        double kindest = -1e9, best = 0;
        for (int k = 0; k < 72; k++) {
            double a = k * Math.PI / 36, good = 0;
            for (double d = 80; d <= 320; d += 10) for (int s = -1; s <= 1; s++) { double[] p = at(a + Math.PI + 0.12 * s, d); good += wet(p[0], p[1]) ? 1.5 - d / 320 : 0; }
            if (good > kindest) { kindest = good; best = a; }
        }
        up = best;
        harbor = new Boukane(x, z, seed, gloom, noise, decay, land, wet, up);
        heart = harbor;
        kingdom = Boukane.WHOSE;
        stone = harbor.stone;
        double wide = 292 + 26 * r.nextDouble(), skew = r.nextDouble() - 0.5;
        reachOut(138, a -> { double off = Math.IEEEremainder(a - up, 2 * Math.PI), most = wide - 34 * Math.pow(Math.abs(off) / Math.PI, 2) * 2 + 22 * skew * Math.sin(off), d = 138; while (d < most && !wet(at(a, d)[0], at(a, d)[1]) && !wet(at(a, d + 12)[0], at(a, d + 12)[1])) d += 2; return d; });
        double easy = 1e9, road = up;
        for (int k = -9; k <= 9; k++) {
            double a = up + k * 0.12, worst = 2 * r.nextDouble();
            if (rim(a) < 200) continue;
            for (double d = 130; d < rim(a) + 16; d += 6) { double[] p = at(a, d), q = at(a, d + 6); worst = Math.max(worst, Math.abs(eased().applyAsDouble(p[0], p[1]) - eased().applyAsDouble(q[0], q[1]))); }
            if (worst < easy) { easy = worst; road = a; }
        }
        way = road;
        streets();
        walls(r);
        piers(r);
        plots(r);
        fields();
        palms(r);
    }

    // The plan ----------------------------------------------------------------------------------

    private boolean wet(double px, double pz) { return wet.applyAsDouble(px, pz) > -1000; }
    private double from(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }
    private double bearing(double px, double pz) { return Math.atan2(pz - z - 0.5, px - x - 0.5); }
    private double bow(int i, double a) { return RINGS[i] + 2.4 * Math.sin(4 * a + i) + 1.2 * Math.sin(9 * a); }
    @Override protected double steepest() { return 5; }
    @Override protected double uneven() { return 3.6; }
    @Override protected java.util.function.IntBinaryOperator flooded() { return harbor::sea; }
    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (wet(cx, cz)) return natural;
        // By the water the harbor's own word goes, also beyond the wall.
        return harbor.canal(cx, cz) || from(cx, cz) < Boukane.POOL + 9 || harbor.ground(px, pz, 999) == harbor.floor ? harbor.ground(px, pz, natural) : super.ground(px, pz, natural);
    }
    private boolean canalside(double px, double pz, double room) { return harbor.u(px, pz) < 0 && Math.abs(harbor.v(px, pz)) < Boukane.CANAL + room; }
    /** By the feet of the horns nothing else stands. */
    private boolean horns(double px, double pz) { return harbor.u(px, pz) < -78 && Math.abs(harbor.v(px, pz)) < 74 && from(px, pz) < 156; }

    private void lane(double half, double[] p, double[] q) { if (in(p[0], p[1]) > 9 && in(q[0], q[1]) > 9 && !wet(p[0], p[1]) && !wet(q[0], q[1]) && !canalside(p[0], p[1], 5) && !canalside(q[0], q[1], 5)) street(half, p, q); }
    private void streets() {
        street(2.4, at(way, rim(way) + 15), at(way, rim(way) - 14));
        for (double d = rim(way) - 14; d > 126; d -= 6) lane(2.4, at(way, d), at(way, Math.max(126, d - 6)));
        // Along the beach, from one horn round to the other.
        for (double a = 0; a < 2 * Math.PI; a += 0.03) street(1.6, at(a, 127), at(a + 0.03, 127));
        for (int i = 0; i < RINGS.length; i++) for (double a = 0; a < 2 * Math.PI; a += 0.03) lane(i == 1 ? 2.1 : 1.6, at(a, bow(i, a)), at(a + 0.03, bow(i, a + 0.03)));
        for (int k = -5; k <= 5; k++) { double a = up + 0.5 * k + 0.2; if (turned(a, way) > 0.12) for (double d = 126; d < 258; d += 6) lane(1.5, at(a + 0.05 * Math.sin(d / 25 + k), d), at(a + 0.05 * Math.sin((d + 6) / 25 + k), d + 6)); }
    }
    @Override protected boolean open(double px, double pz) { return from(px, pz) > 131 && !canalside(px, pz, 5) && !horns(px, pz); }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        // One great one where each arm comes to the water, and more along the back.
        List<Double> stands = new ArrayList<>();
        for (int s = -1; s <= 1; s += 2) for (double o = 2.7; o > 1; o -= 0.04) { double a = up + s * o; if (rim(a) > 172) { stands.add(a); break; } }
        int great = stands.size();
        for (double o : new double[]{0, 0.55, -0.55, 1.1, -1.1}) if (turned(up + o, way) > 0.2 && stands.stream().allMatch(a -> turned(a, up + o) > 0.3)) stands.add(up + o);
        for (int k = 0; k < stands.size(); k++) {
            double a = stands.get(k), wide = (k < great ? 11 : 8.8) + 1.4 * r.nextDouble(), whole = 0.35 + 0.65 * r.nextDouble(), d = rim(a) - 4;
            double[] p = at(a, d);
            if (wet(p[0], p[1]) || rim(a) < 170) continue;
            int foot = Math.max(harbor.sea + 2, floor(p[0], p[1])), high = Math.min((k < great ? 20 : 14) + r.nextInt(5), (int) (3.5 * (wide - 3.6)));
            posts.add(new double[]{p[0], p[1], wide, foot, a});
            boolean first = k < great;
            part("fort", p[0], p[1], wide + 12, foot + high + 24, w -> { drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, whole); tusks(w.pile(), p[0], p[1], foot, wide, first ? 20 : 13, first ? 7 : 5, a); });
            marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        double[] g = at(way, rim(way)), in = at(way, rim(way) - 8);
        part("gate", g[0], g[1], 17, floor(g[0], g[1]) + 28, this::gate);
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], b = a + Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI);
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = {(p[0] + q[0]) / 2, (p[1] + q[1]) / 2};
            if (horns(m[0], m[1]) && horns(p[0], p[1]) && horns(q[0], q[1])) continue;
            double half = Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 4;
            part("wall", m[0], m[1], half + 2, Math.max(harbor.sea, (int) Math.max(floor(m[0], m[1]), Math.max(floor(p[0], p[1]), floor(q[0], q[1])))) + 20, w -> rampart(w.pile(), m, half));
        }
    }
    /** Coral stone and bone, waved like a reef, thicker at the foot; spars from their prizes stand along it. */
    private void rampart(Masonry pile, double[] m, double half) {
        for (int px = (int) (m[0] - half); px <= m[0] + half; px++) for (int pz = (int) (m[1] - half); pz <= m[1] + half; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz) + 1.6 * noise.at(cx, cz, 12, 1300);
            if (Math.hypot(cx - m[0], cz - m[1]) > half || in < -3.2 || in > 2.6 || way(cx, cz) < 1 || wet(cx, cz) || canalside(cx, cz, 2) || horns(cx, cz) || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            double left = noise.even(cx, cz, 22, 1301), high = 7 + 4 * noise.even(cx, cz, 8, 1302), stands = left < 0.3 ? high * (0.1 + 2.3 * left) : high;
            int foot = dug(px, pz), level = floor(cx, cz);
            for (int y = Math.min(foot, level) - 2; y <= level + stands; y++) { double h = Math.max(0, y - level); if (Math.abs(in + 0.3) < 2.8 - 0.16 * h) pile.put(px, y, pz, wall(px, y, pz)); }
            if (Math.abs(in + 0.3) < 0.7 && left > 0.36 && noise.hash(px, pz, 1303) < 0.07) for (int k = 1; k <= 4 + (int) (5 * noise.hash(px, pz, 1304)); k++) pile.put(px, level + (int) stands + k, pz, LOG);
        }
    }
    /** Small horns about a fort's foot, bent outward over whoever comes. */
    private void tusks(Masonry pile, double cx, double cz, int foot, double wide, double tall, int many, double from) {
        for (int k = 0; k < many; k++) {
            double a = from + (k - (many - 1) / 2.0) * 0.5;
            double[] last = null;
            for (int s = 0; s <= 14; s++) {
                double t = s / 14.0, q = wide + 1 + 0.36 * tall * (1 - Math.cos(1.7 * t));
                double[] p = {cx + q * Math.cos(a), foot - 2 + tall * Math.sin(1.6 * t), cz + q * Math.sin(a)};
                if (last != null) Kigume.tube(pile, last, p, 2 * Math.pow(1 - t, 0.7) + 0.7, wall((int) p[0], (int) p[1] + s, (int) p[2]), false);
                last = p;
            }
        }
    }
    /** Two of them, crossed over the road. */
    private void gate(Work w) {
        double[] m = at(way, rim(way));
        double c = Math.cos(way), s = Math.sin(way);
        int foot = floor(m[0], m[1]);
        for (int g = -1; g <= 1; g += 2) {
            double end = g > 0 ? 1 : 0.6 + 0.4 * w.r().nextDouble();
            double[] last = null;
            for (int k = 0; k <= 30 * end; k++) {
                double t = k / 30.0, v = g * (8 - 11 * (1 - Math.cos(1.7 * t)) / 1.13), u = 1.6 * g * t;
                double[] p = {m[0] + u * c - v * s, foot - 2 + 21 * Math.sin(1.65 * t), m[1] + u * s + v * c};
                if (last != null) Kigume.tube(w.pile(), last, p, 3.4 * Math.pow(1 - t, 0.7) + 0.8, wall((int) p[0], (int) p[1] + k, (int) p[2]), false);
                last = p;
            }
            int px = (int) Math.floor(m[0] - 8 * c - 5 * g * s), pz = (int) Math.floor(m[1] - 8 * s + 5 * g * c);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 5, colors(), facing(way));
        }
        double[] p = at(way, rim(way) - 13);
        int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), at, dug(at[0], at[1]) + 1, 4, 2, new int[]{3, 1, 1, 0});
    }

    // Over the water ----------------------------------------------------------------------------

    private void piers(RandomSource r) {
        int deck = harbor.sea + 2;
        for (double o = -2.05; o <= 2.06; o += 0.19) {
            double a = up + o + 0.03 * r.nextGaussian();
            // The harbor's own great pier is in the middle.
            if (Math.abs(o) < 0.15) continue;
            double end = 78 + 16 * r.nextDouble(), left = 0.45 + 0.5 * r.nextDouble();
            double[] m = at(a, (end + 121) / 2);
            part("pier", m[0], m[1], (121 - end) / 2 + 5, deck + 8, w -> pier(w, a, end, deck, left));
            for (double d = end + 5; d < 112; d += 11.5) for (int s = -1; s <= 1; s += 2) {
                if (r.nextInt(5) == 0 || d < 88 && s > 0) continue;
                double b = 3.5 + 0.5 * r.nextDouble(), half = 4 + 0.7 * r.nextDouble(), off = 1.7 + b;
                Lot lot = new Lot("home", x + 0.5 + d * Math.cos(a) - s * off * Math.sin(a), z + 0.5 + d * Math.sin(a) + s * off * Math.cos(a), deck, half, b, a, a - s * Math.PI / 2, Math.clamp(0.1 + 0.95 * r.nextDouble(), 0, 1));
                if (!harbor.pool(lot.x(), lot.z()) || off + b > 0.19 * d / 2 + 1.4) continue;
                part("stilt house", lot.x(), lot.z(), half + 5, deck + 14, w -> { stilts(w, lot); hut(w, lot); });
                if (lot.whole() > 0.45) marks.putIfAbsent("stilt house", new int[]{(int) Math.floor(lot.x()), deck + 1, (int) Math.floor(lot.z())});
            }
        }
    }
    private void pier(Work w, double a, double end, int deck, double left) {
        for (double d = end; d <= 122; d += 0.5) for (double v = -1.8; v <= 1.8; v += 0.5) {
            int px = (int) Math.floor(x + 0.5 + d * Math.cos(a) - v * Math.sin(a)), pz = (int) Math.floor(z + 0.5 + d * Math.sin(a) + v * Math.cos(a)), g = dug(px, pz);
            if (g >= deck) continue;
            if (Math.abs(v) > 1.4 && Math.floorMod((int) d, 7) == 0) for (int y = Math.min(g, harbor.sea) - 1; y <= deck + (Math.floorMod((int) d, 14) == 0 ? 2 : 0); y++) w.pile().put(px, y, pz, POST);
            else if (w.pile().get(px, deck, pz) == null && (Math.abs(v) < 1.1 || noise.even(px, pz, 3, 1305) < left)) w.pile().put(px, deck, pz, BOARD);
        }
    }
    private void stilts(Work w, Lot o) {
        int n = (int) o.a() + 2;
        for (int px = (int) o.x() - n; px <= o.x() + n; px++) for (int pz = (int) o.z() - n; pz <= o.z() + n; pz++) {
            double u = o.along(px + 0.5, pz + 0.5), v = o.across(px + 0.5, pz + 0.5);
            if (Math.abs(Math.abs(u) - 0.62 * o.a()) < 0.55 && Math.abs(Math.abs(v) - 0.62 * o.b()) < 0.55) for (int y = Math.min(dug(px, pz), harbor.sea) - 1; y < o.floor(); y++) w.pile().put(px, y, pz, LOG);
        }
    }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"captains' hall", "trophy house", "rum house", "rum house", "powder house", "shipwright", "shipwright", "sail loft", "sail loft", "smokehouse", "smokehouse", "smokehouse", "cooper", "smithy", "granary", "granary", "tavern", "tavern"};
        for (String of : works) for (int n = 0; n < 400; n++) {
            boolean hall = of.equals("captains' hall") || of.equals("trophy house"), round = of.equals("smokehouse") || of.equals("powder house");
            double b = hall ? 7.4 : round ? 4.8 + 0.6 * r.nextDouble() : 5.4 + 0.6 * r.nextDouble(), a = hall ? 12 + r.nextDouble() : round ? b : 8.4 + 1.6 * r.nextDouble();
            // What ships need lies nearest to them.
            int ring = of.equals("shipwright") || of.equals("sail loft") || hall ? 0 : r.nextInt(3);
            if (beside(r, ring, up + 4.6 * (r.nextDouble() - 0.5), of, a, b, 0.55 + 0.45 * r.nextDouble())) break;
        }
        for (int n = 0; n < 5200; n++) beside(r, r.nextInt(3), up + 5.2 * (r.nextDouble() - 0.5), "home", 4.6 + 1.5 * r.nextDouble(), 3.7 + 0.7 * r.nextDouble(), r.nextDouble());
        for (Lot o : lots) {
            part(o.of(), o.x(), o.z(), 1.2 * o.reach() + 5, o.floor() + 20, w -> hut(w, o));
            if (!o.of().equals("home")) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())});
        }
        lots.stream().filter(o -> o.of().equals("home") && o.whole() > 0.35).limit(4).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        patrols(r, 128, 120);
    }
    private boolean beside(RandomSource r, int i, double a, String of, double half, double b, double left) {
        int out = r.nextBoolean() ? 1 : -1;
        double[] p = at(a, bow(i, a) + out * (b + 3 + 1.4 * r.nextDouble()));
        if (wet(p[0], p[1]) || floor(p[0], p[1]) < harbor.sea + 2) return false;
        for (double[] o : posts) if (Math.hypot(p[0] - o[0], p[1] - o[1]) < o[2] + half + 8) return false;
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), half, b, a + Math.PI / 2 + 0.3 * (r.nextDouble() - 0.5), out > 0 ? a + Math.PI : a, Math.min(1, left)), 1.3, 8);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return Boukane.masonry(noise, px, y, pz); }
    @Override protected BlockState paving(int px, int pz) { double one = noise.hash(px, pz, 1306); return one < 0.5 ? named("smooth_sandstone") : one < 0.8 ? named("calcite") : SAND; }
    @Override protected BlockState band() { return named("cut_sandstone"); }
    @Override protected BlockState crest() { return named("smooth_quartz"); }
    @Override protected Guards.Colors colors() { return Boukane.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Boukane.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "tavern", "smokehouse", "captains' hall" -> "kitchen"; default -> null; }; }

    /** White walls in the round, or boards over the water, and a wide hat of thatch that comes down past them, with one end cocked up. */
    private void hut(Work w, Lot o) {
        RandomSource r = w.r();
        boolean home = o.of().equals("home"), over = o.floor() == harbor.sea + 2 && from(o.x(), o.z()) < Boukane.POOL, tall = o.b() > 7;
        double a = o.a(), b = o.b(), rise = home ? 1.35 * b : 1.2 * b, cock = r.nextBoolean() ? 1 : -1, brim = 1.38;
        BlockState cloth = named(CLOTH[r.nextInt(3) > 0 ? 0 : r.nextInt(CLOTH.length)]);
        int f = o.floor(), eave = home ? 3 : tall ? 6 : 4, n = (int) (1.4 * a) + 3;
        for (int px = (int) o.x() - n; px <= o.x() + n; px++) for (int pz = (int) o.z() - n; pz <= o.z() + n; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = o.across(cx, cz), k = Math.pow(Math.pow(Math.abs(u) / a, 2.5) + Math.pow(Math.abs(v) / b, 2.5), 1 / 2.5), out = (k - 1) * b, to = Math.cos(o.turn() + Math.PI / 2 - o.door()) * v;
            if (k > brim) continue;
            if (k <= 1) for (int y = over ? f : Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && (over || out < -1.05) ? FLOOR[(int) (noise.hash(px, pz, 1307) * 3)] : wall(px, y, pz));
            double lift = 1.8 * Math.max(0, cock * u / a - 0.5);
            for (int h = 1; h <= eave + rise + 3; h++) {
                double worn = 0.8 * wear(px, f + h, pz) + 0.04 * h, t = (h - eave - lift) / rise, side = brim * Math.pow(Math.max(0, 1 - t), 1.25);
                boolean gone = worn > 0.38 + 0.6 * o.whole();
                BlockState state = null;
                if (h <= eave + lift && k <= 1) {
                    boolean door = to > 0 && Math.abs(u) < 1.2 && h <= 3, window = h == 2 && Math.abs(Math.abs(u) - 0.6 * a) < 0.6;
                    state = out < -1.05 || door || window ? AIR : gone ? null : over ? Math.floorMod(px + pz, 4) == 0 ? POST : BOARD : h == eave ? band() : wall(px, f + h, pz);
                } else if (t > -0.12 && k < side) state = k > side - 0.36 || t > 0.82 ? gone ? null : THATCH[(int) (noise.hash(px, pz + h, 1308) * 5)] : AIR;
                if (state != null) w.pile().put(px, f + h, pz, state);
            }
            // A cloth over the door.
            if (to > 0 && Math.abs(u) < 1.8 && out > 0.1 && out < 1.4 && o.whole() > 0.4) w.pile().put(px, f + 4, pz, cloth);
        }
        furnish(w, o, 0.52 * b, cloth);
    }
    private void furnish(Work w, Lot o, double deep, BlockState cloth) {
        RandomSource r = w.r();
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, b = deep * back, a = 0.52 * o.a();
        switch (o.of()) {
            case "captains' hall" -> {
                for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.8, b), y, k == 0 ? named("lectern") : named(CLOTH[Math.floorMod(k, CLOTH.length)]));
                int[] p = spot(o, a + 1.4, b * 0.4);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, 2, 0), y, 1, 1, new int[]{0, 0, 1, 0});
                keepers(w.pile(), spot(o, -4, 0), y, 3, 1, new int[]{3, 1, 0, 0});
            }
            case "trophy house" -> { String[] stolen = {"lodestone", "bell", "anvil", "jukebox", "enchanting_table", "brewing_stand", "loom"}; for (int k = 0; k < 7; k++) set(w, spot(o, (k - 3) * 2, b), y, named(stolen[k].equals("lodestone") || stolen[k].equals("enchanting_table") ? "gold_block" : stolen[k])); full(w, spot(o, a, 0), y); keepers(w.pile(), spot(o, -3, 0), y, 3, 1, new int[]{2, 1, 0, 0}); }
            case "rum house", "cooper" -> { for (int k = -3; k <= 3; k++) for (int h = 0; h < 1 + r.nextInt(2); h++) set(w, spot(o, k * 1.4, b), y + h, k == 0 ? Blocks.CAULDRON.defaultBlockState() : BARREL); full(w, spot(o, a, 0), y); }
            case "powder house" -> { for (int k = -1; k <= 1; k++) set(w, spot(o, k * 1.4, b), y, named("gravel")); set(w, spot(o, 0, 0), y, named("coal_block")); full(w, spot(o, 2, 0), y); }
            case "shipwright" -> { for (int k = -4; k <= 4; k++) set(w, spot(o, k * 1.3, b), y, k % 3 == 0 ? named("crafting_table") : named("stripped_jungle_log")); set(w, spot(o, a, 0), y, named("grindstone")); full(w, spot(o, -a, 0), y); }
            case "sail loft" -> { for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.5, b), y, k % 3 == 0 ? named("loom") : r.nextBoolean() ? named("white_wool") : cloth); full(w, spot(o, a, 0), y); }
            case "smokehouse" -> { set(w, spot(o, 0, 0), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)); set(w, spot(o, 0, b), y, named("smoker")); full(w, spot(o, 2, b * 0.6), y); }
            case "smithy" -> { set(w, spot(o, 0, b), y, named("blast_furnace")); set(w, spot(o, 1.6, b), y, named("anvil")); set(w, spot(o, -1.6, b), y, named("grindstone")); full(w, spot(o, a, 0), y); }
            case "granary" -> { for (int k = -3; k <= 3; k++) for (int h = 0; h < 1 + r.nextInt(3); h++) set(w, spot(o, k * 1.4, b), y + h, Blocks.HAY_BLOCK.defaultBlockState()); full(w, spot(o, a, 0), y); }
            case "tavern" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.8, b), y, k % 2 == 0 ? BARREL : named("stripped_jungle_log")); set(w, spot(o, a, 0), y, named("jukebox")); full(w, spot(o, -a, 0), y); }
            default -> {
                set(w, spot(o, -a, b), y, cloth);
                if (r.nextInt(3) > 0) set(w, spot(o, a, b), y, r.nextInt(3) == 0 ? named("crafting_table") : BARREL);
                if (r.nextInt(4) == 0) set(w, spot(o, 0, b), y, named("smoker"));
                if (r.nextInt(14) == 0) full(w, spot(o, a, -b * 0.5), y);
            }
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    // Ground ------------------------------------------------------------------------------------

    private boolean blocked(double px, double pz, double room) { for (Lot o : lotsBy((int) Math.floor(px), (int) Math.floor(pz))) if (o.outside(px, pz) < room) return true; return false; }
    private int bed(double cx, double cz) {
        double in = in(cx, cz), d = from(cx, cz);
        if (d < 190 || in < 5.5 || in > 74 || way(cx, cz) < 3 || wet(cx, cz) || canalside(cx, cz, 8) || blocked(cx, cz, 2.5)) return -1;
        for (double[] o : posts) if (Math.hypot(cx - o[0], cz - o[1]) < o[2] + 6) return -1;
        double k = (in + 2.4 * noise.at(cx, cz, 26, 1309)) / 7;
        return Math.abs(k - Math.rint(k)) > 0.4 ? -1 : 40 + (int) Math.rint(k);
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
            double one = noise.hash(px, pz, 1310);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.3 && on == null) w.pile().put(px, dug(px, pz) + 1, pz, named("short_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed, CROPS.length)]).setValue(BlockStateProperties.AGE_7, Math.min(7, (int) (3 + 6 * one)));
            w.pile().put(px, dug(px, pz) + 1, pz, crop);
        }
    }
    /** Palms along the beach and between the houses. */
    private void palms(RandomSource r) {
        List<double[]> all = new ArrayList<>();
        for (int n = 0; n < 1500 && all.size() < 90; n++) {
            double[] p = at(r.nextDouble() * 2 * Math.PI, r.nextInt(3) == 0 ? 121 + 3 * r.nextDouble() : 131 + 130 * r.nextDouble());
            if (wet(p[0], p[1]) || in(p[0], p[1]) < 7 || way(p[0], p[1]) < 1.2 || horns(p[0], p[1]) || canalside(p[0], p[1], 3) || blocked(p[0], p[1], 1.6) || bed(p[0], p[1]) >= 0 || all.stream().anyMatch(q -> Math.hypot(q[0] - p[0], q[1] - p[1]) < 9)) continue;
            all.add(p);
            int tall = 7 + r.nextInt(7);
            double lean = r.nextDouble() * 6.28, by = 1 + 2.5 * r.nextDouble();
            part("palm", p[0], p[1], 9, Math.max(harbor.sea + 3, floor(p[0], p[1])) + tall + 5, w -> palm(w, p, tall, lean, by));
        }
    }
    private void palm(Work w, double[] p, int tall, double lean, double by) {
        int g = dug((int) Math.floor(p[0]), (int) Math.floor(p[1]));
        double tx = 0, tz = 0;
        for (int h = 0; h <= tall; h++) {
            double t = (double) h / tall;
            tx = p[0] + by * t * t * Math.cos(lean);
            tz = p[1] + by * t * t * Math.sin(lean);
            w.pile().put((int) Math.floor(tx), g + h, (int) Math.floor(tz), LOG);
        }
        for (int k = 0; k < 8; k++) for (double d = 0; d < 5.2; d += 0.5) {
            double a = k * 0.785 + lean;
            int px = (int) Math.floor(tx + d * Math.cos(a)), pz = (int) Math.floor(tz + d * Math.sin(a)), y = g + tall + 1 - (int) Math.floor(0.12 * (d - 1.4) * (d - 1.4) * d * 0.45);
            if (w.pile().get(px, y, pz) == null) w.pile().put(px, y, pz, LEAF);
        }
    }
    @Override protected double dig(double px, double pz, double height) {
        for (double[] o : posts) { double q = Math.hypot(px - o[0], pz - o[1]) - o[2]; if (q < 12) { double t = Math.clamp((q - 4) / 8, 0, 1); height = o[3] * (1 - t) + height * t; } }
        return height;
    }
    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, a = bearing(cx, cz), q = from(cx, cz), off = turned(a, way) * q, past = q - rim(way);
        double road = past > -20 && turned(a, way) < 1 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 1311)) / 9, (past - 30) / 16) : 1;
        return Math.clamp(Math.min(road, in(cx, cz) > -4 || canalside(cx, cz, 6) && q < harbor.mouth + 9 ? 0 : Math.min(1, (-in(cx, cz) - 5) / 10)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 1312) + 0.45 * noise.hash(px, pz, 1313);
        if (wet(cx, cz)) return null;
        if (harbor.pool(cx, cz)) return harbor.cover(px, pz);
        if (in < -8 && w >= 0) return harbor.cover(px, pz);
        if (w < 0) return mix < 0.4 ? SAND : mix < 0.56 ? named("smooth_sandstone") : mix < 0.76 ? named("packed_mud") : DIRT;
        BlockState own = harbor.cover(px, pz);
        if (own != null) return own;
        if (bed(cx, cz) >= 0) return mix < 0.62 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return w < 2.5 && mix < 0.45 ? SAND : mix < 0.14 ? SAND : mix < 0.2 ? DIRT : null;
    }
}
