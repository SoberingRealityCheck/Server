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
 * The capital of the salt kings: half a ring of great ribs that curl over the tombs of all who ruled, in rows on sunken steps with their
 * lids pushed off, and a stair in the middle down to the first of them. A vault of salt once hung between the ribs. The rare rain
 * has taken most of it, run down the ribs and set again. An old conveyor of the salt works leans on them, stiff with crust.
 *
 * <p>The seed draws the ribs, how far each still reaches, which tombs are open, and on which side the old works lie.
 */
final class Gatsaga extends Ruin {
    static final int WIDE = 100;
    static final double REACH = 62;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING, DOWN = 13;
    private static final BlockState AIR = Masonry.AIR, SALT = named("calcite"), STONE = named("polished_diorite"), LID = named("smooth_quartz_slab"), POWDER = named("white_concrete_powder"), BONE = named("bone_block"),
            RUST = named("waxed_exposed_copper"), RUSTED = named("waxed_weathered_copper"), OLD = named("brown_terracotta"), CANDLE = named("white_candle").setValue(BlockStateProperties.LIT, true);
    static final BlockState[] MIX = {named("calcite"), named("calcite"), named("diorite"), named("polished_diorite"), named("calcite")};
    static final Kingdom WHOSE = Kingdom.named("gatsaga");

    /** The way its avenue comes in: the ribs stand on the other side. */
    final double way;
    private final double start;
    private final int ribs, floor, side;
    private final double[] stands, inner;
    private final Map<String, Integer> mounts;

