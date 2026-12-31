package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The capital of those who kept the vigil: nine leaves of stone, a hundred blocks high, cupped about a light the way two hands are about a
 * candle. The light grew. It scorched them from within, and most of them broke; those that fell lie outward, whole, like petals. What
 * was in the middle is an ember now. A stair clings to the inside, up to where they stood to look into it, and everybody who ever came left a candle.
 *
 * <p>The seed draws which leaves stand and how high, how each leans, and where the old world's pylons still show inside them.
 */
final class Veillaye extends Ruin {
    static final int WIDE = 96;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING, LEAVES = 9;
    private static final BlockState AIR = Masonry.AIR, SLATE = named("smooth_basalt"), GLOW = named("ochre_froglight"), GOLD = Blocks.GOLD_BLOCK.defaultBlockState();
    private static final BlockState[] STONE = {named("tuff_bricks"), named("tuff_bricks"), named("polished_tuff"), named("tuff_bricks"), named("tuff"), named("stone_bricks"), named("tuff_bricks")}, BURNT = {SLATE, SLATE, named("cyan_terracotta"), named("gray_terracotta")},
            RUST = {named("waxed_exposed_copper"), named("terracotta"), named("brown_terracotta")}, WORN = {named("andesite"), named("mossy_cobblestone"), named("tuff")};
    static final Kingdom WHOSE = Kingdom.named("veillaye");

    /** The way in, through the first leaf. */
    final double up;
    final int floor;
    private final int turn;
    private final double high, walk;
    private final double[] cut = new double[LEAVES], lean = new double[LEAVES], tall = new double[LEAVES];

