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

/**
 * The capital of those who hid. Every family of the hollow had its own tower, as thin as it was high, with a dark hood to watch the others
 * from; when they made peace they strung walks of rope between them. They all stand about one mine, whose frame is older than any
 * tower. In the end the families went down it together and barred the door behind them. The bar has been broken since, from inside.
 *
 * <p>The seed draws the towers, which of them stand, lean or lie, who was on speaking terms, and how the mine runs.
 */
final class Bielden extends Ruin {
    static final int WIDE = 100;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING, PIT = 9;
    private static final BlockState AIR = Masonry.AIR, LOG = named("dark_oak_log"), BOARD = named("dark_oak_planks"), ROPE = named("spruce_planks"), MOSS = named("moss_block"), BARREL = Blocks.BARREL.defaultBlockState();
    private static final BlockState[] STONE = {named("cobblestone"), named("cobblestone"), named("mossy_cobblestone"), named("stone"), named("andesite"), named("cobblestone"), named("tuff")}, RUST = {named("waxed_exposed_copper"), named("terracotta"), named("brown_terracotta")},
            ROCK = {named("stone"), named("tuff"), named("cobblestone"), named("coal_ore"), named("stone")};
    static final Kingdom WHOSE = Kingdom.named("bielden");

    private enum Kind { WHOLE, STUMP, BARE, FELL }
    private record Tower(double px, double pz, double high, double wide, Kind kind, double leanX, double leanZ, double way) {}

    /** The way out of the pit. */
    final double up;
    final int floor;
    private final List<Tower> towers = new ArrayList<>();
    private final double drift, depth;

