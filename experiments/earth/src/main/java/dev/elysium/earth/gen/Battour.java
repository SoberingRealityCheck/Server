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
 * The capital of those who tried to hold a river in its bed: one great wall of brick bent round its bank, whose crest curls over like the
 * wave it was built to stop. Everybody had a vault in it, tier on tier, and a stair up its back goes to the walk along the crest. The
 * water came through all the same. It threw lengths of the wall about and scoured out a pool behind them, and a barge lies in the grass.
 *
 * <p>The seed draws its height and curl, on which side it broke and how wide, and the lookouts on the crest, each leaning its own way.
 */
final class Battour extends Ruin {
    static final int WIDE = 108;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final double SPAN = 1.5;
    private static final BlockState AIR = Masonry.AIR, WATER = Blocks.WATER.defaultBlockState(), MUD = named("mud"), PACKED = named("packed_mud"), BARREL = Blocks.BARREL.defaultBlockState(), PLANK = named("dark_oak_planks");
    private static final BlockState[] BRICK = {named("bricks"), named("bricks"), named("bricks"), named("bricks"), named("mud_bricks"), named("bricks"), named("terracotta")}, BAND = {named("calcite"), named("diorite"), named("bricks")}, RUST = {named("waxed_exposed_copper"), named("terracotta"), named("brown_terracotta")};
    static final Kingdom WHOSE = Kingdom.named("battour");

    private record Lookout(double at, double high, double lean) {}

    /** The way from the river. */
    final double up;
    final int floor;
    private final int side, level;
    private final double high, curl, breach, gap, poolU, poolV, poolA, poolB;
    private final List<Lookout> lookouts = new ArrayList<>();
    private final DoubleBinaryOperator wet;