    Gatsaga(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, double way, Map<String, Integer> mounts) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.way = way;
        this.mounts = mounts;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x47415453414741L);
        floor = base + 1;
        side = r.nextBoolean() ? 1 : -1;
        start = r.nextDouble() * 6;
        ribs = 12 + 2 * r.nextInt(2);
        stands = new double[ribs];
        inner = new double[ribs];
        for (int k = 0; k < ribs; k++) {
            stands[k] = r.nextInt(3) == 0 ? 0.25 + 0.4 * r.nextDouble() : 0.85 + 0.18 * r.nextDouble();
            inner[k] = r.nextInt(5) < 2 ? 0 : 0.35 + 0.65 * r.nextDouble();
        }
    }

    // Shape --------------------------------------------------------------------------------------

    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(way) - v * Math.sin(way), z + 0.5 + u * Math.sin(way) + v * Math.cos(way)}; }
    double u(double cx, double cz) { return (cx - x - 0.5) * Math.cos(way) + (cz - z - 0.5) * Math.sin(way); }
    double v(double cx, double cz) { return -(cx - x - 0.5) * Math.sin(way) + (cz - z - 0.5) * Math.cos(way); }
    private double from(int px, int pz) { return Math.hypot(px - x, pz - z); }
    private static double smooth(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    /** Steps down to the middle. */
    private static int sunk(double q) { return q < 17 ? 3 : q < 25 ? 2 : q < 34 ? 1 : 0; }
    private double bearing(int k) {
        double t = k - (ribs - 1) / 2.0;
        // The avenue goes on between the two in the middle.
        return way + Math.PI + t * (Math.PI - 0.34) / (ribs - 1) + Math.signum(t) * 0.045;
    }

    @Override double ground(int px, int pz, double natural) {
        double q = from(px, pz);
        if (q > WIDE) return natural;
        double t = smooth((q - REACH) / 24);
        return Math.round((floor - sunk(q)) * (1 - t) + natural * t);
    }
    @Override BlockState cover(int px, int pz) {
        double q = from(px, pz);
        if (q > REACH + 14) return null;
        double mix = noise.hash(px, pz, 851);
        if (q < 44) return mix < 0.3 ? SALT : mix < 0.55 ? STONE : mix < 0.85 ? MIX[2] : POWDER;
        return q > REACH && mix < (q - REACH) / 14 ? null : plates(noise, px, pz);
    }
    /** A crust of salt that has dried in plates, with darker seams between them. */
    static BlockState plates(Noise noise, int px, int pz) {
        int size = 9, cx = Math.floorDiv(px, size), cz = Math.floorDiv(pz, size);
        double near = 1e9, next = 1e9;
        for (int i = cx - 1; i <= cx + 1; i++) for (int j = cz - 1; j <= cz + 1; j++) {
            double d = Math.hypot((i + noise.hash(i, j, 852)) * size - px, (j + noise.hash(i, j, 853)) * size - pz);
            if (d < near) { next = near; near = d; } else next = Math.min(next, d);
        }
        double mix = noise.hash(px, pz, 854);
        return next - near < 1 ? mix < 0.6 ? MIX[2] : named("light_gray_concrete_powder") : mix < 0.6 ? POWDER : SALT;
    }
    @Override double trees(int px, int pz) { return Math.clamp((from(px, pz) - REACH - 6) / 10, 0, 1); }
    @Override boolean covers(int px, int pz) { return from(px, pz) < REACH + 4; }
    @Override int summit() { return floor + 76; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < WIDE ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int[] approach() { double[] p = at(REACH + 12, 0); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        double[] t = at(13, 0), v = at(9, 0), b = at(-REACH, 0);
        all.put("tombs", new int[]{(int) Math.floor(t[0]), floor - 2, (int) Math.floor(t[1])});
        all.put("first tomb", new int[]{(int) Math.floor(v[0]), floor - 2 - DOWN, (int) Math.floor(v[1])});
        all.put("behind the ribs", new int[]{(int) Math.floor(b[0]), floor + 1, (int) Math.floor(b[1])});
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        double[] a = at(14, 6 * side), b = at(-20, 12 * side), c = at(-30, -30 * side), d = at(24, 62 * side);
        all.add(find(a[0], a[1], from + "pit"));
        all.add(find(b[0], b[1], from + "hall"));
        all.add(find(c[0], c[1], from + "hall"));
        all.add(find(d[0], d[1], "old_world"));
        return all;
    }
    @Override String plan() { return "gatsaga floor " + floor + " runs " + (int) Math.toDegrees(way) + " ribs " + ribs + " rides " + mounts.keySet(); }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x53414C54L);
        Masonry pile = new Masonry(base);
        fallen(pile, r);
        double size = 0.94 + 0.12 * r.nextDouble();
        for (int k = 0; k < ribs; k++) {
            double b = bearing(k), tall = Math.pow(Math.max(0.05, Math.cos(b - way - Math.PI)), 0.6);
            rib(pile, noise, x + 0.5, floor, z + 0.5, b, 50, (27 + 43 * tall) * size, stands[k], 2.7, 0.62, r);
            if (inner[k] > 0 && k != ribs / 2 - 1) rib(pile, noise, x + 0.5, floor, z + 0.5, b + Math.PI / 2 / ribs, 36, 13 + 22 * tall, inner[k], 1.8, 0.42, r);
        }
        web(pile, size);
        works(pile);
        tombs(pile, r);
        avenue(pile, r);
        first(pile, r);
        guards(pile, r);
        return pile.finish(this::dug);
    }

    static BlockState salt(Noise noise, int px, int y, int pz) { return MIX[(int) (noise.hash(px * 7L + y, pz * 3L - y, 855) * MIX.length)]; }

    /**
     * One rib, which starts upright and curls in over the middle. Salt has run down it and set in thorns.
     * @param b the way it stands from the middle  @param reach how far out  @param high its crown over the ground  @param cut how much of its length still stands  @param lean how far in it comes, as a share of reach
     */
    static void rib(Masonry pile, Noise noise, double cx, int foot, double cz, double b, double reach, double high, double cut, double thick, double lean, RandomSource r) {
        double end = Math.min(cut, 1), step = 0.6 / (reach + high);
        List<int[]> drips = new ArrayList<>();
        for (double t = -3 / high; t <= end; t += step) {
            double in = Math.max(0, t), d = reach * (1 - lean * Math.pow(in, 2.1)), up = t < 0 ? t * high : high * Math.sin(in * Math.PI / 2 * 0.98);
            double px = cx + d * Math.cos(b), pz = cz + d * Math.sin(b), w = thick * (1 - 0.62 * in) * (1 + 0.35 * Math.exp(-in * 14)) * (1 - 0.18 * Math.abs(Math.sin(in * 21)));
            // Where it broke it ends in a splinter.
            if (cut < 0.98) w *= Math.min(1, 0.35 + (end - t) / 0.12);
            ball(pile, noise, px, foot + up, pz, w);
            if (thick > 2.4 && in > 0.25 && r.nextInt(9) == 0) drips.add(new int[]{(int) Math.floor(px + 1.2 * r.nextGaussian()), (int) (foot + up), (int) Math.floor(pz + 1.2 * r.nextGaussian()), 3 + r.nextInt(7)});
        }
        for (int[] p : drips) for (int k = 0; k < p[3]; k++) { BlockState there = pile.get(p[0], p[1] - k, p[2]); if (there == null) pile.put(p[0], p[1] - k, p[2], k == p[3] - 1 ? named("diorite_wall") : SALT); }
    }
    private static void ball(Masonry pile, Noise noise, double cx, double cy, double cz, double w) {
        int n = (int) Math.ceil(w);
        for (int i = -n; i <= n; i++) for (int j = -n; j <= n; j++) for (int h = -n; h <= n; h++) {
            int px = (int) Math.floor(cx) + i, y = (int) Math.floor(cy) + h, pz = (int) Math.floor(cz) + j;
            double ex = px + 0.5 - cx, ey = y + 0.5 - cy, ez = pz + 0.5 - cz;
            if (Math.sqrt(ex * ex + ey * ey + ez * ez) <= w + 0.35 * (noise.hash(px + 13L * y, pz, 856) - 0.5)) pile.put(px, y, pz, salt(noise, px, y, pz));
        }
    }
    /** A length of one, lying. */
    static void lying(Masonry pile, Noise noise, double[] a, double[] b, double wide) {
        double n = Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2));
        for (double t = 0; t <= 1; t += 0.6 / n) ball(pile, noise, a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t, wide * (0.75 + 0.25 * Math.sin(3 * t + 0.4)));
    }

    /** What is left of the vault between the ribs. */
    private void web(Masonry pile, double size) {
        for (double a = way + Math.PI / 2 + 0.2; a < way + 1.5 * Math.PI - 0.2; a += 0.012) {
            double tall = Math.pow(Math.max(0.05, Math.cos(a - way - Math.PI)), 0.6), high = (27 + 43 * tall) * size;
            for (double t = 0.16; t < 0.98; t += 0.008) {
                double d = 50 * (1 - 0.62 * Math.pow(t, 2.1)), up = high * Math.sin(t * Math.PI / 2 * 0.98);
                if (noise.even(a * 46, t * 90, 11, 857) < 0.71 + 0.08 * (noise.even(a * 46, t * 90, 3, 858) - 0.5)) continue;
                int px = (int) Math.floor(x + 0.5 + d * Math.cos(a)), y = (int) (floor + up), pz = (int) Math.floor(z + 0.5 + d * Math.sin(a));
                for (int e = 0; e < 2; e++) if (pile.get(px, y - e, pz) == null) pile.put(px, y - e, pz, salt(noise, px, y - e, pz));
            }
        }
    }

    private void fallen(Masonry pile, RandomSource r) {
        for (int k = 0; k < ribs; k++) {
            if (stands[k] > 0.75) continue;
            for (int n = 2 + r.nextInt(2); n > 0; n--) {
                double b = bearing(k) + 0.16 * r.nextGaussian(), d = 20 + 26 * r.nextDouble(), to = b + 0.8 * r.nextGaussian(), long_ = 5 + 7 * r.nextDouble();
                double ax = x + 0.5 + d * Math.cos(b), az = z + 0.5 + d * Math.sin(b), bx = ax + long_ * Math.cos(to), bz = az + long_ * Math.sin(to);
                if (Math.abs(v(ax, az)) < 7 || Math.abs(v(bx, bz)) < 7 || v(ax, az) * v(bx, bz) < 0 || Math.hypot(bx - x, bz - z) < 14) continue;
                lying(pile, noise, new double[]{ax, dug((int) Math.floor(ax), (int) Math.floor(az)) + 1.6, az}, new double[]{bx, dug((int) Math.floor(bx), (int) Math.floor(bz)) + 1.2, bz}, 1.6 + 0.9 * r.nextDouble());
            }
        }
    }

    /** What the old world left: a conveyor that climbs out of the pans and leans on the outermost rib. */
    private void works(Masonry pile) {
        double[] low = at(44, 62 * side), high = at(9, 47 * side);
        double y0 = floor + 1, y1 = floor + 25;
        int n = 7;
        double nx = -(high[1] - low[1]), nz = high[0] - low[0], len = Math.hypot(nx, nz);
        nx /= len; nz /= len;
        for (int o = -1; o <= 1; o += 2) Kigume.tube(pile, new double[]{low[0] + 1.6 * o * nx, y0, low[1] + 1.6 * o * nz}, new double[]{high[0] + 1.6 * o * nx, y1, high[1] + 1.6 * o * nz}, 0.8, RUST, false);
        for (double t = 0; t <= 1; t += 0.5 / Math.hypot(len, y1 - y0)) for (int o = -1; o <= 1; o++) {
            int px = (int) Math.floor(low[0] + (high[0] - low[0]) * t + o * nx), pz = (int) Math.floor(low[1] + (high[1] - low[1]) * t + o * nz), y = (int) Math.floor(y0 + (y1 - y0) * t);
            double one = noise.hash(px, pz, 859);
            if (one < 0.8) pile.put(px, y, pz, one < 0.3 ? SALT : one < 0.6 ? OLD : RUSTED);
        }
        for (int k = 1; k <= n; k += 2) for (int o = -1; o <= 1; o += 2) {
            double t = (double) k / n, px = low[0] + (high[0] - low[0]) * t + 1.6 * o * nx, pz = low[1] + (high[1] - low[1]) * t + 1.6 * o * nz;
            Kigume.tube(pile, new double[]{px + 1.5 * o * nx, floor - 1, pz + 1.5 * o * nz}, new double[]{px, y0 + (y1 - y0) * t, pz}, 0.75, RUSTED, false);
            ball(pile, noise, px + 1.5 * o * nx, floor + 0.5, pz + 1.5 * o * nz, 1.7);
        }
    }

    /** Rows of them on the steps, each a trough with a lid that somebody has moved. */
    private void tombs(Masonry pile, RandomSource r) {
        double[] rows = {21, 29.5, 40};
        for (double row : rows) {
            int many = (int) (2 * Math.PI * row / 8.6);
            double off = r.nextDouble();
            for (int k = 0; k < many; k++) {
                double a = 2 * Math.PI * (k + off) / many, cx = x + 0.5 + row * Math.cos(a), cz = z + 0.5 + row * Math.sin(a);
                if (Math.abs(v(cx, cz)) < 6.5 || r.nextInt(9) == 0) continue;
                tomb(pile, r, cx, cz, a, r.nextInt(4) == 0 ? 0 : 1.1 + 1.6 * r.nextDouble());
            }
        }
    }
    /** @param off how far its lid has been pushed */
    private void tomb(Masonry pile, RandomSource r, double cx, double cz, double a, double off) {
        int f = dug((int) Math.floor(cx), (int) Math.floor(cz)), what = r.nextInt(12);
        if (pile.get((int) Math.floor(cx), f + 1, (int) Math.floor(cz)) != null) return;
        for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) {
            int px = (int) Math.floor(cx) + i, pz = (int) Math.floor(cz) + j;
            double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, out = dx * Math.cos(a) + dz * Math.sin(a), along = -dx * Math.sin(a) + dz * Math.cos(a);
            double k = Math.pow(Math.abs(along) / 3.1, 3) + Math.pow(Math.abs(out) / 2, 3), lid = Math.pow(Math.abs(along) / 3.1, 3) + Math.pow(Math.abs(out + off) / 1.9, 3);
            if (dug(px, pz) != f) continue;
            if (k < 1) {
                boolean edge = Math.pow(Math.abs(along) / 2.2, 3) + Math.pow(Math.abs(out) / 1.1, 3) > 1;
                pile.put(px, f + 1, pz, edge ? noise.hash(px, pz, 860) < 0.8 ? STONE : SALT : AIR);
                if (!edge) pile.put(px, f, pz, Math.abs(along) < 1.2 ? BONE : POWDER);
            }
            if (lid < 1) { int y = k < 1 ? f + 2 : f + 1; if (pile.get(px, y, pz) == null) pile.put(px, y, pz, LID); }
        }
        if (off > 0 && what == 0) pile.put((int) Math.floor(cx), f + 1, (int) Math.floor(cz), Blocks.DECORATED_POT.defaultBlockState());
    }

    /** Posts by the road in, each a rib that was never raised. */
    private void avenue(Masonry pile, RandomSource r) {
        for (double u = 38; u < REACH + 14; u += 9) for (int s = -1; s <= 1; s += 2) {
            double[] p = at(u, s * 6.2);
            int f = dug((int) Math.floor(p[0]), (int) Math.floor(p[1]));
            double high = 3 + 9 * r.nextDouble();
            lying(pile, noise, new double[]{p[0], f - 1, p[1]}, new double[]{p[0] + 0.12 * high * s * Math.sin(way), f + high, p[1] - 0.12 * high * s * Math.cos(way)}, 1.35);
        }
        for (int s = -1; s <= 1; s += 2) {
            double[] p = at(35, s * 4.6);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            Guards.flag(pile, px, dug(px, pz) + 1, pz, 4, WHOSE.colors, City.facing(way));
        }
    }

    /** The stair in the middle, round a pillar, and the round room under it where the first of them lies. */
    private void first(Masonry pile, RandomSource r) {
        int top = floor - 3, low = top - DOWN;
        double rise = 8, wide = 14;
        for (int px = x - 17; px <= x + 17; px++) for (int pz = z - 17; pz <= z + 17; pz++) {
            double q = from(px, pz), a = Math.atan2(pz - z, px - x), round = a - start;
            round -= 2 * Math.PI * Math.floor(round / (2 * Math.PI));
            double vault = q < wide ? 7 * Math.sqrt(1 - q * q / (wide * wide)) + 1.2 : -1;
            for (int y = low - 1; y <= top + 1; y++) {
                double up = y - low;
                BlockState state = null;
                boolean room = q < wide && up <= vault, lined = q < wide + 1.6 && up <= (q < wide ? vault : 0) + 1.6;
                if (y > top) { if (q > 5.6 && q < 7 && round > 0.75 && noise.hash(px, pz, 861) < 0.8) state = STONE; }
                else if (up <= 0) { if (q < wide + 1) state = noise.hash(px, pz, 862) < 0.4 ? STONE : SALT; }
                else if (q < 1.3) state = STONE;
                else if (q < 5.8) {
                    state = AIR;
                    for (int k = 0; k < 2; k++) { double step = top - rise * (round / (2 * Math.PI) + k); if (y <= step + 0.5 && y > step - 1.5 && step >= low) state = salt(noise, px, y, pz); }
                } else if (room) state = AIR;
                else if (q < 7.2 || lined) state = salt(noise, px, y, pz);
                if (state != null) pile.put(px, y, pz, state);
            }
        }
        // He lies apart from where the stair comes down.
        double a = start + (DOWN / rise) * 2 * Math.PI + Math.PI;
        double cx = x + 0.5 + 9.6 * Math.cos(a), cz = z + 0.5 + 9.6 * Math.sin(a);
        for (int px = (int) cx - 4; px <= cx + 4; px++) for (int pz = (int) cz - 4; pz <= cz + 4; pz++) {
            double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, out = dx * Math.cos(a) + dz * Math.sin(a), along = -dx * Math.sin(a) + dz * Math.cos(a), k = Math.pow(Math.abs(along) / 3.4, 3) + Math.pow(Math.abs(out) / 2, 3);
            if (k < 1) { pile.put(px, low + 1, pz, k > 0.35 ? STONE : named("gold_block")); if (k > 0.1) pile.put(px, low + 2, pz, LID); }
        }
        for (int k = -1; k <= 1; k += 2) {
            double b = a + 0.62 * k;
            int px = (int) Math.floor(x + 0.5 + 11 * Math.cos(b)), pz = (int) Math.floor(z + 0.5 + 11 * Math.sin(b));
            if (k == 1) chest(pile, r, px, low + 1, pz, "hoard"); else pile.put(px, low + 1, pz, BONE);
            if (k != 1) pile.put(px, low + 2, pz, CANDLE);
        }
        for (int k = 0; k < 7; k++) { double b = a + 1.1 + k * 0.7; int px = (int) Math.floor(x + 0.5 + 12 * Math.cos(b)), pz = (int) Math.floor(z + 0.5 + 12 * Math.sin(b)); pile.put(px, low + 1, pz, r.nextInt(3) == 0 ? CANDLE : r.nextInt(3) == 0 ? Blocks.DECORATED_POT.defaultBlockState() : BONE); }
        keepers(pile, new double[]{x + 0.5 + 8 * Math.cos(a + 0.9), z + 0.5 + 8 * Math.sin(a + 0.9)}, low + 1, 1, 1, new int[]{0, 0, 1, 0});
    }

    /** The kings' own: fighters among the tombs, archers behind, one giant under the ribs, the first king's captain below. */
    private void guards(Masonry pile, RandomSource r) {
        stand(pile, 27, 5 * side, 4 + r.nextInt(2), 2, new int[]{3, 1, 0, 0});
        stand(pile, -35, 5, 3, 2, new int[]{1, 3, 0, 0});
        stand(pile, -12, -10 * side, 1, 1, new int[]{0, 0, 0, 1});
        if (mounts.isEmpty()) return;
        String animal = mounts.containsKey("minecraft:horse") ? "minecraft:horse" : mounts.keySet().stream().sorted().findFirst().orElseThrow();
        CompoundTag mount = Mounts.under(animal, WHOSE.standing("archer"), r);
        mount.putBoolean("PersistenceRequired", true);
        double[] p = at(REACH + 8, 1);
        int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
        pile.live(px, dug(px, pz) + 1, pz, mount);
    }
    private void stand(Masonry pile, double u, double v, int all, int atOnce, int[] weights) { double[] p = at(u, v); keepers(pile, p, dug((int) Math.floor(p[0]), (int) Math.floor(p[1])) + 1, all, atOnce, weights); }
    private static void keepers(Masonry pile, double[] p, int y, int all, int atOnce, int[] weights) { WHOSE.keepers(pile, (int) Math.floor(p[0]), y, (int) Math.floor(p[1]), all, atOnce, weights); }
}
