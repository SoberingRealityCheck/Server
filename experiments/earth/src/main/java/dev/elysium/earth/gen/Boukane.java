package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The capital of those who lived off everybody else's: a round harbor cut back from the shore, and over its mouth two horns of white stone
 * that ships came in between. One has snapped, and its tip lies across the shallows. The whole fleet burned at its moorings, and nobody has moved it.
 * A crane of the old ports was the first gatepost.
 *
 * <p>The seed draws which horn still stands, the ships and how far each burned, and the small horns that hold the shore.
 */
final class Boukane extends Ruin {
    static final int WIDE = 150, POOL = 116;
    static final double CANAL = 17;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final double BASE = 118, SPREAD = 43, REACH = 45;
    private static final BlockState AIR = Masonry.AIR, WATER = Blocks.WATER.defaultBlockState(), SAND = named("sand"), PLANK = named("jungle_planks"), POST = named("stripped_jungle_log"), CHAR = Blocks.COAL_BLOCK.defaultBlockState(), DARK = named("dark_oak_planks"), SPAR = named("dark_oak_log"),
            SAIL = named("white_wool"), DYED = named("light_blue_wool"), EMBER = named("ochre_froglight");
    private static final BlockState[] BONE = {named("calcite"), named("quartz_bricks"), named("calcite"), named("smooth_quartz"), named("quartz_bricks"), named("calcite"), named("bone_block")}, RUST = {named("waxed_exposed_copper"), named("terracotta"), named("red_terracotta")};
    static final Kingdom WHOSE = Kingdom.named("boukane");

    /** @param turn the way its bow points  @param list how far it leans  @param burnt how much of it the fire had */
    private record Ship(double u, double v, double turn, double half, double beam, double list, double burnt, double keel) {}

    /** The way from the sea. */
    final double up;
    final int floor, sea;
    /** How far the channel runs before it is sea. */
    final double mouth;
    private final int stands;
    private final double high;
    private final List<Ship> ships = new ArrayList<>();
    private final DoubleBinaryOperator wet;

