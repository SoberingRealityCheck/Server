package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
 * The capital of those who took a toll of everything that crossed the lakes. In a round harbor they dug themselves lies an island, and on
 * it, keel up on two rows of stone drums, the last ore ship: the roof of their market. Each drum was one merchant's own store. The ship's
 * back has broken since, and its bow has slid down into the water. A bell stood on a stalk beside it that opened like a hand; it lies in
 * the harbor. One canal, with a chain over it, is the only way in from the lake.
 *
 * <p>The seed draws how high the ship lies, how the bow fell, which drums still stand, and where the bell came down.
 */
final class Kuparsaar extends Ruin {
    static final int WIDE = 178;
    /** The harbor's edge, and where the country's own ground is back. */
    static final double POOL = 78, EDGE = 98, CANAL = 7;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final BlockState AIR = Masonry.AIR, WATER = Blocks.WATER.defaultBlockState(), PLANK = named("spruce_planks"), POST = named("stripped_spruce_log"), BARREL = Blocks.BARREL.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState[] STONE = {named("stone_bricks"), named("andesite"), named("stone_bricks"), named("cobblestone"), named("polished_andesite"), named("stone_bricks"), named("mossy_cobblestone")},
            GREEN = {named("waxed_oxidized_copper"), named("waxed_oxidized_copper"), named("waxed_oxidized_cut_copper"), named("waxed_weathered_copper")}, RUST = {named("waxed_exposed_copper"), named("terracotta"), named("brown_terracotta")};
    static final BlockState SEAM = named("waxed_weathered_cut_copper");
    static final Kingdom WHOSE = Kingdom.named("kuparsaar");

    /** @param s along the ship  @param c across it, positive to the land  @param high how much is left */
    private record Drum(double s, double c, double wide, int high, double door) {}

    /** The way from the lake. */
    final double up;
    final int floor, sea, deck;
    /** How far the canal runs before it is lake. */
    final double mouth;
    private final int high, side;
    private final double pitch, roll, sunk, bellU, bellV, bellTurn;
    private final List<Drum> drums = new ArrayList<>();
    private final Drum stair;
    private final DoubleBinaryOperator wet;