    Battour(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, DoubleBinaryOperator wet, double up) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.up = up;
        this.wet = wet;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x424154544F5552L);
        floor = base + 1;
        side = r.nextBoolean() ? 1 : -1;
        high = 44 + 9 * r.nextDouble();
        curl = 17 + 6 * r.nextDouble();
        breach = side * (0.45 + 0.3 * r.nextDouble());
        gap = 0.2 + 0.08 * r.nextDouble();
        poolU = 34 * Math.cos(breach);
        poolV = 34 * Math.sin(breach);
        poolA = 21 + 5 * r.nextDouble();
        poolB = 15 + 4 * r.nextDouble();
        level = floor - 2;
        for (double at = -1.35; at < 1.4; at += 0.42 + 0.3 * r.nextDouble()) if (Math.abs(at - breach) > gap + 0.2) lookouts.add(new Lookout(at * 1, 12 + 11 * r.nextDouble(), 0.13 * r.nextGaussian()));
    }

    // Shape --------------------------------------------------------------------------------------

    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(up) - v * Math.sin(up), z + 0.5 + u * Math.sin(up) + v * Math.cos(up)}; }
    double u(double cx, double cz) { return (cx - x - 0.5) * Math.cos(up) + (cz - z - 0.5) * Math.sin(up); }
    double v(double cx, double cz) { return -(cx - x - 0.5) * Math.sin(up) + (cz - z - 0.5) * Math.cos(up); }
    double from(double cx, double cz) { return Math.hypot(cx - x - 0.5, cz - z - 0.5); }
    /** Where along the wall: 0 behind the middle. */
    private double round(double cx, double cz) { return Math.atan2(v(cx, cz), u(cx, cz)); }
    /** The face to the river at a share of the height, and how thick it is there. */
    private double face(double t) { return 66 - 5 * Math.sin(Math.PI * t) - curl * Math.pow(t, 3.2); }
    private static double thick(double t) { return 10 - 6.4 * t; }
    /** How high it still stands. */
    private double stands(double a) {
        double whole = high * (0.84 + 0.16 * Math.cos(a)), b = (a - breach) / gap, c = (a - Math.signum(breach) * 1.28) / 0.1;
        return whole - 1.4 * high * Math.exp(-b * b * b * b) - 0.45 * high * Math.exp(-c * c) - 16 * Math.max(0, noise.even(a * 60, 7, 13, 1101) - 0.6) - 2.5 * (noise.hash((int) Math.floor(a * 66), 3, 1102) - 0.5);
    }
    /** Blocks inside the edge of the pool, nearly. */
    double pool(double cx, double cz) {
        double du = u(cx, cz) - poolU, dv = v(cx, cz) - poolV, c = Math.cos(breach), s = Math.sin(breach), p = (du * c + dv * s) / poolA, q = (-du * s + dv * c) / poolB, a = Math.atan2(q, p);
        return (0.94 + 0.07 * Math.sin(3 * a + poolA) - Math.hypot(p, q)) * poolB;
    }
    private boolean wet(double cx, double cz) { return wet.applyAsDouble(cx, cz) > -1000; }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, q = from(cx, cz);
        if (q > WIDE || wet(cx, cz)) return natural;
        double t = Math.clamp((q - 84) / 22, 0, 1), in = pool(cx, cz);
        t = t * t * (3 - 2 * t);
        if (in > 0) return Math.round(level - 1 - Math.min(5, 0.55 * in));
        double h = floor * (1 - t) + natural * t;
        // The land lies a little higher behind the wall than before it.
        if (u(cx, cz) < -30) { double k = Math.clamp((-30 - u(cx, cz)) / 30, 0, 1); h = h * (1 - k) + Math.min(h, natural) * k; }
        return Math.round(in > -5 ? Math.max(level + 0.6, h + Math.min(0, -1.4 * (1 + in / 5))) : h);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, q = from(cx, cz), in = pool(cx, cz), mix = 0.5 * noise.hash(px, pz, 1103) + 0.5 * noise.even(px, pz, 6, 1104);
        if (q > 82 || wet(cx, cz)) return null;
        if (in > -6) return mix < 0.62 ? MUD : mix < 0.75 ? Blocks.CLAY.defaultBlockState() : null;
        return mix < 0.3 ? PACKED : mix < 0.4 ? named("coarse_dirt") : mix < 0.47 ? named("mud_bricks") : null;
    }
    @Override double trees(int px, int pz) { return Math.clamp((from(px, pz) - 84) / 10, 0, 1); }
    @Override boolean covers(int px, int pz) { double q = from(px, pz); return q < 80 && (u(px + 0.5, pz + 0.5) > -8 || q < 40); }
    @Override int summit() { return floor + 84; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < WIDE ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    private int[] spot(double u, double v) { double[] p = at(u, v); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    private int[] ring(double a, double q) { return spot(q * Math.cos(a), q * Math.sin(a)); }
    @Override int[] approach() { return ring(-side * 1.2, 92); }

    /** Floors of the three tiers of vaults, over the ground. */
    private static final int[] TIERS = {1, 15, 27};
    private static final double STAIR = 0.58;
    /** The stair up the back starts at the end that held, and is so high at a place along the wall. */
    private double stairs(double a) { return (a * side + 1.46) * 71 * STAIR; }
    private double crest() { return -side * (1.46 - (high - 6) / 71 / STAIR); }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        int[] m = ring(-breach, 40);
        all.put("before the wall", new int[]{m[0], floor + 1, m[1]});
        for (int k = 0; k < TIERS.length; k++) { double t = (TIERS[k] + 1) / high, a = k == 0 ? -side * 0.6 : -side * (1.46 - TIERS[k] / 71.0 / STAIR); int[] p = ring(a, face(t) + thick(t) * 0.45); all.put("vaults " + (k + 1), new int[]{p[0], floor + TIERS[k] + (k == 0 ? 0 : 1), p[1]}); }
        double t = (high - 6) / high;
        int[] c = ring(crest(), face(t) + thick(t) + 1);
        all.put("stair's head", new int[]{c[0], floor + (int) high - 5, c[1]});
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        int[] a = ring(-side * 0.9, 58), b = ring(breach + side * 0.3, 80), c = ring(breach - side * 0.42, 50), d = ring(-side * 1.2, 30);
        all.add(find(a[0], a[1], from + "pit"));
        all.add(find(b[0], b[1], from + "hall"));
        all.add(find(c[0], c[1], from + "hall"));
        all.add(find(d[0], d[1], "old_world"));
        return all;
    }
    @Override String plan() { return "battour floor " + floor + " up " + (int) Math.toDegrees(up) + " high " + (int) high + " broke at " + (int) Math.toDegrees(breach) + " lookouts " + lookouts.size(); }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x4C45564545L);
        Masonry pile = new Masonry(base);
        for (int px = x - 64; px <= x + 64; px++) for (int pz = z - 64; pz <= z + 64; pz++) if (pool(px + 0.5, pz + 0.5) > 0 && !wet(px + 0.5, pz + 0.5)) for (int y = dug(px, pz) + 1; y <= level; y++) pile.put(px, y, pz, WATER);
        wall(pile);
        stair(pile);
        for (Lookout l : lookouts) lookout(pile, l);
        fallen(pile, r);
        barge(pile, r);
        piles(pile);
        guards(pile, r);
        return pile.finish(this::dug);
    }

    static BlockState brick(Noise noise, int px, int y, int pz) { return BRICK[(int) (noise.hash(px * 7L + y, pz * 3L - y, 1105) * BRICK.length)]; }

    private void wall(Masonry pile) {
        for (int px = x - 78; px <= x + 78; px++) for (int pz = z - 78; pz <= z + 78; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, q = from(cx, cz), a = round(cx, cz);
            if (q < 34 || q > 77.5 || Math.abs(a) > SPAN) continue;
            double tall = stands(a);
            if (tall < 1) continue;
            int foot = Math.min(dug(px, pz), floor) - 2;
            for (int y = foot; y <= floor + tall; y++) {
                double up = y - floor, t = Math.clamp(up / high, 0, 1), in = q - face(t), deep = thick(t) + 0.6 * Math.abs(Math.cos(40 * a));
                if (in < 0 || in > deep) continue;
                BlockState state = brick(noise, px, y, pz);
                for (int k = 0; k < TIERS.length; k++) {
                    double h = up - TIERS[k], bay = Math.PI / new int[]{26, 32, 38}[k], w = q * bay * 0.29, off = Math.abs(Math.IEEEremainder(a, bay)) * q, crown = new double[]{9.5, 7.5, 6}[k] - w;
                    if (h < 0) continue;
                    // A vault for each household, open to the river; and a passage behind that joins them.
                    if (off < w && h < crown + Math.sqrt(Math.max(0, w * w - off * off)) && in < deep - 2 || h < 3 && Math.abs(in - deep * 0.45) < 1.15 && off < 99) state = AIR;
                    // Through to the stair, or on the ground to the city, every few vaults.
                    boolean through = k == 0 ? Math.abs(Math.IEEEremainder(a, bay * 4)) * q < 1.6 : Math.abs(a + side * (1.46 - TIERS[k] / 71.0 / STAIR)) * q < 1.8;
                    if (through && h < 3 + (k == 0 ? 1 : 0) && in > deep * 0.3) state = AIR;
                }
                if (state != AIR && (Math.abs(up - 13) < 0.6 || Math.abs(up - 25) < 0.6 || up > tall - 1.3 && noise.hash(px, pz, 1106) < 0.6)) state = BAND[(int) (noise.hash(px, pz + y, 1107) * 3)];
                pile.put(px, y, pz, state);
            }
        }
        // What the households left in their vaults.
        RandomSource r = RandomSource.create(seed ^ 0x5641554C54L);
        for (int k = 0; k < TIERS.length; k++) {
            double bay = Math.PI / new int[]{26, 32, 38}[k], t = (TIERS[k] + 1) / high;
            for (int n = (int) (-SPAN / bay) + 1; n < SPAN / bay - 1; n++) {
                int y = floor + TIERS[k];
                int[] p = ring(n * bay + (r.nextDouble() - 0.5) * 0.02, face(t) + 1.8);
                BlockState here = pile.get(p[0], y, p[1]);
                if (here == null || !here.isAir() || !pile.solid(p[0], y - 1, p[1]) || r.nextInt(3) == 0) continue;
                switch (r.nextInt(9)) {
                    case 0 -> store(pile, r, p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store");
                    case 1, 2 -> pile.put(p[0], y, p[1], Blocks.DECORATED_POT.defaultBlockState());
                    case 3 -> pile.put(p[0], y, p[1], Blocks.HAY_BLOCK.defaultBlockState());
                    case 4 -> pile.put(p[0], y, p[1], Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
                    default -> pile.put(p[0], y, p[1], named(r.nextBoolean() ? "brown_carpet" : "light_blue_carpet"));
                }
            }
        }
    }

    /** Up the back from the end that held, on piers. */
    private void stair(Masonry pile) {
        for (int px = x - 82; px <= x + 82; px++) for (int pz = z - 82; pz <= z + 82; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, q = from(cx, cz), a = round(cx, cz), step = stairs(a);
            if (Math.abs(a) > 1.48 || step < 0.3 || step > high - 6 + 5) continue;
            int up = (int) Math.min(high - 6, Math.floor(step));
            double t = up / high, in = q - face(t) - thick(t);
            if (in < -1.2 || in > 3.2) continue;
            int y = floor + up;
            pile.put(px, y, pz, brick(noise, px, y, pz));
            for (int k = 1; k <= 4; k++) if (pile.get(px, y + k, pz) != null || in < 0) pile.put(px, y + k, pz, AIR);
            if (in > 2.3 && Math.floorMod((int) Math.floor(a * 71), 6) < 4 && noise.even(px, pz, 5, 1108) < 0.7) pile.put(px, y + 1, pz, brick(noise, px, y + 1, pz));
            boolean pier = Math.floorMod((int) Math.floor(a * 71), 9) < 3;
            for (int k = 1; k < 90 && y - k > dug(px, pz) - 1; k++) {
                BlockState there = pile.get(px, y - k, pz);
                if (there != null && !there.isAir()) break;
                if (pier || k < 3) { if (there == null) pile.put(px, y - k, pz, brick(noise, px, y - k, pz)); else break; }
            }
        }
    }

    private void lookout(Masonry pile, Lookout l) {
        double tall = stands(l.at);
        if (tall < high * 0.5) return;
        double t = Math.min(1, (tall - 5) / high), q = face(t) + thick(t) / 2, cx = x + 0.5 + q * Math.cos(up + l.at), cz = z + 0.5 + q * Math.sin(up + l.at);
        int from = (int) (floor + tall - 5);
        for (int k = 0; k <= l.high; k++) {
            double s = k / l.high, wide = 3.9 - 1.3 * Math.sin(Math.PI * Math.min(1, s * 1.1)) + (s > 0.8 ? 0.9 : 0), ex = cx - Math.sin(up + l.at) * l.lean * k, ez = cz + Math.cos(up + l.at) * l.lean * k;
            for (int px = (int) ex - 5; px <= ex + 5; px++) for (int pz = (int) ez - 5; pz <= ez + 5; pz++) {
                double d = Math.hypot(px + 0.5 - ex, pz + 0.5 - ez);
                if (d > wide || k > 6 && d < wide - 1.5 && k < l.high - 1 || k > l.high - 3 && Math.floorMod((int) (Math.atan2(pz + 0.5 - ez, px + 0.5 - ex) * 2), 3) == 0) continue;
                pile.put(px, from + k, pz, k == (int) (l.high * 0.7) ? BAND[0] : brick(noise, px, from + k, pz));
            }
        }
    }

    /** Curls of the wall where the water threw them, and all that broke smaller. */
    private void fallen(Masonry pile, RandomSource r) {
        for (int n = 4 + r.nextInt(3); n > 0; n--) {
            double a = breach + 0.35 * r.nextGaussian(), q = n % 2 == 0 ? 78 + 14 * r.nextDouble() : 20 + 34 * r.nextDouble(), turn = 6.28 * r.nextDouble(), wide = 9 + 9 * r.nextDouble(), arc = 0.7 + 0.5 * r.nextDouble(), long_ = 5 + 5 * r.nextDouble(), sunk = 0.3 + 0.4 * r.nextDouble();
            double cx = x + 0.5 + q * Math.cos(up + a), cz = z + 0.5 + q * Math.sin(up + a);
            for (double b = 0; b < arc * 2; b += 0.4 / wide) for (double e = -long_; e <= long_ - 3 * Math.abs(Math.sin(7 * b)); e += 0.5) for (double d = 0; d < 3; d += 0.6) {
                double out = (wide + d) * Math.cos(b) - wide, y = (wide + d) * Math.sin(b) - wide * sunk * 0.4;
                int px = (int) Math.floor(cx + out * Math.cos(turn) - e * Math.sin(turn)), pz = (int) Math.floor(cz + out * Math.sin(turn) + e * Math.cos(turn)), py = dug((int) cx, (int) cz) + (int) Math.floor(y);
                if (from(px, pz) > 100 || py < dug(px, pz) - 2) continue;
                if (pile.get(px, py, pz) == null || pile.get(px, py, pz).is(Blocks.WATER)) pile.put(px, py, pz, d < 0.6 && Math.floorMod((int) e, 7) == 0 ? BAND[0] : brick(noise, px, py, pz));
            }
        }
        for (int n = 0; n < 340; n++) {
            double a = breach + 0.4 * r.nextGaussian(), q = 66 + 15 * r.nextGaussian();
            int[] p = ring(a, q);
            if (q > 98 || wet(p[0] + 0.5, p[1] + 0.5)) continue;
            int y = dug(p[0], p[1]) + 1;
            while (pile.solid(p[0], y, p[1]) && y < floor + 5) y++;
            BlockState there = pile.get(p[0], y, p[1]);
            if (there == null && pile.solid(p[0], y - 1, p[1]) || there == null && y == dug(p[0], p[1]) + 1) pile.put(p[0], y, p[1], r.nextInt(6) == 0 ? BAND[0] : brick(noise, p[0], y, p[1]));
        }
    }

    /** A river barge, set down when the water went. */
    private void barge(Masonry pile, RandomSource r) {
        double a = -side * (0.55 + 0.4 * r.nextDouble()), turn = up + a + 1.2 + 0.7 * r.nextDouble(), half = 19 + 5 * r.nextDouble();
        double cx = x + 0.5 + 30 * Math.cos(up + a), cz = z + 0.5 + 30 * Math.sin(up + a);
        int f = dug((int) cx, (int) cz);
        int n = (int) half + 3;
        for (int px = (int) cx - n; px <= cx + n; px++) for (int pz = (int) cz - n; pz <= cz + n; pz++) {
            double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, u = dx * Math.cos(turn) + dz * Math.sin(turn), v = Math.abs(-dx * Math.sin(turn) + dz * Math.cos(turn)), end = Math.max(0, Math.abs(u) - half + 8) / 8, wide = 6.4 * (1 - 0.7 * end * end);
            if (Math.abs(u) > half || v > wide || pool(px + 0.5, pz + 0.5) > -1) continue;
            int low = f + (int) (3.4 * end * end) + (u > 0 ? 1 : 0);
            for (int y = low; y <= low + 4; y++) {
                boolean shell = y == low || v > wide - 1.1 || Math.abs(u) > half - 1;
                if (!shell || y > low && noise.even(px + y, pz - y, 5, 1109) > 0.72) continue;
                // One can walk in where a plate has gone.
                if (y > low && Math.abs(u - 4) < 1.6) continue;
                pile.put(px, y, pz, RUST[Math.floorMod((int) Math.floor(u / 4) + y / 2, 3)]);
            }
        }
    }
    /** Steel sheet the old world had driven in, a crooked row of it. */
    private void piles(Masonry pile) {
        for (int k = 0; k < 30; k++) {
            int[] p = spot(-26 - 0.5 * k + 3 * Math.sin(0.6 * k), side * (24 + 0.95 * k));
            if (wet(p[0] + 0.5, p[1] + 0.5) || from(p[0], p[1]) > 90) continue;
            int g = dug(p[0], p[1]);
            for (int y = g - 2; y <= g + 6 - 0.2 * k + 3 * Math.sin(0.9 * k); y++) pile.put(p[0], y, p[1], RUST[Math.floorMod(k + y / 3, 3)]);
        }
    }

    /** Bricklayers who still mend it: at the breach, in the vaults, before the wall and on the crest. */
    private void guards(Masonry pile, RandomSource r) {
        stand(pile, breach + side * (gap + 0.16), 58, floor + 1, 4 + r.nextInt(2), 2, new int[]{3, 1, 0, 0});
        stand(pile, -side * 0.5, 50, floor + 1, 4, 2, new int[]{2, 2, 0, 0});
        stand(pile, breach - side * (gap + 0.22), 56, floor + 1, 1, 1, new int[]{0, 0, 0, 1});
        double t = (TIERS[1] + 1) / high;
        stand(pile, -side * 0.75, face(t) + thick(t) * 0.45, floor + TIERS[1], 2, 1, new int[]{0, 2, 1, 0});
        for (int s = -1; s <= 1; s += 2) { int[] p = ring(s * 1.42, 62); if (!wet(p[0], p[1])) Guards.flag(pile, p[0], dug(p[0], p[1]) + 1, p[1], 5, WHOSE.colors, City.facing(up + Math.PI)); }
        // Pallets at the breach, and a barrow of clay.
        for (int k = 0; k < 9; k++) {
            int[] p = ring(breach - side * (gap + 0.1 + 0.035 * k), 57 + r.nextInt(4));
            int y = dug(p[0], p[1]) + 1;
            if (pile.get(p[0], y, p[1]) == null) for (int h = 0; h < 1 + r.nextInt(3); h++) pile.put(p[0], y + h, p[1], r.nextInt(4) == 0 ? Blocks.CLAY.defaultBlockState() : named("bricks"));
        }
        int[] p = ring(-side * 0.3, face(2 / high) + 3);
        chest(pile, r, p[0], floor + 1, p[1], "hoard");
    }
    private void stand(Masonry pile, double a, double q, int y, int all, int atOnce, int[] weights) {
        int[] p = ring(a, q);
        if (y == floor + 1) y = Math.max(y, dug(p[0], p[1]) + 1);
        WHOSE.keepers(pile, p[0], y, p[1], all, atOnce, weights);
    }
}