    /** @param wet how high the sea stands at a place, or less than -1000 where it is dry */
    Boukane(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, DoubleBinaryOperator wet, double up) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.up = up;
        this.wet = wet;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x424F554B414E45L);
        double reach = 190;
        int level = base - 5;
        for (double d = 60; d < 190; d += 2) { double[] p = at(-d, 0); if (wet(p[0], p[1])) { reach = d; level = (int) Math.round(wet.applyAsDouble(p[0], p[1])); break; } }
        mouth = reach;
        sea = level;
        floor = sea + 3;
        stands = r.nextBoolean() ? 1 : -1;
        high = 76 + 12 * r.nextDouble();
        double turn = 0.5 * r.nextGaussian();
        ships.add(new Ship(2, -4 * stands, turn, 31, 9.5, 0.12 + 0.08 * r.nextDouble(), 0.62, sea - 6));
        double[][] berth = {{-38, 44}, {44, 40}, {-30, -52}, {40, -48}};
        for (double[] b : berth) if (r.nextInt(8) > 0) ships.add(new Ship(b[0] + 5 * r.nextGaussian(), b[1] + 4 * r.nextGaussian(), r.nextDouble() * 6.28, 19 + 6 * r.nextDouble(), 7 + 1.2 * r.nextDouble(), 0.7 * (r.nextDouble() - 0.5) * 2, 0.35 + 0.6 * r.nextDouble(), sea - 6 - 3 * r.nextDouble()));
    }

    // Shape --------------------------------------------------------------------------------------

    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(up) - v * Math.sin(up), z + 0.5 + u * Math.sin(up) + v * Math.cos(up)}; }
    double u(double cx, double cz) { return (cx - x - 0.5) * Math.cos(up) + (cz - z - 0.5) * Math.sin(up); }
    double v(double cx, double cz) { return -(cx - x - 0.5) * Math.sin(up) + (cz - z - 0.5) * Math.cos(up); }
    private int[] spot(double u, double v) { double[] p = at(u, v); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    static BlockState masonry(Noise noise, int px, int y, int pz) { return BONE[(int) (noise.hash(px * 7L + y, pz * 5L - y, 1280) * BONE.length)]; }
    private boolean wet(double cx, double cz) { return wet.applyAsDouble(cx, cz) > -1000; }
    /** Blocks inside one of the two feet that the horns stand on. */
    private double foot(double cx, double cz) { double u = u(cx, cz) + BASE, v = Math.abs(v(cx, cz)) - SPREAD; return 21 + 1.6 * noise.at(cx, cz, 9, 1281) - Math.hypot(u, v); }
    boolean canal(double cx, double cz) { double u = u(cx, cz); return u < -POOL + 20 && u > -mouth - 9 && Math.abs(v(cx, cz)) < CANAL && foot(cx, cz) < 0; }
    /** Whether the harbor's water stands there. */
    boolean pool(double cx, double cz) { return canal(cx, cz) || Math.hypot(cx - x - 0.5, cz - z - 0.5) < POOL + 3 * noise.at(cx, cz, 26, 1282) && foot(cx, cz) < 0; }
    /** The way along the shore from foot to foot, for want of any other. */
    private boolean walk(double cx, double cz) { double q = Math.hypot(cx - x - 0.5, cz - z - 0.5); return q > POOL + 4 && q < POOL + 9 && !canal(cx, cz) && Math.abs(v(cx, cz)) > CANAL + 1; }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, q = Math.hypot(cx - x - 0.5, cz - z - 0.5);
        if (q > WIDE || wet(cx, cz)) return natural;
        if (canal(cx, cz)) return sea - 6;
        if (pool(cx, cz)) { double edge = POOL + 3 * noise.at(cx, cz, 26, 1282) - q; return Math.round(sea - Math.min(6, 0.42 * edge) - 1.4 * noise.even(cx, cz, 9, 1283)); }
        double t = Math.clamp((q - POOL - 12) / (WIDE - POOL - 12), 0, 1), h = floor * (1 - t) + natural * t, off = u(cx, cz) < 0 && u(cx, cz) > -mouth ? Math.abs(v(cx, cz)) - CANAL : 99;
        return Math.round(foot(cx, cz) > 0 ? floor : off < 4 || q < POOL + 12 ? Math.max(h, sea + 2) : h);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, q = Math.hypot(cx - x - 0.5, cz - z - 0.5), mix = 0.55 * noise.hash(px, pz, 1284) + 0.45 * noise.even(px, pz, 6, 1285);
        if (wet(cx, cz)) return null;
        if (pool(cx, cz)) return mix < 0.86 ? SAND : named("calcite");
        return q < POOL + 16 - 9 * noise.even(cx, cz, 14, 1286) || foot(cx, cz) > -2 ? mix < 0.7 ? SAND : mix < 0.78 ? named("calcite") : null : null;
    }
    @Override double trees(int px, int pz) { double cx = px + 0.5, cz = pz + 0.5, q = Math.hypot(cx - x, cz - z); return foot(cx, cz) > -5 || u(cx, cz) < 0 && u(cx, cz) > -mouth - 9 && Math.abs(v(cx, cz)) < CANAL + 5 ? 0 : Math.clamp((q - POOL - 16) / 8, 0, 1); }
    @Override boolean covers(int px, int pz) { double cx = px + 0.5, cz = pz + 0.5; return !wet(cx, cz) && (Math.hypot(cx - x, cz - z) < POOL + 16 || foot(cx, cz) > -4 || canal(cx, cz)); }
    @Override int summit() { return floor + 104; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1)), d = Math.hypot(dx, dz);
        return d < WIDE + 4 ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int sea(int px, int pz) { double w = wet.applyAsDouble(px + 0.5, pz + 0.5); return w > -1000 ? (int) Math.round(w) : Integer.MIN_VALUE; }
    @Override int[] approach() { return spot(POOL + 18, 0); }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        int[] p = spot(48, 0), h = spot(-BASE + 1, stands * SPREAD), a = spot(-BASE + 11, stands * (SPREAD + 13)), o = spot(-BASE + 11, -stands * (SPREAD + 13));
        all.put("pier", new int[]{p[0], sea + 3, p[1]});
        all.put("foot of the horn", new int[]{a[0], floor + 1, a[1]});
        all.put("foot of the broken one", new int[]{o[0], floor + 1, o[1]});
        all.put("lookout", new int[]{h[0], floor + LOFT + 1, h[1]});
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        double[][] of = {{POOL + 7, 22}, {POOL * 0.5, POOL * 0.96}, {-BASE + 13, -stands * (SPREAD + 12)}, {62, -POOL * 0.95}};
        String[] table = {from + "pit", from + "hall", from + "hall", "old_world"};
        for (int k = 0; k < 4; k++) { int[] p = spot(of[k][0], of[k][1]); all.add(find(p[0], p[1], table[k])); }
        return all;
    }
    @Override String plan() { return "boukane floor " + floor + " sea " + sea + " up " + (int) Math.toDegrees(up) + " channel " + (int) mouth + " ships " + ships.size() + " high " + (int) high; }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x464C454554L);
        Masonry pile = new Masonry(base);
        pile.water = this::sea;
        water(pile);
        horn(pile, stands, 1);
        horn(pile, -stands, 0.44 + 0.08 * r.nextDouble());
        tip(pile, r);
        ribs(pile, r);
        crane(pile);
        for (Ship s : ships) ship(pile, s, r);
        pier(pile);
        guards(pile, r);
        return pile.finish(this::dug);
    }

    private void water(Masonry pile) {
        int far = (int) Math.max(POOL + 6, mouth) + 12;
        for (int px = x - far; px <= x + far; px++) for (int pz = z - far; pz <= z + far; pz++) {
            double cx = px + 0.5, cz = pz + 0.5;
            boolean wet = wet(cx, cz);
            int g = dug(px, pz);
            if (!wet && pool(cx, cz)) { for (int y = g + 1; y <= sea; y++) pile.put(px, y, pz, WATER); continue; }
            double foot = foot(cx, cz);
            // The feet, and a way to them, also where the sea has come round behind.
            if (foot > 0) for (int y = Math.min(g, floor) - 1; y <= floor; y++) { if (g < floor || foot < 1.5) pile.put(px, y, pz, y == floor && foot > 1.5 && noise.hash(px, pz, 1287) < 0.6 ? SAND : masonry(noise, px, y, pz)); }
            else if (g < sea + 1 && walk(cx, cz)) {
                boolean post = Math.floorMod(px + 2 * pz, 7) == 0;
                for (int y = g; y <= floor; y++) if (y >= floor || post) pile.put(px, y, pz, y == floor ? PLANK : POST);
            }
        }
    }

    // The horns: a curve that goes straight up and then over, to where the other one is.
    private double[] spine(int side, double t) {
        double in = REACH * (1 - Math.cos(1.75 * t)) / 1.18 - 5 * Math.sin(Math.PI * t) * Math.min(1, 3 * t);
        double[] p = at(-BASE - 7 * Math.sin(Math.PI * t), side * (SPREAD - in));
        return new double[]{p[0], floor - 3 + high * Math.sin(1.72 * t), p[1]};
    }
    private static double thick(double t) { return 12.4 * Math.pow(Math.max(0, 1 - t), 0.75) + 1.5; }
    private static final int LOFT = 22;
    private void horn(Masonry pile, int side, double cut) {
        int steps = 210;
        for (int k = 0; k <= steps * cut; k++) {
            double t = (double) k / steps, wide = thick(t) * (1 + 0.05 * Math.cos(k * 0.42));
            double[] p = spine(side, t);
            int n = (int) Math.ceil(wide);
            for (int i = -n; i <= n; i++) for (int j = -n; j <= n; j++) for (int h = -n; h <= n; h++) {
                int px = (int) Math.floor(p[0]) + i, y = (int) Math.floor(p[1]) + h, pz = (int) Math.floor(p[2]) + j;
                double d = Math.sqrt(Math.pow(px + 0.5 - p[0], 2) + Math.pow(y + 0.5 - p[1], 2) + Math.pow(pz + 0.5 - p[2], 2));
                if (d > wide || y < floor - 5 || cut < 1 && y > floor + high * Math.sin(1.72 * cut) - 9 * noise.even(px, pz, 4, 1288)) continue;
                // Weather has had pieces out of it, above where one walks.
                if (d > wide - 2.6 && y > floor + LOFT + 8 && noise.even(px + 0.7 * y, pz - 0.5 * y, 7, 1289) > 0.83) continue;
                pile.put(px, y, pz, d > wide - 1 && noise.even(px, pz + y, 8, 1290) > 0.87 ? named("moss_block") : masonry(noise, px, y, pz));
            }
        }
        // Hollow at the foot, with a stair round the inside up to a loft that looks both ways.
        double[] door = at(-BASE + 13, side * (SPREAD + 5)), foot = spine(side, 0);
        double in = Math.atan2(door[1] - foot[2], door[0] - foot[0]);
        for (int h = 1; h <= LOFT + 5; h++) {
            double t = Math.asin(Math.min(1, (h + 3) / high)) / 1.72, inner = 8.2;
            double[] c = spine(side, t);
            for (int px = (int) c[0] - 18; px <= c[0] + 18; px++) for (int pz = (int) c[2] - 18; pz <= c[2] + 18; pz++) {
                double dx = px + 0.5 - c[0], dz = pz + 0.5 - c[2], q = Math.hypot(dx, dz), a = Math.atan2(dz, dx), off = Math.abs(Math.IEEEremainder(a - in, 2 * Math.PI)) * q;
                if (off < 1.7 && h <= 4 && q >= inner && q < 17) { pile.put(px, floor + h, pz, AIR); continue; }
                boolean window = h > LOFT && h < LOFT + 4 && Math.abs(Math.IEEEremainder(a - in, Math.PI / 2)) * q < 1.6;
                if (window && q < 16) { if (q >= inner) pile.put(px, floor + h, pz, AIR); }
                if (q >= inner) continue;
                double round = a - in - 4 / 8.4, turn = LOFT / (0.55 * 7);
                round -= 2 * Math.PI * Math.floor(round / (2 * Math.PI));
                double step = round < turn ? round * 0.55 * 7 : 99;
                boolean stair = q > inner - 3;
                BlockState state = AIR;
                if (stair && step < 99 && h <= step && h > step - 2) state = masonry(noise, px, floor + h, pz);
                else if (h == LOFT && !(stair && step < 99 && step > LOFT - 5)) state = PLANK;
                pile.put(px, floor + h, pz, state);
            }
        }
    }
    private void tip(Masonry pile, RandomSource r) {
        double turn = 0.4 * r.nextDouble();
        for (int k = 0; k <= 90; k++) {
            double t = k / 90.0, wide = 7.6 * Math.pow(1 - t, 0.8) + 1.2;
            double[] p = at(-86 + 40 * t * turn + 5 * Math.sin(3 * t), -stands * (34 - 62 * t));
            double y0 = sea - 1 + 4 * Math.sin(Math.PI * t) - 3 * t;
            int n = (int) Math.ceil(wide);
            if (Math.abs(t - 0.55) < 0.03) continue;
            for (int i = -n; i <= n; i++) for (int j = -n; j <= n; j++) for (int h = -n; h <= n; h++) {
                int px = (int) Math.floor(p[0]) + i, y = (int) Math.floor(y0) + h, pz = (int) Math.floor(p[1]) + j;
                double d = Math.sqrt(i * i + j * j + h * h);
                if (d <= wide) pile.put(px, y, pz, d > wide - 1 && y > sea && noise.even(px, pz, 6, 1291) > 0.68 ? named("moss_block") : masonry(noise, px, y, pz));
            }
        }
    }
    /** The shore is held by more of them, a few men high, each bent over the water. */
    private void ribs(Masonry pile, RandomSource r) {
        for (double a = -2.2; a < 2.25; a += 0.24) {
            double way = up + a + 0.06 * r.nextGaussian(), tall = 11 + 12 * r.nextDouble(), end = r.nextInt(3) == 0 ? 0.3 + 0.4 * r.nextDouble() : 1;
            if (Math.abs(a) < 0.16) continue;
            double[] f = {x + 0.5 + (POOL + 1) * Math.cos(way), z + 0.5 + (POOL + 1) * Math.sin(way)};
            if (foot(f[0], f[1]) > -6) continue;
            double[] last = null;
            for (int k = 0; k <= 24 * end; k++) {
                double t = k / 24.0, q = POOL + 1 - tall * 0.7 * (1 - Math.cos(1.6 * t));
                double[] p = {x + 0.5 + q * Math.cos(way), sea - 3 + tall * Math.sin(1.6 * t) * 1.2, z + 0.5 + q * Math.sin(way)};
                if (last != null) Kigume.tube(pile, last, p, 2.6 * Math.pow(1 - t, 0.7) + 0.8, BONE[k % 6], false);
                last = p;
            }
        }
    }
    /** It stands with its arm drawn up over the way in, as it was left: wide legs, an engine house and its weight behind. */
    private void crane(Masonry pile) {
        double c = -BASE + 2, s = -stands * (SPREAD + 17);
        for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) { double[] a = at(c + 8 * i, s + 8 * j), b = at(c + 3 * i, s + 3 * j); Kigume.tube(pile, new double[]{a[0], dug((int) a[0], (int) a[1]) - 1, a[1]}, new double[]{b[0], floor + 34, b[1]}, 1.1, RUST[(i + 1) / 2], false); }
        // Ties between the legs, slanting one way and then the other.
        for (int h = 7, n = 0; h < 30; h += 8, n++) for (int i = -1; i <= 1; i += 2) {
            double w = 8 - 5 * h / 34.0, u = 8 - 5 * (h + 7) / 34.0;
            int lean = n % 2 == 0 ? 1 : -1;
            double[] a = at(c + w * i, s - lean * w), b = at(c + u * i, s + lean * u), e = at(c - lean * w, s + w * i), f = at(c + lean * u, s + u * i);
            Kigume.tube(pile, new double[]{a[0], floor + h, a[1]}, new double[]{b[0], floor + h + 7, b[1]}, 0.5, RUST[2], false);
            Kigume.tube(pile, new double[]{e[0], floor + h, e[1]}, new double[]{f[0], floor + h + 7, f[1]}, 0.5, RUST[1], false);
        }
        double[] back = at(c + 1, s - stands * 9), hip = at(c, s + stands * 2), tip = at(c - 5, s + stands * 27), head = at(c, s - stands * 4);
        Kigume.tube(pile, new double[]{back[0], floor + 37, back[1]}, new double[]{hip[0], floor + 37, hip[1]}, 4.2, RUST[0], false);
        Kigume.tube(pile, new double[]{back[0], floor + 33, back[1]}, new double[]{back[0], floor + 37, back[1]}, 3.4, RUST[1], false);
        for (int i = -1; i <= 1; i += 2) { double[] a = at(c + 2.2 * i, s + stands * 2), b = at(c - 5 + 0.7 * i, s + stands * 27); Kigume.tube(pile, new double[]{a[0], floor + 39, a[1]}, new double[]{b[0], floor + 72, b[1]}, 0.8, RUST[(i + 1) / 2], false); }
        Kigume.tube(pile, new double[]{head[0], floor + 40, head[1]}, new double[]{head[0], floor + 49, head[1]}, 0.8, RUST[1], false);
        double[] half = at(c - 3, s + stands * 17);
        Kigume.tube(pile, new double[]{head[0], floor + 49, head[1]}, new double[]{half[0], floor + 59, half[1]}, 0.5, RUST[2], false);
        for (int h = 0; h < 26; h++) pile.put((int) Math.floor(tip[0]), floor + 70 - h, (int) Math.floor(tip[1]), named("iron_chain"));
    }
    /** What the fire left: frames, some of the plank between them, and masts. */
    private void ship(Masonry pile, Ship s, RandomSource r) {
        double[] m = at(s.u, s.v);
        double c = Math.cos(up + s.turn), n = Math.sin(up + s.turn), cl = Math.cos(s.list), sl = Math.sin(s.list);
        int far = (int) s.half + 6;
        for (int px = (int) m[0] - far; px <= m[0] + far; px++) for (int pz = (int) m[1] - far; pz <= m[1] + far; pz++) for (int y = (int) s.keel - 4; y <= s.keel + 22; y++) {
            double dx = px + 0.5 - m[0], dz = pz + 0.5 - m[1], f = dx * c + dz * n, d0 = -dx * n + dz * c, h0 = y - s.keel, d = d0 * cl + h0 * sl, h = h0 * cl - d0 * sl, t = f / s.half;
            if (Math.abs(t) > 1) continue;
            double beam = s.beam * (1 - Math.pow(Math.abs(t), 2.6)) + 0.3, rise = 5 * Math.pow(Math.abs(t), 3), high = 11 + rise, k = (h - 0.8 * rise) / high;
            if (k < -0.08 || k > 1) continue;
            double side = beam * Math.pow(Math.max(0, 1 - Math.pow(1 - Math.max(0, k), 2.2)), 0.55), off = Math.abs(d) - side;
            boolean keel = k < 0.09 && Math.abs(d) < 1.1, frame = Math.abs(off) < 1 && Math.abs(Math.IEEEremainder(f, 3.6)) < 0.55, plank = Math.abs(off) < 0.75;
            double burn = 0.75 * noise.even(px + 0.4 * y, pz, 6, 1292) + 0.25 * noise.hash(px, pz + 3L * y, 1293) + 0.5 * (k - 0.4) * s.burnt;
            BlockState state = keel ? SPAR : frame && burn < 1.02 - 0.2 * s.burnt ? SPAR : plank && burn < 0.86 - 0.62 * s.burnt ? DARK : plank && burn < 0.94 - 0.62 * s.burnt ? CHAR : null;
            // A deck, where there is one yet.
            if (state == null && off < 0 && Math.abs(k - 0.62) < 0.05 && burn < 0.72 - 0.6 * s.burnt) state = DARK;
            if (state != null) pile.put(px, y, pz, state);
        }
        // Something in the big one has never gone out.
        if (s.half > 30) for (int g = 0; g < 26; g++) { int[] p = {(int) (m[0] + 6 * r.nextGaussian() * 0.6), (int) (m[1] + 6 * r.nextGaussian() * 0.6)}; pile.put(p[0], sea + 1, p[1], g % 4 == 0 ? EMBER : CHAR); pile.put(p[0], sea, p[1], CHAR); }
        for (int k = 0; k < (s.half > 30 ? 3 : 2); k++) {
            double f = s.half * (s.half > 30 ? -0.5 + 0.48 * k : -0.25 + 0.55 * k), tall = (s.half > 30 ? 46 : 32) * (0.45 + 0.6 * r.nextDouble()), full = s.half > 30 ? 46 : 32;
            double[] a = {m[0] + f * c, s.keel + 1, m[1] + f * n}, b = {a[0] + n * tall * sl, a[1] + tall * cl, a[2] - c * tall * sl};
            Kigume.tube(pile, a, b, 1.05, SPAR, false);
            for (double e : new double[]{0.52, 0.82}) {
                if (tall < full * e + 1) continue;
                double wide = s.beam * (1.3 - 0.5 * e), torn = r.nextDouble(), cx = a[0] + n * full * e * sl, cy = a[1] + full * e * cl, cz = a[2] - c * full * e * sl;
                Kigume.tube(pile, new double[]{cx + n * wide, cy + wide * sl, cz - c * wide}, new double[]{cx - n * wide, cy - wide * sl, cz + c * wide}, 0.6, SPAR, false);
                for (double w = -wide; w <= wide; w += 0.6) { int drop = (int) (full * 0.2 * (1.3 * noise.even(w * 1.5, 40 * e + s.u, 4, 1294) - torn * 0.8)); for (int q = 1; q <= drop; q++) pile.put((int) Math.floor(cx - n * w + c * 0.8 * Math.sin(q / 3.0)), (int) Math.floor(cy - w * sl) - q, (int) Math.floor(cz + c * w + n * 0.8 * Math.sin(q / 3.0)), Math.floorMod((int) (w + 40), 5) == 0 ? DYED : SAIL); }
            }
        }
    }
    /** From the landward shore out to the great ship. */
    private void pier(Masonry pile) {
        for (double u = 40; u <= POOL + 5; u += 0.5) for (double v = -2.8; v <= 2.8; v += 0.5) {
            int[] p = spot(u, v);
            if (Math.abs(v) > 2.3 && Math.floorMod((int) u, 8) == 0) for (int y = Math.min(dug(p[0], p[1]), sea) - 1; y <= sea + 5; y++) pile.put(p[0], y, p[1], POST);
            else if (pile.get(p[0], sea + 2, p[1]) == null && (Math.abs(v) < 1.2 || noise.even(p[0], p[1], 3, 1295) < 0.72)) pile.put(p[0], sea + 2, p[1], PLANK);
        }
    }
    /** Raiders: at both feet, on the pier, and up in the loft with what was worth keeping. */
    private void guards(Masonry pile, RandomSource r) {
        double[] h = at(-BASE, stands * SPREAD);
        int[] box = {(int) Math.floor(h[0] + 2), (int) Math.floor(h[1] + 1)}, up = {(int) Math.floor(h[0] - 2), (int) Math.floor(h[1] - 1)}, b = spot(-BASE, -stands * SPREAD), g = spot(-BASE + 9, -stands * (SPREAD + 14)), p = spot(58, 0);
        chest(pile, r, box[0], floor + LOFT + 1, box[1], "hoard");
        WHOSE.keepers(pile, up[0], floor + LOFT + 1, up[1], 2, 1, new int[]{0, 2, 1, 0});
        WHOSE.keepers(pile, b[0], floor + 1, b[1], 4, 2, new int[]{3, 1, 0, 0});
        WHOSE.keepers(pile, g[0], floor + 1, g[1], 1, 1, new int[]{0, 0, 0, 1});
        WHOSE.keepers(pile, p[0], sea + 3, p[1], 4, 2, new int[]{2, 2, 0, 0});
        for (int s = -1; s <= 1; s += 2) { int[] f = spot(POOL + 9, 5 * s); Guards.flag(pile, f[0], dug(f[0], f[1]) + 1, f[1], 6, WHOSE.colors, City.facing(this.up)); }
        // One stands at the head of the pier with a parrot on its head. It has been there a long time.
        CompoundTag mate = WHOSE.standing("fighter"), bird = new CompoundTag();
        bird.putString("id", "minecraft:parrot");
        bird.putInt("Variant", r.nextInt(5));
        bird.putBoolean("PersistenceRequired", true);
        ListTag riders = new ListTag();
        riders.add(bird);
        mate.put("Passengers", riders);
        mate.putBoolean("PersistenceRequired", true);
        int[] q = spot(POOL + 8, 1);
        pile.live(q[0], dug(q[0], q[1]) + 1, q[1], mate);
    }
}