    /** @param wet how high the lake stands at a place, or less than -1000 where it is dry */
    Kuparsaar(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, DoubleBinaryOperator wet, double up) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.up = up;
        this.wet = wet;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x4B5550415253L);
        double reach = 170;
        int level = base - 5;
        for (double d = POOL + 4; d < 170; d += 2) { double[] p = at(-d, 0); if (wet(p[0], p[1])) { reach = d; level = (int) Math.round(wet.applyAsDouble(p[0], p[1])); break; } }
        mouth = reach;
        sea = level;
        floor = Math.max(base, sea + 3);
        deck = Math.min(floor, sea + 4);
        side = r.nextBoolean() ? 1 : -1;
        high = 20 + r.nextInt(5);
        pitch = 0.2 + 0.1 * r.nextDouble();
        roll = 0.28 * (r.nextDouble() - 0.5) * 2;
        sunk = 4 + 4 * r.nextDouble();
        for (double s : new double[]{-54, -30, -5}) for (int c = -1; c <= 1; c += 2) drums.add(new Drum(s, 19 * c, 7 + 0.8 * r.nextDouble(), high, c > 0 ? Math.PI : 0));
        stair = drums.get(2);
        for (double s : new double[]{26, 47}) for (int c = -1; c <= 1; c += 2) drums.add(new Drum(s, (18 + 2 * r.nextDouble()) * c, 6.6 + r.nextDouble(), 5 + r.nextInt(7), c > 0 ? Math.PI : 0));
        double a = Math.PI + (r.nextBoolean() ? 1 : -1) * (0.45 + 0.35 * r.nextDouble());
        bellU = 56 * Math.cos(a);
        bellV = 56 * Math.sin(a);
        bellTurn = 6.28 * r.nextDouble();
    }

    // Shape --------------------------------------------------------------------------------------

    /** The ship lies along v; which end its bow is at is the seed's. */
    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(up) - v * Math.sin(up), z + 0.5 + u * Math.sin(up) + v * Math.cos(up)}; }
    double u(double cx, double cz) { return (cx - x - 0.5) * Math.cos(up) + (cz - z - 0.5) * Math.sin(up); }
    double v(double cx, double cz) { return -(cx - x - 0.5) * Math.sin(up) + (cz - z - 0.5) * Math.cos(up); }
    private double[] on(double c, double s) { return at(c, side * s); }
    private int[] spot(double c, double s) { double[] p = on(c, s); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    static BlockState masonry(Noise noise, int px, int y, int pz) { return STONE[(int) (noise.hash(px * 7L + y, pz * 5L - y, 1130) * STONE.length)]; }
    static BlockState copper(Noise noise, double px, int y, double pz) { return noise.even(px + 0.8 * y, pz - 0.6 * y, 6, 1131) > 0.79 ? RUST[(int) (noise.hash((int) px, (int) pz + 3L * y, 1132) * 3)] : GREEN[(int) (noise.hash((int) px * 3L + y, (int) pz, 1133) * GREEN.length)]; }
    private boolean wet(double cx, double cz) { return wet.applyAsDouble(cx, cz) > -1000; }
    /** Blocks inside the island's shore. */
    private double isle(double cx, double cz) {
        double c = u(cx, cz), s = v(cx, cz) * side, k = Math.sqrt(Math.pow(c / 28, 2) + Math.pow(s / 64, 2)), wave = 1.6 * noise.at(cx, cz, 11, 1134);
        return Math.max((1 - Math.pow(Math.pow(Math.abs(c) / 28, 3) + Math.pow(Math.abs(s) / 64, 3), 1 / 3.0)) * 28, 12 - Math.hypot(c + 31, s - 11)) + wave - (k > 2 ? 9 : 0);
    }
    boolean canal(double cx, double cz) { double c = u(cx, cz); return c < -POOL + 6 && c > -mouth - 7 && Math.abs(v(cx, cz)) < CANAL; }
    private boolean causeway(double cx, double cz) { return Math.abs(v(cx, cz) * side + 17) < 3.6 && u(cx, cz) > 20 && u(cx, cz) < POOL + 3; }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, q = Math.hypot(cx - x - 0.5, cz - z - 0.5);
        if (q > WIDE || wet(cx, cz)) return natural;
        if (canal(cx, cz)) return sea - 5;
        if (q < POOL) return isle(cx, cz) > 0 ? deck : sea - 4 - Math.round(3 * Math.min(1, (POOL - q) / 12) * noise.even(cx, cz, 9, 1135));
        double off = canal(cx, cz) ? 0 : u(cx, cz) < 0 && u(cx, cz) > -mouth ? Math.abs(v(cx, cz)) - CANAL : 99, t = Math.clamp((q - 86) / (EDGE - 86), 0, 1);
        double h = q > EDGE ? natural : floor * (1 - t) + natural * t;
        // Never lower than the water beside it.
        return Math.round(q < POOL + 6 || off < 4 ? Math.max(h, sea + 2) : h);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, q = Math.hypot(cx - x - 0.5, cz - z - 0.5), mix = 0.55 * noise.hash(px, pz, 1136) + 0.45 * noise.even(px, pz, 6, 1137);
        if (wet(cx, cz)) return null;
        if (canal(cx, cz)) return GRAVEL;
        if (q < POOL) return isle(cx, cz) > 0 ? mix < 0.42 ? named("polished_andesite") : mix < 0.62 ? named("andesite") : mix < 0.72 ? GRAVEL : null : mix < 0.6 ? GRAVEL : named("stone");
        return q < 94 ? mix < 0.36 ? named("andesite") : mix < 0.52 ? GRAVEL : mix < 0.6 ? named("cobblestone") : null : null;
    }
    @Override double trees(int px, int pz) { double cx = px + 0.5, cz = pz + 0.5, q = Math.hypot(cx - x, cz - z); return q < WIDE && u(cx, cz) < 0 && u(cx, cz) > -mouth - 8 && Math.abs(v(cx, cz)) < 12 ? 0 : Math.clamp((q - 92) / 8, 0, 1); }
    @Override boolean covers(int px, int pz) { double cx = px + 0.5, cz = pz + 0.5; return Math.hypot(cx - x, cz - z) < POOL + 3 || canal(cx, cz); }
    @Override int summit() { return floor + 96; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1)), d = Math.hypot(dx, dz);
        return d < POOL + 4 ? summit() : d < WIDE ? floor + 8 : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int sea(int px, int pz) { double w = wet.applyAsDouble(px + 0.5, pz + 0.5); return w > -1000 ? (int) Math.round(w) : Integer.MIN_VALUE; }
    @Override int[] approach() { return spot(EDGE - 6, -17); }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        int[] m = spot(0, -17), g = spot(-6, -30), b = spot(0, 14), d = spot(19, -30);
        all.put("market", new int[]{m[0], deck + 1, m[1]});
        all.put("under the break", new int[]{b[0], deck + 1, b[1]});
        all.put("a store", new int[]{d[0], deck + 1, d[1]});
        all.put("gallery", new int[]{g[0], deck + high + 1, g[1]});
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        double[][] of = {{-24, -42}, {24, 14}, {3, 36}, {-9, 8}};
        String[] table = {from + "pit", from + "hall", from + "hall", "old_world"};
        for (int k = 0; k < 4; k++) { int[] p = spot(of[k][0], of[k][1]); all.add(find(p[0], p[1], table[k])); }
        return all;
    }
    @Override String plan() { return "kuparsaar floor " + floor + " lake " + sea + " up " + (int) Math.toDegrees(up) + " canal " + (int) mouth + " drums " + drums.size() + " high " + high; }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x434F50504552L);
        Masonry pile = new Masonry(base);
        harbor(pile, r);
        for (Drum d : drums) drum(pile, d, r);
        // The part that still lies as it was laid, and the bow, down on its side.
        hull(pile, -64, 9, deck + high, 0, 0, -1);
        hull(pile, 15, 72, deck + high - sunk, -pitch, roll, 1);
        gallery(pile, r);
        tower(pile, r);
        bell(pile);
        fallen(pile, r);
        guards(pile, r);
        return pile.finish(this::dug);
    }

    private void harbor(Masonry pile, RandomSource r) {
        int far = (int) Math.max(POOL, mouth) + 9;
        for (int px = x - far; px <= x + far; px++) for (int pz = z - far; pz <= z + far; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, q = Math.hypot(cx - x - 0.5, cz - z - 0.5);
            if (wet(cx, cz)) continue;
            boolean canal = canal(cx, cz);
            if ((q < POOL && isle(cx, cz) <= 0) || canal) {
                int bed = dug(px, pz);
                for (int y = bed + 1; y <= sea; y++) pile.put(px, y, pz, WATER);
                if (causeway(cx, cz)) {
                    // Arches of stone from the quay, with a hump over each.
                    double t = Math.clamp((u(cx, cz) - 27) / (POOL - 27), 0, 1);
                    int top = (int) Math.round(deck + (floor - deck) * t), pier = Math.floorMod((int) Math.floor(u(cx, cz)), 11);
                    for (int y = bed; y <= top; y++) if (y > top - 2 || pier < 3) pile.put(px, y, pz, masonry(noise, px, y, pz));
                    if (Math.abs(v(cx, cz) * side + 17) > 2.6 && noise.hash(px, pz, 1138) < 0.72) pile.put(px, top + 1, pz, masonry(noise, px, top + 1, pz));
                }
            } else {
                // The quay's face, and its curb of copper.
                boolean edge = q < POOL + 1.6 || Math.abs(v(cx, cz)) < CANAL + 1.6 && u(cx, cz) < 0 && u(cx, cz) > -mouth || q < POOL && isle(cx, cz) < 1.6;
                if (!edge) continue;
                int top = dug(px, pz);
                for (int y = sea - 7; y <= top; y++) pile.put(px, y, pz, y == top && noise.even(px, pz, 5, 1139) < 0.5 ? SEAM : masonry(noise, px, y, pz));
            }
        }
        // Piers of plank out from the quay, more post than plank.
        for (int k = 0; k < 9; k++) {
            double a = up + 0.6 + k * 0.62 + 0.2 * r.nextDouble(), length = 17 + 9 * r.nextDouble(), left = 0.35 + 0.6 * r.nextDouble();
            if (Math.abs(Math.IEEEremainder(a - up - Math.PI, 2 * Math.PI)) < 0.25) continue;
            for (double d = 0; d < length; d += 0.5) for (double w = -2.2; w <= 2.2; w += 0.5) {
                int px = (int) Math.floor(x + 0.5 + (POOL - d) * Math.cos(a) - w * Math.sin(a)), pz = (int) Math.floor(z + 0.5 + (POOL - d) * Math.sin(a) + w * Math.cos(a));
                if (isle(px + 0.5, pz + 0.5) > -3) break;
                if (Math.abs(w) > 1.8 && Math.floorMod((int) d, 6) == 0) for (int y = sea - 7; y <= sea + 2 + (int) (3 * noise.hash(px, pz, 1140)); y++) pile.put(px, y, pz, POST);
                else if (noise.even(px, pz, 3, 1141) < left && pile.get(px, sea + 1, pz) == null) pile.put(px, sea + 1, pz, PLANK);
            }
        }
    }

    /** A merchant's store: fluted, floor on floor, with a door to the market and slits to the water. */
    private void drum(Masonry pile, Drum d, RandomSource r) {
        double[] m = on(d.c, d.s);
        boolean stairs = d == stair;
        // The stair comes out on the side of the market, where the ship is high enough to stand under.
        double inner = d.wide - 2, from = up + d.door - 0.5 - d.high / (0.62 * (inner - 1.2));
        int n = (int) d.wide + 5;
        for (int px = (int) m[0] - n; px <= m[0] + n; px++) for (int pz = (int) m[1] - n; pz <= m[1] + n; pz++) {
            double dx = px + 0.5 - m[0], dz = pz + 0.5 - m[1], q = Math.hypot(dx, dz), a = Math.atan2(dz, dx), away = Math.abs(Math.IEEEremainder(a - up - d.door, 2 * Math.PI)) * q;
            for (int y = Math.min(dug(px, pz), deck) - 2; y <= deck + d.high + 1; y++) {
                double h = y - deck, wide = d.wide + 0.5 * Math.abs(Math.cos(8 * a)) + 2.2 * Math.exp(-Math.max(0, h) / 3);
                if (q > wide) continue;
                BlockState state;
                if (h <= 0) state = masonry(noise, px, y, pz);
                else if (q > inner) {
                    boolean door = away < 1.5 && h <= 3, slit = Math.floorMod((int) h, 8) >= 4 && Math.floorMod((int) h, 8) < 7 && Math.abs(Math.IEEEremainder(a - up - d.door - 0.5, Math.PI / 3)) * q < 0.7;
                    if (h > d.high - 5 * noise.even(px, pz, 4, 1142) * (d.high == high ? 0 : 1)) continue;
                    state = door || slit ? AIR : h == d.high ? SEAM : masonry(noise, px, y, pz);
                } else {
                    double round = a - from; round -= 2 * Math.PI * Math.floor(round / (2 * Math.PI));
                    if (stairs) {
                        // It winds up along the wall, more than once round.
                        double rise = 0.62 * (inner - 1.2), climbed = round * rise, one = 2 * Math.PI * rise;
                        boolean step = false;
                        for (double t = climbed; t < d.high + 1; t += one) if (q > inner - 2.7 && h <= Math.min(t, d.high) && h > t - 1.6) step = true;
                        state = step ? masonry(noise, px, y, pz) : AIR;
                    } else state = Math.floorMod((int) h, 8) == 0 && noise.even(px + 7.0 * h, pz, 4, 1143) < 0.6 ? PLANK : AIR;
                }
                pile.put(px, y, pz, state);
            }
        }
        if (stairs) return;
        for (int k = 0; k < 5; k++) {
            int px = (int) Math.floor(m[0] + 3.4 * Math.cos(up + d.door + 2 + 0.6 * k)), pz = (int) Math.floor(m[1] + 3.4 * Math.sin(up + d.door + 2 + 0.6 * k));
            BlockState here = pile.get(px, deck + 1, pz);
            if (here != null && here.isAir()) switch (r.nextInt(4)) {
                case 0 -> store(pile, r, px, deck + 1, pz, BARREL, "barrel", "elysium_atlas:chests/court/store");
                case 1 -> pile.put(px, deck + 1, pz, named("raw_copper_block"));
                default -> pile.put(px, deck + 1, pz, r.nextBoolean() ? Blocks.DECORATED_POT.defaultBlockState() : BARREL);
            }
        }
    }

    /** One length of the ship, keel up. @param s0 where it begins and  @param s1 ends  @param bow which end draws to a point */
    private void hull(Masonry pile, double s0, double s1, double foot, double pitch, double roll, int bow) {
        double cp = Math.cos(pitch), sp = Math.sin(pitch), cr = Math.cos(roll), sr = Math.sin(roll), pivot = bow > 0 ? s0 : s1;
        int n = 82;
        for (int px = x - n; px <= x + n; px++) for (int pz = z - n; pz <= z + n; pz++) {
            double c0 = u(px + 0.5, pz + 0.5), s = v(px + 0.5, pz + 0.5) * side;
            if (Math.abs(c0) > 40 || s < s0 - 14 || s > s1 + 14) continue;
            for (int y = Math.max(sea - 6, (int) foot - 34); y <= foot + 34; y++) {
                double dy = y + 0.5 - foot, a = (s - pivot) * cp + dy * sp, h0 = -(s - pivot) * sp + dy * cp, c = c0 * cr + h0 * sr, h = -c0 * sr + h0 * cr, along = pivot + a;
                if (along < s0 || along > s1 || h < 0 || h > 27.5) continue;
                double e = Math.clamp((bow > 0 ? along - (s1 - 26) : (s0 + 26) - along) / 26, 0, 1), wide = 23 * (1 - Math.pow(e, bow > 0 ? 1.7 : 4)), deep = 23 + 4 * e * e;
                if (wide < 0.5) continue;
                double out = Math.pow(Math.abs(c) / wide, 2.3) + Math.pow(h / deep, 2.3), in = wide < 2 ? 0 : Math.pow(Math.abs(c) / (wide - 1.5), 2.3) + Math.pow(h / (deep - 1.6), 2.3);
                boolean keel = Math.abs(c) < 1.3 && h > deep - 1.6 && h < deep + 2;
                if (out >= 1 && !keel) continue;
                boolean shell = in >= 1 || keel, rib = !shell && in > 0.8 && Math.abs(Math.IEEEremainder(along, 7)) < 0.8;
                // The break is ragged, and plates have gone.
                double torn = Math.abs(along - pivot) / 7 + noise.even(px, pz + 2.0 * y, 5, 1144) - 0.62;
                boolean hole = noise.even(px + 0.7 * y, pz - 0.9 * y, 8, 1145) * 0.75 + 0.25 * noise.hash(px + 5L * y, pz, 1146) > 0.625 && h > 2 || torn < 0;
                BlockState state = null;
                if (rib && torn > -0.5) state = RUST[(int) (noise.hash(px, pz + (long) y, 1147) * 3)];
                else if (shell && !hole) state = keel || Math.abs(Math.IEEEremainder(along, 14)) < 0.6 ? SEAM : copper(noise, px, y, pz);
                if (state != null) { BlockState there = pile.get(px, y, pz); if (there == null || there.isAir() || there.is(Blocks.WATER) || h < 1.5 && bow > 0) pile.put(px, y, pz, state); }
            }
        }
    }

    /** The counting floor under the keel, from drum to drum. */
    private void gallery(Masonry pile, RandomSource r) {
        int y = deck + high;
        double[] m = on(stair.c, stair.s);
        for (int px = x - 70; px <= x + 70; px++) for (int pz = z - 70; pz <= z + 70; pz++) {
            double c = u(px + 0.5, pz + 0.5), s = v(px + 0.5, pz + 0.5) * side;
            if (Math.abs(c) > 20.5 || s < -55 || s > 1) continue;
            // The stair's own head stays open.
            double q = Math.hypot(px + 0.5 - m[0], pz + 0.5 - m[1]);
            if (q < stair.wide - 1.9) continue;
            boolean way = Math.abs(c + 14) < 2.4 || Math.abs(c + 6) < 2.4 || Math.abs(s + 30) < 2.2 && c < 0;
            if (!way && noise.even(px, pz, 6, 1148) > 0.52) continue;
            BlockState there = pile.get(px, y, pz);
            if (there == null || there.isAir()) pile.put(px, y, pz, Math.floorMod((int) Math.floor(s), 6) == 0 ? POST.setValue(BlockStateProperties.AXIS, Direction.Axis.X) : PLANK);
            // Beams under it.
            if (Math.floorMod((int) Math.floor(s), 6) == 0 && pile.get(px, y - 1, pz) == null) pile.put(px, y - 1, pz, POST);
        }
        for (int k = 0; k < 9; k++) { int[] p = spot(-6 + 2 * (k % 2), -50 + 5 * k); if (pile.solid(p[0], y, p[1])) { if (k % 3 == 0) pile.put(p[0], y + 1, p[1], named("lectern")); else if (k % 3 == 1) store(pile, r, p[0], y + 1, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); else pile.put(p[0], y + 1, p[1], named("cartography_table")); } }
        int[] p = spot(-12, -48);
        if (pile.solid(p[0], y, p[1])) chest(pile, r, p[0], y + 1, p[1], "hoard");
    }

    /** The stalk the bell hung in: it bends, and opens in five fingers at the top. */
    private void tower(Masonry pile, RandomSource r) {
        double[] last = null;
        double lean = 6 + 4 * r.nextDouble(), tall = 58 + 9 * r.nextDouble();
        for (double k = 0; k <= 1.0001; k += 0.02) {
            double[] p = on(-31 - lean * k * k, 11 + 3 * k);
            double wide = k < 0.2 ? 9 - 14 * k : k < 0.75 ? 6.2 - 2.2 * (k - 0.2) : 5 + 5 * (k - 0.75), y = deck - 3 + tall * k;
            for (int i = -10; i <= 10; i++) for (int j = -10; j <= 10; j++) {
                int px = (int) Math.floor(p[0]) + i, pz = (int) Math.floor(p[1]) + j;
                double q = Math.hypot(px + 0.5 - p[0], pz + 0.5 - p[1]) + 0.5 * Math.abs(Math.sin(2.5 * Math.atan2(pz + 0.5 - p[1], px + 0.5 - p[0])));
                if (q < wide) for (int h = 0; h < 2; h++) pile.put(px, (int) y + h, pz, masonry(noise, px, (int) y + h, pz));
            }
            last = new double[]{p[0], y, p[1]};
        }
        for (int k = 0; k < 7; k++) {
            boolean broke = r.nextInt(3) == 0;
            double a = k * 0.9, c = Math.cos(a), s = Math.sin(a);
            double[][] bone = {{4, -2}, {7.4, 5}, {8.6, 12}, {6.8, 18}, {3.2, 22}};
            for (int i = 0; i + 1 < (broke ? 3 : 5); i++) Kigume.tube(pile, new double[]{last[0] + c * bone[i][0], last[1] + bone[i][1], last[2] + s * bone[i][0]}, new double[]{last[0] + c * bone[i + 1][0], last[1] + bone[i + 1][1], last[2] + s * bone[i + 1][0]}, 1.6 - 0.1 * i, STONE[k % 3], false);
        }
    }
    private void bell(Masonry pile) {
        double[] m = at(bellU, bellV), n = {0.64 * Math.cos(bellTurn), -0.42, 0.64 * Math.sin(bellTurn)};
        double l = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]), cy = sea + 2.5;
        for (int i = 0; i < 3; i++) n[i] /= l;
        double[] ks = {-11, -9.5, -4, 2, 7, 9.5, 11}, ws = {10.6, 9.4, 7.4, 6.7, 5.4, 2.8, 0};
        for (int px = (int) m[0] - 15; px <= m[0] + 15; px++) for (int pz = (int) m[1] - 15; pz <= m[1] + 15; pz++) for (int y = sea - 12; y <= sea + 17; y++) {
            double dx = px + 0.5 - m[0], dy = y + 0.5 - cy, dz = pz + 0.5 - m[1], k = dx * n[0] + dy * n[1] + dz * n[2], q = Math.sqrt(Math.max(0, dx * dx + dy * dy + dz * dz - k * k));
            if (k <= -11 || k >= 11 || y < dug(px, pz) - 1) continue;
            int i = 0; while (k > ks[i + 1]) i++;
            double t = (k - ks[i]) / (ks[i + 1] - ks[i]), wide = ws[i] * (1 - t) + ws[i + 1] * t;
            if (q > wide || q < wide - 1.9 || Math.abs(-dx * n[2] + dz * n[0]) < 0.8 && k < 2 && dy > 0) continue;
            pile.put(px, y, pz, Math.abs(k + 7.5) < 0.7 || Math.abs(k - 4) < 0.6 ? RUST[0] : copper(noise, px, y, pz));
        }
    }

    private void fallen(Masonry pile, RandomSource r) {
        for (int n = 0; n < 260; n++) {
            int[] p = spot(14 * r.nextGaussian(), 12 + 14 * r.nextGaussian());
            if (isle(p[0] + 0.5, p[1] + 0.5) < 1 || causeway(p[0] + 0.5, p[1] + 0.5)) continue;
            int y = deck + 1;
            while (pile.solid(p[0], y, p[1]) && y < deck + 5) y++;
            BlockState there = pile.get(p[0], y, p[1]);
            if (there == null || there.isAir() && y == deck + 1 && r.nextBoolean()) pile.put(p[0], y, p[1], r.nextInt(3) == 0 ? copper(noise, p[0], y, p[1]) : masonry(noise, p[0], y, p[1]));
        }
    }
    /** Hired men: some keep the causeway, some the market, and one still sits over the counting floor. */
    private void guards(Masonry pile, RandomSource r) {
        stand(pile, POOL + 7, -17, floor + 1, 4 + r.nextInt(2), 2, new int[]{2, 2, 0, 0});
        stand(pile, 2, -40, deck + 1, 4, 2, new int[]{2, 2, 0, 0});
        stand(pile, -3, 12, deck + 1, 1, 1, new int[]{0, 0, 0, 1});
        int[] p = spot(-6, -30);
        WHOSE.keepers(pile, p[0], deck + high + 1, p[1], 2, 1, new int[]{0, 2, 1, 0});
        for (int s = -1; s <= 1; s += 2) { int[] f = spot(POOL + 5, -17 + 7 * s); Guards.flag(pile, f[0], dug(f[0], f[1]) + 1, f[1], 5, WHOSE.colors, City.facing(up)); }
        for (int k = 0; k < 14; k++) {
            int[] c = spot(-9 + 18 * r.nextDouble(), -56 + 52 * r.nextDouble());
            if (causeway(c[0] + 0.5, c[1] + 0.5) || pile.get(c[0], deck + 1, c[1]) != null) continue;
            for (int h = 0; h < 1 + r.nextInt(2); h++) pile.put(c[0], deck + 1 + h, c[1], r.nextInt(3) == 0 ? named("raw_copper_block") : r.nextBoolean() ? named("cyan_wool") : BARREL);
        }
    }
    private void stand(Masonry pile, double c, double s, int y, int all, int atOnce, int[] weights) {
        int[] p = spot(c, s);
        WHOSE.keepers(pile, p[0], y == floor + 1 ? dug(p[0], p[1]) + 1 : y, p[1], all, atOnce, weights);
    }
}
