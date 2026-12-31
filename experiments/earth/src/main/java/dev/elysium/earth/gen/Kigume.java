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
 * The capital of the joiners: a hall of great logs, each leaning on the next and turned about an open eye, locked by lighter ones that
 * lean the other way, and hung with skirts of shingle like the scales of a cone. Every generation took it down and raised it anew on the
 * other of two footings. The last time never came: timber lies cut on the empty footing, trees stand in it, and the old hall has
 * settled toward the log pond between them and lost one side.
 *
 * <p>The seed draws the hall's girth, height and twist, which way it gave, what stands, the pond and the walk over it. The land decides
 * which way the two lie from each other.
 */
final class Kigume extends Ruin {
    static final int WIDE = 154;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final BlockState AIR = Masonry.AIR, WATER = Blocks.WATER.defaultBlockState(), LOG = named("dark_oak_log"), PALE = named("stripped_spruce_log"), PLANK = named("spruce_planks"), DARK = named("dark_oak_planks"),
            MOSS = named("moss_block"), PAPER = named("white_terracotta"), GLOW = named("shroomlight"), TRUNK = named("spruce_log"), BARS = named("waxed_exposed_copper_bars"), PODZOL = Blocks.PODZOL.defaultBlockState(),
            LEAF = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
    private static final BlockState[] FOOT = {named("mossy_cobblestone"), named("mossy_cobblestone"), named("cobblestone"), named("mossy_stone_bricks"), named("stone")}, OLD = {named("smooth_stone"), named("light_gray_concrete_powder"), named("stone"), named("mossy_cobblestone")};
    static final Kingdom WHOSE = Kingdom.named("kigume");
    static final double HALL = 34, EMPTY = 27;

    /** From the hall to the empty footing, and half as far as they lie apart. */
    final double way, half;
    private final double bend, low, high, twist, fall, lean, wideU, wideV, offV, phase;
    private final int tall, logs, hallFloor, emptyFloor, level;
    /** How far up each log still stands, 0 to 1: the great ones, and those that lock them. */
    private final double[] great, light;
    private final boolean[][] lost, slipped;
    private final Map<String, Integer> mounts;