    Bielden(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, double up) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.up = up;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x42494C44454EL);
        floor = base;
        drift = 0.5 * (r.nextDouble() - 0.5);
        depth = 11 + 3 * r.nextDouble();
        // The first can be climbed. It is the widest, near the way in.
        double a0 = up + (r.nextBoolean() ? 1 : -1) * (0.5 + 0.25 * r.nextDouble());
        towers.add(new Tower(x + 0.5 + 40 * Math.cos(a0), z + 0.5 + 40 * Math.sin(a0), 40 + 6 * r.nextDouble(), 6.6, Kind.WHOLE, 0, 0, a0 + Math.PI));
        for (int n = 0; n < 4000 && towers.size() < 19; n++) {
            double a = r.nextDouble() * 2 * Math.PI, d = 27 + 59 * Math.sqrt(r.nextDouble()), px = x + 0.5 + d * Math.cos(a), pz = z + 0.5 + d * Math.sin(a), one = r.nextDouble();
            if (u(px, pz) > 0 && Math.abs(v(px, pz)) < 11 || towers.stream().anyMatch(t -> Math.hypot(t.px - px, t.pz - pz) < 12.5 + (t.wide > 5 ? 4 : 0))) continue;
            Kind kind = one < 0.42 ? Kind.WHOLE : one < 0.6 ? Kind.STUMP : one < 0.84 ? Kind.BARE : Kind.FELL;
            double high = (26 + 40 * Math.pow(r.nextDouble(), 1.3)) * (kind == Kind.STUMP ? 0.25 + 0.3 * r.nextDouble() : 1);
            towers.add(new Tower(px, pz, high, 2.9 + 1.2 * r.nextDouble(), kind, 0.06 * r.nextGaussian(), 0.06 * r.nextGaussian(), r.nextDouble() * 2 * Math.PI));
        }
    }

    // Shape --------------------------------------------------------------------------------------

    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(up) - v * Math.sin(up), z + 0.5 + u * Math.sin(up) + v * Math.cos(up)}; }
    double u(double cx, double cz) { return (cx - x - 0.5) * Math.cos(up) + (cz - z - 0.5) * Math.sin(up); }
    double v(double cx, double cz) { return -(cx - x - 0.5) * Math.sin(up) + (cz - z - 0.5) * Math.cos(up); }
    private int[] spot(double u, double v) { double[] p = at(u, v); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    static BlockState masonry(Noise noise, int px, int y, int pz) { return STONE[(int) (noise.hash(px * 7L + y, pz * 5L - y, 1180) * STONE.length)]; }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, u = u(cx, cz), v = v(cx, cz), q = Math.hypot(u, v);
        if (q > WIDE) return natural;
        double t = Math.clamp((q - 27) / 20, 0, 1), h = floor * (1 - t) + natural * t;
        for (Tower o : towers) { double d = Math.hypot(cx - o.px, cz - o.pz) - 1.8 * o.wide; if (d < 6 && q > 24) { double k = Math.clamp(d / 6, 0, 1); h = foot(o) * (1 - k) + h * k; } }
        double edge = 15.5 + 1.5 * noise.at(cx, cz, 11, 1181) + 1.2 * Math.cos(3 * Math.atan2(v, u) + drift * 9), pit = floor - PIT + Math.max(0, q - edge) * 2.4;
        // One goes down on the side toward the road.
        if (u > 0 && Math.abs(v) < 5.5) pit = Math.min(pit, floor - PIT + Math.max(0, u - 9) * 0.42 + Math.max(0, Math.abs(v) - 3) * 2);
        return Math.round(Math.min(h, pit));
    }
    private double foot(Tower t) { return floor(t.px, t.pz); }
    private int floor(double px, double pz) { double q = Math.hypot(px - x - 0.5, pz - z - 0.5), t = Math.clamp((q - 27) / 20, 0, 1); return (int) Math.round(floor * (1 - t) + land.applyAsDouble(px, pz) * t); }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, q = Math.hypot(cx - x - 0.5, cz - z - 0.5), mix = 0.5 * noise.hash(px, pz, 1182) + 0.5 * noise.even(px, pz, 6, 1183);
        if (q > 92) return null;
        if (q < 27) return dug(px, pz) < floor - 1 ? mix < 0.4 ? named("cobblestone") : mix < 0.55 ? named("coal_ore") : mix < 0.8 ? named("gravel") : named("tuff") : mix < 0.4 ? named("gravel") : null;
        return mix < 0.26 ? MOSS : mix < 0.36 ? named("podzol") : mix < 0.42 ? named("mossy_cobblestone") : null;
    }
    @Override double trees(int px, int pz) { double q = Math.hypot(px - x, pz - z); for (Tower t : towers) if (Math.hypot(px - t.px, pz - t.pz) < 9) return 0; return Math.clamp((q - 88) / 10, 0, 1); }
    @Override boolean covers(int px, int pz) { return Math.hypot(px - x, pz - z) < 27; }
    @Override int summit() { return floor + 112; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < WIDE ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int[] approach() { return spot(92, 0); }

    /** The mine's gallery: how far from the middle of the pit, and its floor there. */
    private double[] gallery(double d) { double turn = up + Math.PI + drift * Math.max(0, d - 16) / 30; return new double[]{x + 0.5 + d * Math.cos(turn), floor - PIT - Math.clamp((d - 20) / 2.6, 0, depth), z + 0.5 + d * Math.sin(turn)}; }
    private static final double END = 62;
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        Tower t = towers.getFirst();
        double[] m = gallery(END);
        all.put("pit", new int[]{x, floor - PIT + 1, z});
        all.put("last refuge", new int[]{(int) Math.floor(m[0]), (int) Math.floor(m[1]) + 1, (int) Math.floor(m[2])});
        all.put("lookout", new int[]{(int) Math.floor(t.px), (int) foot(t) + (int) t.high + 1, (int) Math.floor(t.pz)});
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        int[] a = spot(-8, 7), b = spot(4, -9);
        all.add(find(a[0], a[1], "old_world"));
        all.add(find(b[0], b[1], from + "pit"));
        int n = 0;
        for (Tower t : towers) if (t.kind != Kind.WHOLE && n < 2) { double d = 2.2 * t.wide + 2; all.add(find(t.px + d * Math.cos(t.way), t.pz + d * Math.sin(t.way), from + "hall")); n++; }
        return all;
    }
    @Override String plan() { return "bielden floor " + floor + " up " + (int) Math.toDegrees(up) + " towers " + towers.size() + " standing " + towers.stream().filter(t -> t.kind == Kind.WHOLE).count(); }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x544F57455253L);
        Masonry pile = new Masonry(base);
        for (int k = 1; k < towers.size(); k++) tower(pile, towers.get(k), r);
        walks(pile, r);
        lookout(pile, towers.getFirst(), r);
        frame(pile);
        mine(pile, r);
        guards(pile, r);
        return pile.finish(this::dug);
    }

    private void tower(Masonry pile, Tower t, RandomSource r) {
        int foot = (int) foot(t);
        if (t.kind == Kind.FELL) {
            shaft(pile, t.px, foot, t.pz, 5 + r.nextInt(4), t.wide, 0, 0, t.way, 1);
            for (int g = 0; g < 3; g++) {
                double d = 9 + 10 * g, c = Math.cos(t.way), s = Math.sin(t.way), ax = t.px + d * c, az = t.pz + d * s, bx = ax + 7.5 * c, bz = az + 7.5 * s;
                if (Math.hypot(bx - x, bz - z) < 24 || Math.hypot(bx - x, bz - z) > 96 || u(bx, bz) > 0 && Math.abs(v(bx, bz)) < 7) break;
                double wide = t.wide - 0.35 * g, ya = dug((int) ax, (int) az) + 0.4 * wide, yb = dug((int) bx, (int) bz) + 0.4 * wide;
                for (double k = 0; k <= 1; k += 0.05) for (int i = -5; i <= 5; i++) for (int h = -5; h <= 5; h++) {
                    double q = Math.hypot(i, h);
                    if (q > wide || q < wide - 1.5) continue;
                    int px = (int) Math.floor(ax + (bx - ax) * k - i * s), pz = (int) Math.floor(az + (bz - az) * k + i * c), y = (int) Math.floor(ya + (yb - ya) * k + h);
                    if (y > dug(px, pz) - 2 && noise.even(px + y, pz - y, 4, 1184) < 0.68) pile.put(px, y, pz, masonry(noise, px, y, pz));
                }
            }
            return;
        }
        shaft(pile, t.px, foot, t.pz, t.high, t.wide, t.leanX, t.leanZ, t.way, t.kind == Kind.WHOLE ? 0 : 1);
        if (t.kind == Kind.WHOLE) hood(pile, t.px + t.leanX * t.high, (int) (foot + t.high), t.pz + t.leanZ * t.high, t.wide * 0.85, r, false);
    }
    /** @param broken how much its head is gone, 0 or 1 */
    private void shaft(Masonry pile, double cx, int foot, double cz, double high, double wide, double leanX, double leanZ, double way, double broken) {
        for (int y = foot - 4; y <= foot + high; y++) {
            double h = Math.max(0, y - foot), k = h / Math.max(26, high), side = wide * (1.75 - 0.95 * Math.pow(k, 0.6)), mx = cx + leanX * h, mz = cz + leanZ * h;
            int n = (int) side + 2;
            for (int px = (int) mx - n; px <= mx + n; px++) for (int pz = (int) mz - n; pz <= mz + n; pz++) {
                double dx = px + 0.5 - mx, dz = pz + 0.5 - mz, q = Math.hypot(dx, dz), away = Math.abs(Math.IEEEremainder(Math.atan2(dz, dx) - way, 2 * Math.PI)) * q;
                if (q > side + 0.3 * noise.even(px, pz + y, 3, 1185) || y > foot + high - broken * 6 * noise.even(px, pz, 3, 1186)) continue;
                BlockState state = masonry(noise, px, y, pz);
                if (y > foot && q < side - 1.6) state = AIR;
                else if (y > foot && y <= foot + 3 && away < 1.2) state = AIR;
                else if (h > 6 && Math.floorMod((int) h, 9) < 2 && Math.abs(Math.IEEEremainder(Math.atan2(dz, dx) - way - h * 0.3, 2 * Math.PI)) * q < 0.6) state = AIR;
                else if (noise.hash(px * 3L + y, pz, 1187) < 0.12 && noise.even(px, pz, 9, 1188) > 0.4) state = MOSS;
                pile.put(px, y, pz, state);
            }
        }
    }
    /** A dark pointed cap, wider than what it stands on, with slots to look out of. */
    static void hood(Masonry pile, double cx, int foot, double cz, double wide, RandomSource r, boolean open) {
        double out = wide + 2.1, high = 9 + 2 * wide, turn = r.nextDouble() * 2;
        int n = (int) out + 3;
        for (int px = (int) cx - n; px <= cx + n; px++) for (int pz = (int) cz - n; pz <= cz + n; pz++) {
            double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, q = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
            for (int h = -4; h <= 5 + high; h++) {
                BlockState state = null;
                if (h < 0) { if (Math.abs(q - (out - 0.55 * -h)) < 0.8 && Math.abs(Math.IEEEremainder(a - turn, Math.PI / 3)) * q < 0.7) state = LOG; }
                else if (h == 0) state = q < out && !(open && q < wide - 0.5) ? BOARD : null;
                else if (h <= 5) {
                    if (q < out && q > out - 1.15) state = (h == 3 || h == 4) && Math.abs(Math.IEEEremainder(a - turn - 0.4, Math.PI * 0.4)) * q < 1 ? AIR : h == 1 || h == 5 ? LOG : BOARD;
                    else if (q < out) state = AIR;
                } else {
                    double side = (out + 1) * Math.pow(1 - (h - 5) / high, 0.8);
                    if (q < side) state = q < side - 1.5 && h < high ? AIR : r.nextInt(8) == 0 ? MOSS : r.nextInt(4) == 0 ? LOG : BOARD;
                }
                if (state != null) pile.put(px, foot + h, pz, state);
            }
        }
    }
    /** The one that can be climbed: a stair inside the wall, and the lamp they kept lit. */
    private void lookout(Masonry pile, Tower t, RandomSource r) {
        int foot = (int) foot(t), high = (int) t.high;
        double inner = t.wide - 1.6, rise = 0.62 * (inner - 1.1), from = t.way - 0.5 - high / rise;
        for (int px = (int) t.px - 11; px <= t.px + 11; px++) for (int pz = (int) t.pz - 11; pz <= t.pz + 11; pz++) {
            double dx = px + 0.5 - t.px, dz = pz + 0.5 - t.pz, q = Math.hypot(dx, dz), a = Math.atan2(dz, dx), round = a - from;
            round -= 2 * Math.PI * Math.floor(round / (2 * Math.PI));
            for (int y = foot - 4; y <= foot + high; y++) {
                double h = y - foot, wide = t.wide + 2.6 * Math.exp(-Math.max(0, h) / 5);
                if (q > wide) continue;
                BlockState state;
                if (h <= 0) state = masonry(noise, px, y, pz);
                else if (q > inner) state = h <= 3 && Math.abs(Math.IEEEremainder(a - t.way, 2 * Math.PI)) * q < 1.5 || Math.floorMod((int) h, 9) > 6 && Math.abs(Math.IEEEremainder(a - t.way - 0.25 * h, 2 * Math.PI)) * q < 0.7 ? AIR : masonry(noise, px, y, pz);
                else {
                    boolean step = false;
                    for (double c = round * rise; c < high + 1; c += 2 * Math.PI * rise) if (q > inner - 2.6 && h <= Math.min(c, high) && h > c - 1.6) step = true;
                    state = step ? BOARD : AIR;
                }
                pile.put(px, y, pz, state);
            }
        }
        hood(pile, t.px, foot + high, t.pz, t.wide, r, true);
        // Its floor, but for where the stair comes through; the last steps are above that.
        for (int px = (int) t.px - 7; px <= t.px + 7; px++) for (int pz = (int) t.pz - 7; pz <= t.pz + 7; pz++) {
            double q = Math.hypot(px + 0.5 - t.px, pz + 0.5 - t.pz);
            if (q < inner - 2.4) pile.put(px, foot + high, pz, BOARD);
        }
        int mx = (int) Math.floor(t.px), mz = (int) Math.floor(t.pz), top = foot + high;
        pile.put(mx + 1, top + 1, mz, LOG);
        pile.put(mx + 1, top + 2, mz, named("lantern"));
        chest(pile, r, mx - 1, top + 1, mz, "store");
        WHOSE.keepers(pile, mx, foot + 1, mz, 3, 1, new int[]{2, 2, 0, 0});
    }

    /** Walks of plank hung from tower to tower. Most of them have come down. */
    private void walks(Masonry pile, RandomSource r) {
        int all = 0;
        for (int i = 1; i < towers.size(); i++) for (int j = i + 1; j < towers.size(); j++) {
            Tower a = towers.get(i), b = towers.get(j);
            double d = Math.hypot(a.px - b.px, a.pz - b.pz);
            if (d > 27 || a.kind == Kind.FELL || b.kind == Kind.FELL || all > 9) continue;
            double ya = foot(a) + 0.5 * a.high, yb = foot(b) + 0.5 * b.high;
            if (Math.abs(ya - yb) > 14 || Math.min(a.high, b.high) < 18) continue;
            boolean whole = all++ % 3 == 0;
            double stop = whole ? 1 : 0.35 + 0.2 * r.nextDouble();
            for (double t = 0; t <= stop; t += 0.4 / d) for (double o = -0.7; o <= 0.8; o += 1.4) {
                double y = ya + (yb - ya) * t - (whole ? 8 * t * (1 - t) : 12 * t * t), h = 0.5;
                double px = a.px + a.leanX * h * a.high + (b.px + b.leanX * h * b.high - a.px - a.leanX * h * a.high) * t + o * (b.pz - a.pz) / d, pz = a.pz + a.leanZ * h * a.high + (b.pz + b.leanZ * h * b.high - a.pz - a.leanZ * h * a.high) * t - o * (b.px - a.px) / d;
                int ix = (int) Math.floor(px), iy = (int) Math.floor(y), iz = (int) Math.floor(pz);
                if (pile.get(ix, iy, iz) == null) pile.put(ix, iy, iz, ROPE);
            }
        }
    }

    /** The frame over the shaft, of the old world: four legs drawn together, their braces, and the wheel. */
    private void frame(Masonry pile) {
        double top = floor + 38;
        double[][] foot = {{-11, -10}, {11, -10}, {11, 10}, {-11, 10}};
        double[][][] leg = new double[4][2][];
        for (int k = 0; k < 4; k++) {
            double[] p = at(foot[k][0], foot[k][1]), q = at(foot[k][0] * 0.25 - 2, foot[k][1] * 0.25);
            leg[k][0] = new double[]{p[0], floor - PIT - 1, p[1]};
            leg[k][1] = new double[]{q[0], top, q[1]};
            Kigume.tube(pile, leg[k][0], leg[k][1], 1.15, RUST[k % 2], false);
        }
        for (double t : new double[]{0.27, 0.5, 0.72, 0.99}) for (int k = 0; k < 4; k++) {
            if (t == 0.5 && k == 1) continue;
            double[] a = mix(leg[k], t), b = mix(leg[(k + 1) % 4], t);
            Kigume.tube(pile, a, b, 0.75, RUST[(k + 1) % 3], false);
            if (t < 0.7 && k % 2 == 0) Kigume.tube(pile, a, mix(leg[(k + 1) % 4], t + 0.22), 0.7, RUST[k % 3], false);
        }
        double[] stay = at(27, 5), head = at(1, 0);
        Kigume.tube(pile, new double[]{stay[0], dug((int) stay[0], (int) stay[1]) - 1, stay[1]}, new double[]{head[0], top - 1, head[1]}, 1, RUST[2], false);
        double[] hub = at(-2, 0);
        for (double t = 0; t < 2 * Math.PI; t += 0.1) for (double q = 0; q <= 5.6; q += 0.5) if (q > 4.7 || Math.abs(Math.IEEEremainder(t, Math.PI / 3)) * q < 0.4) {
            double[] p = at(-2 + q * Math.cos(t), 0);
            pile.put((int) Math.floor(p[0]), (int) Math.floor(top + 4 + q * Math.sin(t)), (int) Math.floor(p[1]), RUST[q > 4.7 ? 0 : 1]);
        }
        // The rope still hangs from it, most of the way.
        for (int y = (int) top - 1; y > floor + 2; y--) pile.put((int) Math.floor(hub[0]), y, (int) Math.floor(hub[1]), named("iron_chain"));
    }
    private static double[] mix(double[][] line, double t) { return new double[]{line[0][0] + (line[1][0] - line[0][0]) * t, line[0][1] + (line[1][1] - line[0][1]) * t, line[0][2] + (line[1][2] - line[0][2]) * t}; }

    /** A gallery into the hill, barred with iron and timber, and at its end the hall where they waited. */
    private void mine(Masonry pile, RandomSource r) {
        java.util.Map<Long, Integer> open = new java.util.HashMap<>();
        for (int pass = 0; pass < 2; pass++) for (double d = 13; d <= END + 12; d += 0.5) {
            double[] m = gallery(Math.min(d, END));
            double e = d - END, wide = d < END - 8 ? 2.6 : 11 * Math.sqrt(Math.max(0, 1 - e * e / 150)), high = d < END - 8 ? 4 : 7.5;
            if (d > END) { double[] a = gallery(END), b = gallery(END - 1); m = new double[]{a[0] + (a[0] - b[0]) * e, a[1], a[2] + (a[2] - b[2]) * e}; }
            double shell = pass == 0 ? 1.8 : 0;
            int n = (int) (wide + shell) + 2;
            for (int px = (int) m[0] - n; px <= m[0] + n; px++) for (int pz = (int) m[2] - n; pz <= m[2] + n; pz++) {
                double q = Math.hypot(px + 0.5 - m[0], pz + 0.5 - m[2]);
                if (q > wide + shell) continue;
                double roof = high * Math.sqrt(Math.max(0, 1 - Math.pow(q / (wide + shell), 2.6))) + shell;
                int f = (int) Math.floor(m[1]);
                for (int y = f - (pass == 0 ? 1 : 0); y <= f + roof; y++) {
                    // Outside, in the pit, there is nothing to line.
                    if (y > dug(px, pz) + (d < 19 ? 0 : -1) && pass == 0 && d > 19) continue;
                    if (pass == 0) { if (y <= dug(px, pz)) pile.put(px, y, pz, ROCK[(int) (noise.hash(px * 3L + y, pz * 5L, 1189) * ROCK.length)]); }
                    else if (y > f && y <= f + roof) pile.put(px, y, pz, AIR);
                }
            }
        }
        // Props along the gallery.
        for (double d = 22; d < END - 9; d += 6) {
            double[] m = gallery(d), b = gallery(d + 1);
            double c = b[0] - m[0], s = b[2] - m[2];
            int f = (int) Math.floor(m[1]);
            for (double w = -2.6; w <= 2.6; w += 0.4) {
                int px = (int) Math.floor(m[0] - w * s), pz = (int) Math.floor(m[2] + w * c);
                if (Math.abs(w) > 2.1) for (int y = f + 1; y <= f + 3; y++) pile.put(px, y, pz, LOG);
                else if (pile.get(px, f + 4, pz) == AIR) pile.put(px, f + 4, pz, LOG);
            }
        }
        // The door: iron and timber across the mouth, and the hole that was broken in it.
        double[] m = gallery(20.5), b = gallery(21.5);
        double c = b[0] - m[0], s = b[2] - m[2];
        int f = (int) Math.floor(m[1]);
        for (double w = -3; w <= 3; w += 0.4) for (int y = f + 1; y <= f + 4; y++) {
            if (w > -0.6 && w < 1.8 && y < f + 4) continue;
            int px = (int) Math.floor(m[0] - w * s), pz = (int) Math.floor(m[2] + w * c);
            if (pile.get(px, y, pz) == AIR) pile.put(px, y, pz, (y - f) % 2 == 0 ? Blocks.IRON_BLOCK.defaultBlockState() : BOARD);
        }
        for (int k = 0; k < 6; k++) { int[] p = spot(-11 + 5 * r.nextDouble(), 5 * (r.nextDouble() - 0.5)); int y = dug(p[0], p[1]) + 1; if (pile.get(p[0], y, p[1]) == null) pile.put(p[0], y, p[1], r.nextBoolean() ? BOARD : named("iron_bars")); }
        // Beds in a ring, family by family, each with its own color; and what they had left.
        double[] h = gallery(END);
        f = (int) Math.floor(h[1]);
        String[] dyes = {"brown_carpet", "gray_carpet", "green_carpet", "red_carpet", "white_carpet"};
        for (int k = 0; k < 24; k++) {
            double a = k * Math.PI / 12, q = 7.6 + 0.8 * (k % 2);
            int px = (int) Math.floor(h[0] + q * Math.cos(a)), pz = (int) Math.floor(h[2] + q * Math.sin(a));
            if (pile.get(px, f + 1, pz) != AIR || Math.abs(Math.IEEEremainder(a - Math.atan2(gallery(20)[2] - h[2], gallery(20)[0] - h[0]), 2 * Math.PI)) < 0.45) continue;
            if (k % 7 == 3) store(pile, r, px, f + 1, pz, BARREL, "barrel", "elysium_atlas:chests/court/store");
            else pile.put(px, f + 1, pz, k % 7 == 5 ? named("candle") : named(dyes[k / 5]));
        }
        int hx = (int) Math.floor(h[0]), hz = (int) Math.floor(h[2]);
        chest(pile, r, hx + 1, f + 1, hz + 1, "hoard");
        WHOSE.keepers(pile, hx, f + 1, hz, 4, 2, new int[]{3, 1, 1, 0});
    }

    /** Miners. They come up as far as the pit, and go back before it is light. */
    private void guards(Masonry pile, RandomSource r) {
        int[] a = spot(3, 5), b = spot(38, 4), c = spot(-2, -8);
        WHOSE.keepers(pile, a[0], dug(a[0], a[1]) + 1, a[1], 4 + r.nextInt(2), 2, new int[]{3, 1, 0, 0});
        WHOSE.keepers(pile, b[0], dug(b[0], b[1]) + 1, b[1], 3, 2, new int[]{2, 1, 1, 0});
        WHOSE.keepers(pile, c[0], dug(c[0], c[1]) + 1, c[1], 1, 1, new int[]{0, 0, 0, 1});
        for (int s = -1; s <= 1; s += 2) { int[] f = spot(33, 7.5 * s); Guards.flag(pile, f[0], dug(f[0], f[1]) + 1, f[1], 5, WHOSE.colors, City.facing(up)); }
        for (int k = 0; k < 90; k++) {
            int[] p = spot(26 * r.nextGaussian(), 26 * r.nextGaussian());
            int y = dug(p[0], p[1]) + 1;
            if (u(p[0], p[1]) > 0 && Math.abs(v(p[0], p[1])) < 5 || pile.get(p[0], y, p[1]) != null) continue;
            pile.put(p[0], y, p[1], masonry(noise, p[0], y, p[1]));
        }
    }
}