    Veillaye(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, double up) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.up = up;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x5645494C4C41L);
        floor = base;
        turn = r.nextBoolean() ? 1 : -1;
        high = 88 + 12 * r.nextDouble();
        walk = 30 + 6 * r.nextDouble();
        for (int i = 0; i < LEAVES; i++) {
            tall[i] = high + 8 * Math.sin(2.1 * i);
            // The stair goes up over the first three past the door, so those still stand.
            int k = Math.floorMod(i * turn, LEAVES);
            double one = r.nextDouble();
            cut[i] = k >= 1 && k <= 3 ? 0.62 + 0.38 * r.nextDouble() : one < 0.45 ? 0.14 + 0.28 * r.nextDouble() : one < 0.6 ? 0.5 + 0.3 * r.nextDouble() : 1;
            lean[i] = cut[i] < 0.5 ? 8 * r.nextDouble() : 3 * r.nextDouble() - 1.5;
        }
        cut[Math.floorMod(2 * turn, LEAVES)] = 1;
        cut[Math.floorMod(6 * turn, LEAVES)] = 1;
    }

    // Shape --------------------------------------------------------------------------------------

    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(up) - v * Math.sin(up), z + 0.5 + u * Math.sin(up) + v * Math.cos(up)}; }
    double u(double cx, double cz) { return (cx - x - 0.5) * Math.cos(up) + (cz - z - 0.5) * Math.sin(up); }
    double v(double cx, double cz) { return -(cx - x - 0.5) * Math.sin(up) + (cz - z - 0.5) * Math.cos(up); }
    private int[] ring(double a, double q) { return new int[]{(int) Math.floor(x + 0.5 + q * Math.cos(a)), (int) Math.floor(z + 0.5 + q * Math.sin(a))}; }
    private double leaf(int i) { return up + i * 2 * Math.PI / LEAVES; }
    /** How far out a leaf's middle is at a share of its height, and half its width there. */
    private static double out(double t) { return 25 + 13 * Math.pow(Math.max(0, Math.sin(t * Math.PI * 0.92)), 0.9) - 22 * Math.pow(t, 2.6); }
    private static double half(double t) { return (9.6 * Math.pow(Math.max(0, Math.sin(Math.clamp(t * 0.8 + 0.2, 0, 1) * Math.PI)), 0.6) + 0.8) * (1 - 0.25 * t); }
    static BlockState masonry(Noise noise, int px, int y, int pz) { return STONE[(int) (noise.hash(px * 7L + y, pz * 5L - y, 1220) * STONE.length)]; }

    @Override double ground(int px, int pz, double natural) {
        double q = Math.hypot(px - x, pz - z);
        if (q > WIDE) return natural;
        double t = Math.clamp((q - 46) / 34, 0, 1);
        t = t * t * (3 - 2 * t);
        return Math.round(floor * (1 - t) + natural * t);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, q = Math.hypot(cx - x - 0.5, cz - z - 0.5), a = Math.atan2(cz - z - 0.5, cx - x - 0.5), mix = 0.45 * noise.hash(px, pz, 1221) + 0.55 * noise.even(px, pz, 7, 1222);
        if (q > 86) return null;
        // Glass and slag in the middle, cracked toward the leaves; ash about it, thinning.
        if (q < 17 + 2 * Math.cos(9 * a)) return q > 9 && Math.abs(Math.IEEEremainder(a - up + 0.1 * Math.sin(q), 2 * Math.PI / LEAVES)) * q < 0.6 && mix < 0.62 ? named("magma_block") : SLATE;
        double ash = 1.2 - q / 72;
        return mix < 0.62 * ash ? noise.hash(px, pz, 1223) < 0.5 ? named("tuff") : named("coarse_dirt") : mix < 0.8 * ash ? named("light_gray_terracotta") : null;
    }
    @Override double trees(int px, int pz) { return Math.clamp((Math.hypot(px - x, pz - z) - 84) / 10, 0, 1); }
    @Override boolean covers(int px, int pz) { return Math.hypot(px - x, pz - z) < 42; }
    @Override int summit() { return floor + 122; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < WIDE ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int[] approach() { return ring(up, 90); }

    // The stair: how high it is by the turn from the door, and how far out.
    private static final double FROM = 0.5, SLOPE = 0.62;
    private double climb(double round) { return (round - FROM) * 29 * SLOPE; }
    private double wide(double h) { return out(h / high) - 4.6; }
    private double top() { return FROM + walk / 29 / SLOPE; }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        int[] m = ring(up, 13), t = ring(up + turn * (top() + 0.12), wide(walk));
        all.put("ember", new int[]{m[0], floor + 1, m[1]});
        all.put("watch", new int[]{t[0], floor + (int) walk + 1, t[1]});
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        int n = 0;
        for (int i = 1; i < LEAVES && n < 2; i++) if (cut[i] < 0.5) { int[] p = ring(leaf(i) + 0.2, 60); all.add(find(p[0], p[1], from + "hall")); n++; }
        int[] a = ring(up + 0.35, 40), b = ring(up + Math.PI, 20);
        all.add(find(a[0], a[1], from + "pit"));
        all.add(find(b[0], b[1], "old_world"));
        return all;
    }
    @Override String plan() { StringBuilder s = new StringBuilder(); for (double c : cut) s.append(' ').append((int) (100 * c)); return "veillaye floor " + floor + " up " + (int) Math.toDegrees(up) + " high " + (int) high + " leaves" + s; }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x5045544CL);
        Masonry pile = new Masonry(base);
        for (int i = 0; i < LEAVES; i++) if (cut[i] < 0.5) petal(pile, i, r);
        for (int i = 0; i < LEAVES; i++) leaf(pile, i);
        pylons(pile);
        stair(pile, r);
        ember(pile, r);
        candles(pile, r);
        guards(pile, r);
        return pile.finish(this::dug);
    }

    private void leaf(Masonry pile, int i) {
        double c = Math.cos(leaf(i)), s = Math.sin(leaf(i));
        for (int px = x - 52; px <= x + 52; px++) for (int pz = z - 52; pz <= z + 52; pz++) {
            double cx = px + 0.5 - x - 0.5, cz = pz + 0.5 - z - 0.5, o = cx * c + cz * s, v = -cx * s + cz * c;
            if (o < 1 || Math.abs(v) > 12) continue;
            for (int h = -4; h <= tall[i] * cut[i]; h++) {
                double t = Math.clamp(h / tall[i], 0, 1), wide = half(t), deep = 3.4 - 1.7 * t;
                if (Math.abs(v) > wide) continue;
                double d = o - (out(t) + lean[i] * Math.pow(t, 1.5) - 3 * v * v / (wide * wide)), rib = Math.abs(v) < 0.9 ? 0.9 : 0, lip = Math.abs(Math.abs(v) - wide) < 1.1 ? 0.5 : 0;
                if (Math.abs(d) > deep / 2 + 0.5 + rib + lip) continue;
                int y = floor + h;
                if (cut[i] < 1 && h > tall[i] * cut[i] - 14 * noise.even(px, pz + 0.4 * h, 7, 1224 + i)) continue;
                // Tall slits either side of the rib, and in the first a way in, pointed like the leaf.
                if (Math.abs(Math.abs(v) - 0.46 * wide) < 0.75 && Math.floorMod(h - 6, 19) < 12 && t > 0.08 && t < 0.88) continue;
                if (i == 0 && h > 0 && h < 11 && Math.abs(v) < 3.6 * Math.pow(1 - h / 11.0, 0.6)) { pile.put(px, y, pz, AIR); continue; }
                BlockState state = d < 0.2 && 0.5 + 0.5 * (noise.even(px + h, pz - h, 6, 1240) - 0.2) > 0.62 * t + 0.18 ? BURNT[(int) (noise.hash(px + 3L * h, pz, 1241) * 4)] : d > 0.2 && noise.even(px + 0.6 * h, pz - 0.5 * h, 9, 1242) > 0.7 ? WORN[(int) (noise.hash(px, pz + 5L * h, 1243) * 3)] : masonry(noise, px, y, pz);
                if (cut[i] == 1 && h > tall[i] - 2.4 && noise.hash(px, pz + h, 1244) < 0.6) state = GOLD;
                pile.put(px, y, pz, state);
            }
        }
    }
    /** A leaf that came down outward, on its back, in two or three lengths. */
    private void petal(Masonry pile, int i, RandomSource r) {
        double a = leaf(i) + 0.12 * r.nextGaussian(), c = Math.cos(a), s = Math.sin(a), sunk = 1 + 2 * r.nextDouble(), end = 74 + 10 * r.nextDouble(), crack = 48 + 12 * r.nextDouble();
        for (int px = x - 88; px <= x + 88; px++) for (int pz = z - 88; pz <= z + 88; pz++) {
            double cx = px - x, cz = pz - z, o = cx * c + cz * s, v = -cx * s + cz * c;
            if (o < 32 || o > end || Math.abs(o - crack - 0.3 * v) < 1.6 + 0.8 * noise.even(px, pz, 4, 1245)) continue;
            double t = (o - 30) / (end - 28), wide = 9.5 * Math.pow(Math.max(0, Math.sin(Math.min(1, 0.25 + 0.75 * t) * Math.PI)), 0.6);
            if (Math.abs(v) > wide || Math.abs(v(px + 0.5, pz + 0.5)) < 5 && u(px + 0.5, pz + 0.5) > 0) continue;
            // It lies hollow side up, so its rims stand.
            double low = 5.5 * v * v / 81 - sunk + (o > crack ? 1.6 * Math.sin(crack) : 0);
            int g = dug(px, pz);
            for (int y = (int) Math.floor(g + low); y <= g + low + 2.6; y++) if (y > g - 2 && !(Math.abs(Math.abs(v) - 0.46 * wide) < 0.8 && Math.floorMod((int) o, 15) < 9)) pile.put(px, y, pz, y > g + low + 1.4 ? BURNT[(int) (noise.hash(px, pz + y, 1246) * 4)] : masonry(noise, px, y, pz));
        }
    }
    private void pylons(Masonry pile) {
        for (int i = 1; i < LEAVES; i += 3) {
            double a = leaf(i), end = 0.45 + 0.4 * noise.hash(i, seed, 1247);
            for (int g = -1; g <= 1; g += 2) for (double t = 0; t < end; t += 0.04) {
                double q = out(t) - 3.4, p = out(t + 0.04) - 3.4, w = 2.2 * g;
                Kigume.tube(pile, new double[]{x + 0.5 + q * Math.cos(a) - w * Math.sin(a), floor + t * high, z + 0.5 + q * Math.sin(a) + w * Math.cos(a)}, new double[]{x + 0.5 + p * Math.cos(a) - w * Math.sin(a), floor + (t + 0.04) * high, z + 0.5 + p * Math.sin(a) + w * Math.cos(a)}, 0.75, RUST[(int) (t * 25) % 3], false);
            }
        }
    }
    /** Steps on brackets, round the inside from the door to the third leaf, and a floor to stand on at the end. */
    private void stair(Masonry pile, RandomSource r) {
        for (int px = x - 46; px <= x + 46; px++) for (int pz = z - 46; pz <= z + 46; pz++) {
            double cx = px - x, cz = pz - z, q = Math.hypot(cx, cz), round = turn * Math.IEEEremainder(Math.atan2(cz, cx) - up, 2 * Math.PI);
            if (round < 0) round += 2 * Math.PI;
            if (round < FROM - 0.02 || round > top() + 0.3) continue;
            boolean landing = round > top();
            int h = (int) Math.floor(Math.min(walk, climb(round)));
            double off = q - wide(h);
            if (off < (landing ? -5 : -1.8) || off > 2.4 + 1.2) continue;
            int y = floor + h;
            pile.put(px, y, pz, masonry(noise, px, y, pz));
            for (int k = 1; k <= 4; k++) if (off < 2.2) pile.put(px, y + k, pz, AIR);
            // Under it a corbel, thinner the further from the wall.
            for (int k = 1; k <= 1 + (int) Math.max(0, 2.2 * (off + 2)); k++) if (y - k >= dug(px, pz) && (pile.get(px, y - k, pz) == null || pile.get(px, y - k, pz).isAir())) pile.put(px, y - k, pz, masonry(noise, px, y - k, pz));
            if (off < (landing ? -4 : -0.9) && noise.even(px, pz, 4, 1248) < 0.55) pile.put(px, y + 1, pz, named("tuff_brick_wall"));
        }
        double a = up + turn * (top() + 0.16);
        int[] p = ring(a, wide(walk) + 1), k = ring(a, wide(walk) - 1.5);
        chest(pile, r, p[0], floor + (int) walk + 1, p[1], "hoard");
        WHOSE.keepers(pile, k[0], floor + (int) walk + 1, k[1], 2, 1, new int[]{0, 2, 1, 0});
    }
    private void ember(Masonry pile, RandomSource r) {
        for (int px = x - 9; px <= x + 9; px++) for (int pz = z - 9; pz <= z + 9; pz++) {
            double q = Math.hypot(px - x, pz - z) + 0.8 * noise.at(px, pz, 4, 1249);
            for (int h = 1; h <= 9; h++) {
                double wide = 8.2 - 1.25 * h;
                if (q > wide) continue;
                pile.put(px, floor + h, pz, q < 2.4 && h > 2 && h < 7 || q < 1.2 ? GLOW : q > wide - 1.2 && noise.hash(px, pz + 3L * h, 1250) < 0.16 ? named("magma_block") : BURNT[(int) (noise.hash(px + h, pz, 1251) * 4)]);
            }
        }
    }
    /** @param lit whether one still burns */
    static BlockState candle(int many, boolean lit) { return Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, many).setValue(BlockStateProperties.LIT, lit); }
    private void candles(Masonry pile, RandomSource r) {
        for (int n = 0; n < 520; n++) {
            double q = 12 + 26 * Math.abs(r.nextGaussian()), a = r.nextInt(3) == 0 ? r.nextDouble() * 6.28 : up + 0.5 * r.nextGaussian();
            int[] p = ring(a, q);
            if (q > 82 || Math.abs(v(p[0], p[1])) < 1.6 && u(p[0], p[1]) > 0) continue;
            int y = dug(p[0], p[1]) + 1;
            while (pile.solid(p[0], y, p[1]) && y < floor + 9) y++;
            if (pile.get(p[0], y, p[1]) == null && (pile.solid(p[0], y - 1, p[1]) || y == dug(p[0], p[1]) + 1)) {
                if (r.nextInt(4) == 0 && pile.get(p[0], y + 1, p[1]) == null) { pile.put(p[0], y, p[1], named("calcite")); y++; }
                pile.put(p[0], y, p[1], candle(1 + r.nextInt(4), r.nextInt(14) == 0));
            }
        }
        // Trees that died toward it.
        for (int n = 0; n < 60; n++) {
            double q = 46 + 34 * r.nextDouble(), a = r.nextDouble() * 6.28;
            int[] p = ring(a, q);
            if (Math.abs(v(p[0], p[1])) < 7 && u(p[0], p[1]) > 0 || pile.get(p[0], dug(p[0], p[1]) + 1, p[1]) != null) continue;
            int g = dug(p[0], p[1]), tall = (int) ((4 + 9 * r.nextDouble()) * q / 70);
            Kigume.tube(pile, new double[]{p[0] + 0.5, g, p[1] + 0.5}, new double[]{p[0] + 0.5 + r.nextGaussian(), g + tall, p[1] + 0.5 + r.nextGaussian()}, 0.75, named("spruce_log"), false);
        }
    }
    /** Pilgrims, most of them turned to the ember. */
    private void guards(Masonry pile, RandomSource r) {
        stand(pile, up + Math.PI, 21, 4 + r.nextInt(2), 2, new int[]{3, 1, 0, 0});
        stand(pile, up - turn * 0.5, 44, 4, 2, new int[]{3, 1, 1, 0});
        stand(pile, up - turn * 1.4, 17, 1, 1, new int[]{0, 0, 0, 1});
        for (int s = -1; s <= 1; s += 2) { int[] f = ring(up + s * 0.17, 48); Guards.flag(pile, f[0], dug(f[0], f[1]) + 1, f[1], 6, WHOSE.colors, City.facing(up)); }
        int[] p = ring(up + turn * 0.13, 68), q = ring(up + turn * 0.13, 70);
        if (dug(p[0], p[1]) == dug(q[0], q[1]) && pile.get(p[0], dug(p[0], p[1]) + 1, p[1]) == null) { CompoundTag keeper = WHOSE.standing("fighter"); Guards.led(pile, r, p, q, dug(p[0], p[1]) + 1, keeper, "minecraft:fox"); }
    }
    private void stand(Masonry pile, double a, double q, int all, int atOnce, int[] weights) {
        int[] p = ring(a, q);
        WHOSE.keepers(pile, p[0], dug(p[0], p[1]) + 1, p[1], all, atOnce, weights);
    }
}