    Kigume(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, Map<String, Integer> mounts) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        land = this.land;
        this.mounts = mounts;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x4B4947554D45L);
        half = 88 + 6 * r.nextDouble();
        double kindest = 1e9, best = 0;
        for (int k = 0; k < 24; k++) {
            double a = k * Math.PI / 12, h = 3 * r.nextDouble();
            for (double u = -180; u <= 260; u += 20) for (double v = -30; v <= 30; v += 30) h += Math.abs(land.applyAsDouble(x + u * Math.cos(a) - v * Math.sin(a), z + u * Math.sin(a) + v * Math.cos(a)) - base) / 60;
            if (h < kindest) { kindest = h; best = a; }
        }
        way = best;
        bend = (5 + 6 * r.nextDouble()) * (r.nextBoolean() ? 1 : -1);
        low = 25.5 + 2.5 * r.nextDouble();
        high = low * (0.72 + 0.1 * r.nextDouble());
        twist = (1.9 + 0.25 * r.nextDouble()) * (r.nextBoolean() ? 1 : -1);
        tall = 76 + r.nextInt(16);
        logs = 15 + r.nextInt(3);
        int side = r.nextBoolean() ? 1 : -1;
        fall = way + side * (0.75 + 0.45 * r.nextDouble());
        lean = 8 + 5 * r.nextDouble();
        hallFloor = (int) Math.round(land.applyAsDouble(at(-half, 0)[0], at(-half, 0)[1])) + 3;
        emptyFloor = (int) Math.round(land.applyAsDouble(at(half, 0)[0], at(half, 0)[1])) + 2;
        great = new double[logs];
        light = new double[logs];
        for (int k = 0; k < logs; k++) {
            // One whose foot or head is on the side that gave has broken there.
            double a = 2 * Math.PI * k / logs, foot = apart(a, fall), head = apart(a + twist, fall);
            great[k] = foot < 0.75 ? 0.12 + 0.22 * r.nextDouble() : head < 0.7 ? 0.45 + 0.3 * r.nextDouble() : r.nextInt(5) == 0 ? 0.7 + 0.2 * r.nextDouble() : 1;
            double b = a + Math.PI / logs;
            light[k] = apart(b, fall) < 0.8 ? 0.08 + 0.25 * r.nextDouble() : apart(b - twist, fall) < 0.8 ? 0.4 + 0.3 * r.nextDouble() : 0.8 + 0.12 * r.nextDouble();
        }
        lost = new boolean[6][8];
        slipped = new boolean[6][8];
        for (int i = 0; i < 6; i++) for (int k = 0; k < 8; k++) { lost[i][k] = apart(scale(i) + k * Math.PI / 4, fall) < 0.62 + 0.2 * i || r.nextDouble() < 0.12 + 0.05 * i; slipped[i][k] = r.nextInt(5) < 2; }

        wideU = 25 + 4 * r.nextDouble();
        wideV = 34 + 10 * r.nextDouble();
        offV = side * (6 + 8 * r.nextDouble());
        phase = 6 * r.nextDouble();
        double least = 1e9;
        for (double k = 1; k < 1.35; k += 0.1) for (int n = 0; n < 40; n++) {
            double a = n * Math.PI / 20;
            double[] p = at(k * wideU * Math.cos(a), offV + k * wideV * Math.sin(a));
            least = Math.min(least, land.applyAsDouble(p[0], p[1]));
        }
        level = (int) Math.floor(Math.min(least, Math.min(hallFloor - 2, emptyFloor - 1))) - 1;
    }

    // Shape --------------------------------------------------------------------------------------

    static double apart(double a, double b) { return Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI)); }
    private static double smooth(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    /** A place so far along the line through both, from the hall toward the footing, and so far aside. */
    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(way) - v * Math.sin(way), z + 0.5 + u * Math.sin(way) + v * Math.cos(way)}; }
    double u(double cx, double cz) { return (cx - x - 0.5) * Math.cos(way) + (cz - z - 0.5) * Math.sin(way); }
    double v(double cx, double cz) { return -(cx - x - 0.5) * Math.sin(way) + (cz - z - 0.5) * Math.cos(way); }
    double fromHall(double cx, double cz) { return Math.hypot(u(cx, cz) + half, v(cx, cz)); }
    double fromEmpty(double cx, double cz) { return Math.hypot(u(cx, cz) - half, v(cx, cz)); }

    /** The walk from the hall over the pond and the empty footing: where it runs, and its height. */
    private double winds(double u) { return Math.abs(u) > half ? 0 : bend * Math.sin(Math.PI * (u + half) / (2 * half)); }
    private double deck(double u) { double from = HALL - half, to = half - EMPTY; return hallFloor + (emptyFloor - hallFloor) * Math.clamp((u - from) / (to - from), 0, 1); }
    private double aside(double cx, double cz) { double u = u(cx, cz); return u < 24 - half || u > half + EMPTY + 4 ? 1e9 : Math.abs(v(cx, cz) - winds(u)); }
    /** Blocks inside the shore of the log pond, nearly; negative without. */
    double pond(double cx, double cz) {
        double du = u(cx, cz) / wideU, dv = (v(cx, cz) - offV) / wideV, a = Math.atan2(dv, du);
        return (0.93 + 0.07 * Math.sin(3 * a + phase) + 0.05 * Math.sin(5 * a - phase) - Math.hypot(du, dv)) * Math.min(wideU, wideV);
    }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (Math.hypot(cx - x, cz - z) > WIDE) return natural;
        double h = natural, q = fromHall(cx, cz), e = fromEmpty(cx, cz), t = smooth((q - HALL) / 16);
        h = hallFloor * (1 - t) + h * t;
        t = smooth((e - EMPTY) / 14);
        h = emptyFloor * (1 - t) + h * t;
        double aside = aside(cx, cz);
        if (aside < 20 && q > HALL && e > EMPTY && Math.abs(u(cx, cz)) < half) {
            double over = deck(u(cx, cz)) - h, bank = Math.max(0, aside - 2.8);
            h += Math.signum(over) * Math.max(0, Math.abs(over) - bank * 0.8);
        }
        double in = pond(cx, cz);
        if (in > 0) return Math.round(level - 1 - Math.min(4, 0.7 * in));
        if (in > -9) h = Math.max(level + 0.6, h + (level + 1 - h) * (1 + in / 9) * 0.8);
        return Math.round(h);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, q = fromHall(cx, cz), e = fromEmpty(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 801) + 0.45 * noise.hash(px, pz, 802);
        if (Math.hypot(cx - x, cz - z) > WIDE - 2) return null;
        double in = pond(cx, cz);
        if (in > 0) return mix < 0.4 ? Blocks.MUD.defaultBlockState() : mix < 0.75 ? Blocks.GRAVEL.defaultBlockState() : Blocks.CLAY.defaultBlockState();
        if (q < low - 3) return mix < 0.62 ? PLANK : mix < 0.8 ? DARK : MOSS;
        if (q < HALL + 3 && mix < 0.9 || e < EMPTY + 2 && mix < 0.62) return FOOT[(int) (noise.hash(px, pz, 803) * FOOT.length)];
        if (aside(cx, cz) < 2.3 && mix < 0.8) return mix < 0.35 ? Blocks.GRAVEL.defaultBlockState() : mix < 0.6 ? FOOT[0] : PODZOL;
        if (in > -4 && mix < 0.6) return mix < 0.3 ? Blocks.GRAVEL.defaultBlockState() : MOSS;
        return q < 60 || e < 48 ? mix < 0.4 ? MOSS : mix < 0.75 ? PODZOL : null : null;
    }
    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (pond(cx, cz) > -3) return 0;
        return Math.clamp((fromHall(cx, cz) - 46) / 12, 0, 1) * Math.clamp((fromEmpty(cx, cz) - EMPTY - 2) / 10, 0, 1) * Math.clamp((aside(cx, cz) - 5) / 6, 0, 1);
    }
    @Override boolean covers(int px, int pz) { double cx = px + 0.5, cz = pz + 0.5; return pond(cx, cz) > -1 || fromHall(cx, cz) < 48 || fromEmpty(cx, cz) < EMPTY + 2; }
    @Override int summit() { return Math.max(hallFloor, emptyFloor) + tall + 8; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < WIDE ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int[] approach() { double[] p = at(half + EMPTY + 8, 0); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        double[] p = at(half, 0), h = at(-half, 0);
        all.put("empty footing", new int[]{(int) Math.floor(p[0]), emptyFloor + 1, (int) Math.floor(p[1])});
        all.put("hall", new int[]{(int) Math.floor(h[0]), hallFloor + 1, (int) Math.floor(h[1])});
        for (int k = 0; k < 2; k++) { double[] o = inside(floor(k) + 1, 0, 0); all.put("floor " + (k + 1), new int[]{(int) Math.floor(o[0]), hallFloor + floor(k) + 1, (int) Math.floor(o[1])}); }
        return all;
    }
    /** What sank in the pond by the walk, what lay under the side that fell, and what is far older than either footing. */
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        double[] a = at(-6, offV + 0.5 * wideV * Math.signum(offV)), b = at(-half, 0), c = at(half + 9, 16);
        all.add(find(a[0], a[1], from + "well"));
        all.add(find(b[0] + 40 * Math.cos(fall), b[1] + 40 * Math.sin(fall), from + "hall"));
        all.add(find(b[0] + 43 * Math.cos(fall + 0.5), b[1] + 43 * Math.sin(fall + 0.5), from + "pit"));
        all.add(find(c[0], c[1], "old_world"));
        return all;
    }
    @Override String plan() { return "kigume hall " + hallFloor + " footing " + emptyFloor + " pond " + level + " over " + base + " runs " + (int) Math.toDegrees(way) + " tall " + tall + " logs " + logs + " fell " + (int) Math.toDegrees(fall) + " rides " + mounts.keySet(); }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x4C4F4753L);
        Masonry pile = new Masonry(base);
        fallen(pile, r);
        frame(pile);
        skirts(pile);
        paper(pile);
        floors(pile);
        empty(pile, r);
        walk(pile, r);
        guards(pile, r);
        pile.finish(this::dug);
        vines(pile);
        for (int px = x - WIDE; px <= x + WIDE; px++) for (int pz = z - WIDE; pz <= z + WIDE; pz++) if (pond(px + 0.5, pz + 0.5) > 0)
            for (int y = dug(px, pz) + 1; y <= level; y++) { BlockState there = pile.get(px, y, pz); if (there == null || there.isAir()) pile.put(px, y, pz, WATER); }
        return pile.sorted();
    }

    private double rough(double px, double y, double pz, double size, int salt) {
        double k = y / size;
        int i = (int) Math.floor(k);
        double t = smooth(k - i);
        return 0.5 + 0.5 * (noise.at(px, pz, size, salt + 13 * (i & 63)) * (1 - t) + noise.at(px, pz, size, salt + 13 * (i + 1 & 63)) * t);
    }
    /** The middle of the hall at a height over its floor: each course has settled a little further out than the one below. */
    private double[] inside(double up, double d, double a) {
        double[] h = at(-half, 0);
        double out = lean * Math.pow(Math.max(0, up) / tall, 1.5);
        return new double[]{h[0] + out * Math.cos(fall) + d * Math.cos(a), h[1] + out * Math.sin(fall) + d * Math.sin(a)};
    }
    /** How far the logs stand from that middle. They run straight, so they draw in halfway up. */
    private double waist(double up) { double t = Math.clamp(up / tall, 0, 1), dx = low + (high * Math.cos(twist) - low) * t, dz = high * Math.sin(twist) * t; return Math.hypot(dx, dz); }
    private int floor(int k) { return (int) (tall * (k == 0 ? 0.29 : 0.5)); }
    private static double scale(int i) { return (i & 1) * Math.PI / 8 + 0.1; }

    private void frame(Masonry pile) {
        for (int up = -3; up <= tall + 2; up++) for (int hand = 0; hand < 2; hand++) for (int k = 0; k < logs; k++) {
            double t = (double) up / tall, a = 2 * Math.PI * (k + 0.5 * hand) / logs, b = a + (hand == 0 ? twist : -twist);
            if (t > (hand == 0 ? great[k] : light[k]) + (great[k] >= 1 ? 0.03 : 0)) continue;
            double[] m = inside(up, 0, 0);
            double from = low - hand, cx = m[0] + from * Math.cos(a) * (1 - t) + high * Math.cos(b) * t, cz = m[1] + from * Math.sin(a) * (1 - t) + high * Math.sin(b) * t, wide = hand == 0 ? 1.95 : 1.25;
            for (int px = (int) cx - 3; px <= cx + 3; px++) for (int pz = (int) cz - 3; pz <= cz + 3; pz++) {
                if (Math.hypot(px + 0.5 - cx, pz + 0.5 - cz) > wide + 0.5 * (rough(px, up, pz, 4, 6000) - 0.5)) continue;
                pile.put(px, hallFloor + up, pz, hand == 0 ? LOG : noise.hash(k, 3, 804) < 0.6 ? PALE : LOG);
            }
        }
    }

    /** Six skirts of shingle, each a ring of bowed scales that lift at the hem, come to a point, and have begun to drop. */
    private void skirts(Masonry pile) {
        double[] from = {0.125, 0.25, 0.38, 0.51, 0.635, 0.75}, deep = {21, 20, 18, 16, 14, 11}, flare = {17, 15, 13, 11, 9.5, 8};
        double size = tall / 88.0;
        for (int i = 0; i < 6; i++) {
            double yb = from[i] * tall, ht = deep[i] * size, fl = flare[i], wb = waist(yb), tuck = waist(Math.min(tall - 2, yb + ht)) - 0.3;
            for (int up = (int) yb; up <= yb + ht + 1; up++) {
                double[] m = inside(up, 0, 0);
                int reach = (int) (wb + fl) + 2;
                for (int px = (int) m[0] - reach; px <= m[0] + reach; px++) for (int pz = (int) m[1] - reach; pz <= m[1] + reach; pz++) {
                    double dx = px + 0.5 - m[0], dz = pz + 0.5 - m[1], q = Math.hypot(dx, dz);
                    if (q > reach || q < tuck - 4) continue;
                    double turn = (Math.atan2(dz, dx) - scale(i)) / (Math.PI / 4), k0 = Math.rint(turn), da = 2 * Math.abs(turn - k0);
                    int k = Math.floorMod((int) k0, 8);
                    double lift = 2.4 * Math.pow(Math.clamp((q - wb - 0.5 * fl) / (0.5 * fl), 0, 1), 2), yy = up - yb, t = Math.clamp((yy - lift) / ht, 0, 1);
                    double out = tuck + (wb + fl - tuck) * Math.pow(1 - t, 1.35) - 1.6 * da * da, wide = 1.12 * Math.pow(Math.clamp(1.9 * t + 0.1, 0, 1), 0.55);
                    if (lost[i][k] || q > out || q < out - 1.9 - t || yy < lift || yy > ht || da >= wide) continue;
                    double n = rough(px, up, pz, 5, 6200 + 100 * i);
                    if (slipped[i][k] && n + 0.25 * t < 0.45 || n < 0.17) continue;
                    pile.put(px, hallFloor + up, pz, da > wide - 0.17 || da < 0.06 ? DARK : rough(px, up, pz, 7, 6900) > 0.6 ? MOSS : noise.hash(px * 5L + up, pz, 805) < 0.3 ? PALE : PLANK);
                }
            }
            // Arms that hold each scale out from the logs.
            for (int k = 0; k < 8; k++) if (!lost[i][k]) for (int arm = 0; arm < 2; arm++) {
                double a = scale(i) + k * Math.PI / 4, up = yb + (arm == 0 ? 2.6 : 1.4), o = fl * (arm == 0 ? 0.45 : 0.8);
                double[] p = inside(up - 1, wb - 2, a), q = inside(up, wb + o, a);
                tube(pile, new double[]{p[0], hallFloor + up - 1, p[1]}, new double[]{q[0], hallFloor + up, q[1]}, 0.75, PALE, false);
            }
        }
    }

    /** Paper walls behind the logs, in frames; a few still have a light behind them. */
    private void paper(Masonry pile) {
        int[][] all = {{1, (int) (0.125 * tall)}, {floor(0), 7}, {floor(1), 6}};
        for (int n = 0; n < 3; n++) for (int up = all[n][0]; up < all[n][0] + all[n][1]; up++) {
            double[] m = inside(up, 0, 0);
            double at = waist(up) - 2.6;
            int reach = (int) at + 2;
            for (int px = (int) m[0] - reach; px <= m[0] + reach; px++) for (int pz = (int) m[1] - reach; pz <= m[1] + reach; pz++) {
                double q = Math.hypot(px + 0.5 - m[0], pz + 0.5 - m[1]), a = Math.atan2(pz + 0.5 - m[1], px + 0.5 - m[0]);
                if (Math.abs(q - at) > 0.75 || pile.get(px, hallFloor + up, pz) != null) continue;
                int pane = Math.floorMod((int) Math.floor(a / Math.PI * logs), 2 * logs);
                double one = noise.hash(pane, n, 806);
                boolean bar = (up - all[n][0]) % 4 == 0 || Math.abs(Math.IEEEremainder(a / Math.PI * logs, 1)) * q * Math.PI / logs < 0.5;
                if (one < 0.3 || apart(a, fall) < 0.9 || rough(px, up, pz, 4, 7300) < 0.33) continue;
                if (n == 0 && (apart(a, way) * q < 3 || apart(a, way + Math.PI) * q < 2) && up < 5) continue;
                pile.put(px, hallFloor + up, pz, bar ? PALE : one > 0.93 ? GLOW : PAPER);
            }
        }
    }

    /** Two floors that are left, and the stair that winds up to them along the wall. */
    private void floors(Masonry pile) {
        // It starts to the side of the door and turns away from where the wall is gone.
        double from = fall + Math.PI, hand = Math.signum(twist), slope = 0.42;
        double[] turn = new double[floor(1) + 2];
        for (int up = 1; up < turn.length; up++) turn[up] = turn[up - 1] + 1 / (slope * Math.max(5.5, waist(up) - 5));
        for (int n = 0; n < 2; n++) {
            int up = floor(n), reach = (int) waist(up);
            double lands = from + hand * turn[up];
            double[] m = inside(up, 0, 0);
            for (int px = (int) m[0] - reach; px <= m[0] + reach; px++) for (int pz = (int) m[1] - reach; pz <= m[1] + reach; pz++) {
                double q = Math.hypot(px + 0.5 - m[0], pz + 0.5 - m[1]), a = Math.atan2(pz + 0.5 - m[1], px + 0.5 - m[0]);
                if (q > waist(up) - 1 || pile.solid(px, hallFloor + up, pz)) continue;
                if (q > 5 && apart(a, lands) * q > 3 && (apart(a, fall) < 0.35 + 0.5 * noise.even(px, pz, 5, 807) || noise.even(px, pz, 4, 808 + n) > 0.8)) continue;
                pile.put(px, hallFloor + up, pz, Math.floorMod(px, 5) == 0 ? PALE.setValue(BlockStateProperties.AXIS, Direction.Axis.Z) : PLANK);
            }
        }
        List<int[]> steps = new ArrayList<>();
        for (int up = 1; up <= floor(1); up++) {
            double[] m = inside(up, 0, 0);
            double w = waist(up), in = Math.max(2, w - 6.4);
            for (double t = turn[up - 1] - 0.06; t <= turn[up] + 0.06; t += 0.03) for (double d = in; d < w - 3; d += 0.4) {
                double b = from + hand * t;
                steps.add(new int[]{(int) Math.floor(m[0] + d * Math.cos(b)), hallFloor + up, (int) Math.floor(m[1] + d * Math.sin(b))});
            }
        }
        for (int[] s : steps) for (int h = 1; h <= 4; h++) { BlockState there = pile.get(s[0], s[1] + h, s[2]); if (there != null) pile.put(s[0], s[1] + h, s[2], AIR); }
        for (int[] s : steps) { if (pile.get(s[0], s[1], s[2]) == null || !pile.solid(s[0], s[1], s[2]) ) pile.put(s[0], s[1], s[2], PLANK); if (!pile.solid(s[0], s[1] - 1, s[2]) && s[1] - 1 > hallFloor) pile.put(s[0], s[1] - 1, s[2], DARK); }
        // Nothing stands in the way of who comes in.
        for (int out = -1; out <= 1; out += 2) for (double d = low - 7; d < HALL + 1; d += 0.4) for (double off = -1.3; off <= 1.3; off += 0.4) {
            double[] p = at(-half + out * d, off);
            for (int h = 1; h <= 4; h++) { int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]); BlockState there = pile.get(px, hallFloor + h, pz); if (there != null && steps.stream().noneMatch(s -> s[0] == px && s[2] == pz)) pile.put(px, hallFloor + h, pz, AIR); }
        }
    }

    /** A round timber from one end to the other. @param bark whether it is a log with the grain along it */
    static void tube(Masonry pile, double[] a, double[] b, double wide, BlockState of, boolean bark) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        BlockState state = of.hasProperty(BlockStateProperties.AXIS) ? of.setValue(BlockStateProperties.AXIS, Math.abs(dy) > Math.max(Math.abs(dx), Math.abs(dz)) ? Direction.Axis.Y : Math.abs(dx) > Math.abs(dz) ? Direction.Axis.X : Direction.Axis.Z) : of;
        int w = (int) Math.ceil(wide);
        for (double t = 0; t <= length; t += 0.6) {
            double cx = a[0] + dx * t / length, cy = a[1] + dy * t / length, cz = a[2] + dz * t / length;
            for (int i = -w; i <= w; i++) for (int j = -w; j <= w; j++) for (int h = -w; h <= w; h++) {
                int px = (int) Math.floor(cx) + i, y = (int) Math.floor(cy) + h, pz = (int) Math.floor(cz) + j;
                double ex = px + 0.5 - cx, ey = y + 0.5 - cy, ez = pz + 0.5 - cz;
                if (Math.sqrt(ex * ex + ey * ey + ez * ez) <= wide) pile.put(px, y, pz, bark && Math.floorMod(px * 7 + y * 3 + pz * 5, 11) == 0 ? MOSS : state);
            }
        }
    }

    /** The side that gave: logs thrown out from the break like straws, and scales face down among them. */
    private void fallen(Masonry pile, RandomSource r) {
        double[] h = at(-half, 0);
        for (int n = 13 + r.nextInt(7); n > 0; n--) {
            double a = fall + 0.42 * r.nextGaussian(), d = 27 + 17 * r.nextDouble(), b = a + 0.7 * r.nextGaussian(), long_ = 11 + 15 * r.nextDouble();
            double ax = h[0] + d * Math.cos(a), az = h[1] + d * Math.sin(a), bx = ax + long_ * Math.cos(b), bz = az + long_ * Math.sin(b);
            if (aside(ax, az) < 6 || aside(bx, bz) < 6 || aside((ax + bx) / 2, (az + bz) / 2) < 6) continue;
            double ay = Math.max(level, dug((int) ax, (int) az)) + 1 + 2 * r.nextDouble(), by = Math.max(level - 1, dug((int) bx, (int) bz)) + 0.5 + r.nextDouble();
            tube(pile, new double[]{ax, ay, az}, new double[]{bx, by, bz}, 1.7, r.nextInt(4) == 0 ? PALE : LOG, true);
        }
        for (int n = 4 + r.nextInt(3); n > 0; n--) {
            double a = fall + 0.6 * r.nextGaussian(), d = 38 + 10 * r.nextDouble(), cx = h[0] + d * Math.cos(a), cz = h[1] + d * Math.sin(a), wide = 6 + 4 * r.nextDouble(), tilt = 0.15 + 0.5 * r.nextDouble(), to = r.nextDouble() * 2 * Math.PI;
            if (aside(cx, cz) < wide + 4) continue;
            int foot = Math.max(level, dug((int) cx, (int) cz)), w = (int) wide + 1;
            for (int i = -w; i <= w; i++) for (int j = -w; j <= w; j++) {
                double u = i * Math.cos(to) + j * Math.sin(to), v = -i * Math.sin(to) + j * Math.cos(to), k = Math.hypot(u / wide, v / (0.75 * wide));
                if (k > 1 - 0.25 * noise.even(cx + i, cz + j, 3, 809)) continue;
                int px = (int) Math.floor(cx) + i, pz = (int) Math.floor(cz) + j, y = foot + (int) Math.round(1 + tilt * (u + 0.7 * wide) + 2.4 * (1 - k * k) - 1);
                for (int e = 0; e < 2; e++) pile.put(px, y - e, pz, k > 0.85 ? DARK : noise.even(px, pz, 4, 810) > 0.55 ? MOSS : PLANK);
                if (k < 0.3) for (int y2 = y - 2; y2 > dug(px, pz); y2--) pile.put(px, y2, pz, PALE);
            }
        }
    }

    /** The empty footing: a ring of sockets, timber cut and stacked, two posts that were raised, and trees older than the wait. */
    private void empty(Masonry pile, RandomSource r) {
        double[] m = at(half, 0);
        int raised = r.nextInt(logs);
        for (int k = 0; k < logs; k++) {
            double a = way + 2 * Math.PI * (k + 0.5) / logs, cx = m[0] + (EMPTY - 5) * Math.cos(a), cz = m[1] + (EMPTY - 5) * Math.sin(a);
            if (aside(cx, cz) < 4) continue;
            for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) for (int up = 1; up <= 2; up++) {
                double q = Math.hypot(i, j);
                if (q < 2.4 && !(q < 1 && up > 0)) pile.put((int) Math.floor(cx) + i, emptyFloor + up, (int) Math.floor(cz) + j, noise.hash(i + (int) cx, j + (int) cz, 811) < 0.15 && up == 2 ? AIR : FOOT[(int) (4.9 * noise.hash(i + (int) cx, 7L * j + up + (int) cz, 812))]);
            }
            if (k == raised || k == (raised + 1) % logs) {
                double up = 11 + 9 * r.nextDouble();
                tube(pile, new double[]{cx, emptyFloor + 1, cz}, new double[]{cx + 0.4 * up * Math.cos(a + 1.9), emptyFloor + up, cz + 0.4 * up * Math.sin(a + 1.9)}, 1.3, PALE, false);
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            double v0 = side * (9.5 + 2 * r.nextDouble()), long_ = 15 + 5 * r.nextDouble();
            int many = 3 + r.nextInt(2);
            for (int row = 0; row < 3; row++) for (int i = 0; i < many - row; i++) {
                double v = v0 + (i - (many - 1 - row) / 2.0) * 3.3, u = half - long_ / 2 + 2 * r.nextDouble();
                double[] a = at(u, v), b = at(u + long_, v);
                tube(pile, new double[]{a[0], emptyFloor + 2.4 + 2.8 * row, a[1]}, new double[]{b[0], emptyFloor + 2.4 + 2.8 * row, b[1]}, 1.5, PALE, false);
            }
        }
        List<double[]> grown = new ArrayList<>();
        for (int n = 0; n < 80 && grown.size() < 6; n++) {
            double a = r.nextDouble() * 2 * Math.PI, d = grown.size() < 3 ? 17 + 8 * r.nextDouble() : EMPTY + 4 + 14 * r.nextDouble(), cx = m[0] + d * Math.cos(a), cz = m[1] + d * Math.sin(a);
            if (Math.abs(v(cx, cz) - winds(u(cx, cz))) < 10 || pond(cx, cz) > -6 || grown.stream().anyMatch(g -> Math.hypot(g[0] - cx, g[1] - cz) < 13)) continue;
            grown.add(new double[]{cx, cz});
            giant(pile, r, cx, cz, 40 + 24 * r.nextDouble(), 1.9 + 0.9 * r.nextDouble());
        }
        // Two more beside the hall that is left.
        double[] h = at(-half, 0);
        for (int side = -1; side <= 1; side += 2) { double a = way + Math.PI + side * (0.5 + 0.5 * r.nextDouble()), d = HALL + 9; giant(pile, r, h[0] + d * Math.cos(a), h[1] + d * Math.sin(a), 56 + 22 * r.nextDouble(), 2.5 + 0.7 * r.nextDouble()); }
    }

    /** A tree that has stood for centuries: roots over the stones, a bare bole, and boughs that droop in tiers. */
    void giant(Masonry pile, RandomSource r, double cx, double cz, double tall, double wide) {
        int foot = dug((int) Math.floor(cx), (int) Math.floor(cz));
        for (int k = 0; k < 8; k++) {
            double a = 0.785 * k + 0.4 * r.nextDouble(), d = wide * (1.9 + 1.4 * r.nextDouble()), ex = cx + d * Math.cos(a), ez = cz + d * Math.sin(a);
            tube(pile, new double[]{ex, dug((int) Math.floor(ex), (int) Math.floor(ez)), ez}, new double[]{cx, foot + 2.6 * wide, cz}, 0.9, TRUNK, true);
        }
        double[] tier = new double[(int) tall + 4];
        for (int up = 0; up < tier.length; up++) {
            double t = Math.clamp((up - 0.32 * tall) / (0.68 * tall), 0, 1);
            tier[up] = up < 0.32 * tall ? 0 : (1.2 + 0.125 * tall * (1 - t)) * (0.5 + 0.5 * Math.floorMod(-up, 4) / 3.0);
        }
        int w = (int) (2 + 0.13 * tall);
        for (int i = -w; i <= w; i++) for (int j = -w; j <= w; j++) for (int up = -1; up < tier.length; up++) {
            int px = (int) Math.floor(cx) + i, pz = (int) Math.floor(cz) + j;
            double q = Math.hypot(px + 0.5 - cx, pz + 0.5 - cz), bole = Math.max(0.7, wide * (1 - 0.8 * Math.max(0, up) / tall));
            if (q <= bole && up <= tall) pile.put(px, foot + up, pz, TRUNK);
            else if (up > 0 && q <= tier[up] * (0.75 + 0.35 * noise.hash(px * 3L + up, pz, 813)) && pile.get(px, foot + up, pz) == null) pile.put(px, foot + up, pz, LEAF);
        }
    }

    /** Boards over the pond, on piles that were there before any of it. */
    private void walk(Masonry pile, RandomSource r) {
        List<double[]> piles = new ArrayList<>();
        for (double u = -wideU - 4; u < wideU + 6; u += 9 + 3 * r.nextDouble()) { double[] p = at(u, winds(u)); piles.add(new double[]{p[0], p[1], (int) deck(u) - 1}); }
        for (int n = 6 + r.nextInt(5); n > 0; n--) {
            double[] p = at((r.nextDouble() - 0.5) * 1.6 * wideU, offV + (r.nextDouble() - 0.5) * 1.6 * wideV);
            if (pond(p[0], p[1]) > 4 && aside(p[0], p[1]) > 6) piles.add(new double[]{p[0], p[1], level + 1 + r.nextInt(8)});
        }
        for (double[] p : piles) for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
            int px = (int) Math.floor(p[0]) + i, pz = (int) Math.floor(p[1]) + j;
            if (Math.hypot(i, j) > 2.2 || pond(px, pz) < -5) continue;
            boolean road = aside(p[0], p[1]) < 2;
            for (int y = dug(px, pz) - 1; y <= p[2] - (road ? 0 : 2.5 * noise.hash(px, pz, 814)); y++) pile.put(px, y, pz, OLD[(int) (OLD.length * Math.min(0.999, 0.7 * rough(px, y, pz, 4, 7600) + 0.3 * noise.hash(px * 5L + y, pz, 815)))]);
            if (!road && Math.hypot(i, j) < 1.5 && noise.hash(px, pz, 816) > 0.7) for (int k = 0; k < 2; k++) pile.put(px, (int) p[2] + k, pz, BARS);
        }
        for (double u = -wideU - 12; u < wideU + 12; u += 0.4) for (double v = -2.6; v <= 2.6; v += 0.4) {
            double[] p = at(u, winds(u) + v);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), y = (int) Math.round(deck(u));
            if (dug(px, pz) >= y || Math.abs(v) > 1.4 && noise.even(px, pz, 3, 817) > 0.55) continue;
            pile.put(px, y, pz, noise.hash(px, pz, 818) < 0.15 ? MOSS : PLANK);
            if (Math.abs(v) < 0.5) pile.put(px, y - 1, pz, LOG.setValue(BlockStateProperties.AXIS, Math.abs(Math.cos(way)) > 0.7 ? Direction.Axis.X : Direction.Axis.Z));
        }
        // Stone lanterns by the way, one or two still kept.
        for (double u : new double[]{-half + HALL + 4, -wideU - 7, wideU + 8, half - EMPTY - 2, half + EMPTY + 2}) for (int side = -1; side <= 1; side += 2) {
            double[] p = at(u, winds(u) + side * 4.2);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (r.nextInt(4) == 0 || pond(px, pz) > -1) continue;
            lantern(pile, px, dug(px, pz) + 1, pz, r.nextInt(3) == 0);
        }
    }
    static void lantern(Masonry pile, int px, int y, int pz, boolean lit) {
        pile.put(px, y, pz, FOOT[0]);
        pile.put(px, y + 1, pz, named("mossy_cobblestone_wall"));
        pile.put(px, y + 2, pz, lit ? GLOW : FOOT[3]);
        pile.put(px, y + 3, pz, named("mossy_stone_brick_slab"));
    }

    private void vines(Masonry pile) {
        List<int[]> under = new ArrayList<>();
        pile.each((px, y, pz, state) -> { if ((state == PLANK || state == DARK || state == MOSS) && y > dug(px, pz) + 6 && noise.hash(px * 11L + y, pz, 819) < 0.05) under.add(new int[]{px, y, pz}); });
        under.sort(java.util.Comparator.<int[]>comparingInt(p -> p[0]).thenComparingInt(p -> p[2]).thenComparingInt(p -> p[1]));
        for (int[] p : under) {
            int long_ = 1 + (int) (6 * noise.hash(p[0], p[2] + 31L * p[1], 820)), n = 0;
            while (n < long_ && pile.get(p[0], p[1] - n - 1, p[2]) == null && p[1] - n - 1 > dug(p[0], p[2]) + 2) n++;
            for (int k = 1; k <= n; k++) pile.put(p[0], p[1] - k, p[2], named("pale_hanging_moss").setValue(net.minecraft.world.level.block.HangingMossBlock.TIP, k == n));
        }
    }

    /**
     * They are still at work on the move: carpenters with axes on the ground floor, archers on the first, the master above with the
     * hoard, and one giant of them by the timber on the empty footing. Someone rides the walk on what lives in these woods.
     */
    private void guards(Masonry pile, RandomSource r) {
        double[] g = inside(1, 9, fall + Math.PI + 1.2 * Math.signum(twist) + Math.PI);
        keepers(pile, g, hallFloor + 1, 4 + r.nextInt(2), 2, new int[]{3, 1, 0, 0});
        for (int k = 0; k < 2; k++) { double[] p = inside(floor(k), 0, 0); keepers(pile, p, hallFloor + floor(k) + 1, k == 0 ? 3 : 1, 1, k == 0 ? new int[]{1, 3, 0, 0} : new int[]{0, 0, 1, 0}); }
        double[] c = inside(floor(1), 3, fall + Math.PI);
        chest(pile, r, (int) Math.floor(c[0]), hallFloor + floor(1) + 1, (int) Math.floor(c[1]), "hoard");
        double[] e = at(half + 15, (r.nextBoolean() ? 1 : -1) * 5);
        keepers(pile, e, dug((int) Math.floor(e[0]), (int) Math.floor(e[1])) + 1, 1, 1, new int[]{0, 0, 0, 1});
        double[] s = at(-half + HALL + 8, winds(-half + HALL + 8) + 5);
        keepers(pile, s, dug((int) Math.floor(s[0]), (int) Math.floor(s[1])) + 1, 3, 2, new int[]{2, 2, 0, 0});
        if (mounts.isEmpty()) return;
        String animal = mounts.containsKey("elysium_mounts:elk") ? "elysium_mounts:elk" : mounts.keySet().stream().sorted().findFirst().orElseThrow();
        CompoundTag mount = Mounts.under(animal, WHOSE.standing("archer"), r);
        mount.putBoolean("PersistenceRequired", true);
        double[] p = at(wideU + 14, winds(wideU + 14));
        int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
        pile.live(px, dug(px, pz) + 1, pz, mount);
    }
    private static void keepers(Masonry pile, double[] p, int y, int all, int atOnce, int[] weights) { WHOSE.keepers(pile, (int) Math.floor(p[0]), y, (int) Math.floor(p[1]), all, atOnce, weights); }
}
