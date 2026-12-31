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
 * The capital of the healers: stone lilies over a spring that has built itself a mound of terraced pools. Behind, a ramp of an
 * old highway climbs round to the greatest of them, with the wards of the sick grown onto its piers. Every lily has lost part of
 * its bowl, some have come down across the terraces, and one thin fall of water is left, from the great bowl into the spring.
 *
 * <p>The seed draws the mound, the pools, the lilies, where the ramp has broken, the wards and what fell. The land decides
 * where the terraces step down: away from the high ground.
 */
final class Mananthal extends Ruin {
    static final int WIDE = 126;
    private static final int PATH = 104, NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final BlockState AIR = Masonry.AIR, WATER = Blocks.WATER.defaultBlockState(), FALL = WATER.setValue(BlockStateProperties.LEVEL, 8), GLOW = named("ochre_froglight"),
            PLANK = named("oak_planks"), BEAM = named("oak_log"), RAIL = named("oak_fence"), MOSS = named("moss_block"), LEAF = Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true),
            BEARD = named("pale_hanging_moss"), BARS = named("waxed_exposed_copper_bars");
    private static final BlockState[] CREAM = {named("smooth_sandstone"), named("smooth_sandstone"), named("sandstone"), named("cut_sandstone")}, PALE = {named("bone_block"), named("smooth_sandstone"), named("calcite")},
            CRUST = {named("calcite"), named("sandstone"), named("bone_block"), named("calcite")}, ROAD = {named("smooth_stone"), named("stone"), named("light_gray_concrete_powder"), named("andesite")},
            WORN = {named("mossy_cobblestone"), named("sandstone"), named("moss_block")};

    /** A basin the spring has built: its middle, radius, and the height of its rim; the water stands one lower. */
    private record Pool(double cx, double cz, double wide, int rim, double phase) {}
    /** A lily: its middle, height and the reach of its bowl, how many petals, and the part of the bowl that is gone. */
    private record Lily(double cx, double cz, int foot, double high, double wide, int petals, double phase, double bite, double gone, boolean bare) {}
    /** A cell for the sick on the outside of the ramp: along it, and its size. */
    private record Ward(double at, double size) {}

    private final double way, begin, ring, mound, rise, end, bend, climb;
    private final int hand;
    private final double[] road = new double[PATH];
    private final List<Pool> pools = new ArrayList<>();
    private final List<Lily> lilies = new ArrayList<>();
    private final List<Ward> wards = new ArrayList<>();
    /** Where the ramp has broken and been bridged: from and to, in blocks along it. */
    private final List<double[]> gaps = new ArrayList<>();

    Mananthal(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        land = this.land;
        stone = GateHall.Stone.of("smooth_sandstone sandstone smooth_sandstone cut_sandstone", "sandstone", "mossy_cobblestone", "bone_block", "chiseled_sandstone", "oak_log");
        RandomSource r = RandomSource.create(seed ^ 0x4D414E414E54L);
        double kindest = -1e9, from = 0;
        for (int k = 0; k < 24; k++) {
            double a = k * Math.PI / 12, h = 2 * r.nextDouble(), last = base;
            for (int s = 40; s <= 112; s += 12) {
                double there = land.applyAsDouble(x + s * Math.cos(a), z + s * Math.sin(a));
                h -= 0.14 * Math.max(-8, there - base) + 0.5 * Math.max(0, Math.abs(there - last) - 5);
                last = there;
            }
            if (h > kindest) { kindest = h; from = a; }
        }
        way = from;
        hand = r.nextBoolean() ? 1 : -1;
        // The road comes up at one side of the terraces, and the ramp leaves it there.
        begin = way + hand * (0.9 + 0.3 * r.nextDouble());
        ring = 48 + 6 * r.nextDouble();
        mound = 8 + 6 * r.nextDouble();
        bend = (4 + 6 * r.nextDouble()) * (r.nextBoolean() ? 1 : -1);
        rise = 30 + 9 * r.nextDouble();
        end = ring * (2.7 + 0.7 * r.nextDouble());
        climb = rise / end;

        double h = shaped(x, z, base) - 1;
        // Out from the spring's rim, and down.
        for (int s = 0; s < PATH; s++) {
            double[] p = path(s);
            road[s] = h = s < 18 ? h : Math.clamp(shaped(p[0], p[1], land.applyAsDouble(p[0], p[1])), h - 0.6, h + 0.6);
        }
        pools(r);
        lilies(r);
        double a = 0.14 * end + 0.1 * end * r.nextDouble(), b = 0.56 * end + 0.14 * end * r.nextDouble();
        gaps.add(new double[]{a, a + 7 + 6 * r.nextDouble()});
        gaps.add(new double[]{b, b + 8 + 7 * r.nextDouble()});
        for (double at = 0.12 * end; at < end - 16; at += 15 + 9 * r.nextDouble()) {
            double size = 4.8 + 1.3 * r.nextDouble(), where = at;
            if (deck(where) - dug(where, ring + 7) > 4 && gaps.stream().allMatch(g -> where + size + 2 < g[0] || where - size - 2 > g[1])) wards.add(new Ward(where, size));
        }
    }

    // Shape --------------------------------------------------------------------------------------

    private static double apart(double a, double b) { return Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI)); }
    private static double smooth(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }

    /** The land with the mound on it, before any pool. */
    private double shaped(double cx, double cz, double natural) {
        double d = Math.hypot(cx - x - 0.5, cz - z - 0.5), t = smooth((d - 14) / 52);
        return base * (1 - t) + natural * t + mound * Math.exp(-Math.pow(d / 44, 3)) + 1.6 * noise.at(cx, cz, 11, 740) * smooth((d - 16) / 14) * (1 - smooth((d - 60) / 20));
    }
    /** Where its road leaves it, and which way. */
    double[] end() { return path(100); }
    double begins() { return begin; }
    private double[] path(double s) {
        double off = bend * Math.sin(Math.clamp((s - ring - 14) / (PATH - ring - 14), 0, 1) * Math.PI * 1.2);
        return new double[]{x + 0.5 + s * Math.cos(begin) - off * Math.sin(begin), z + 0.5 + s * Math.sin(begin) + off * Math.cos(begin)};
    }
    private double aside(double cx, double cz) {
        double s = Math.hypot(cx - x - 0.5, cz - z - 0.5);
        if (s >= PATH - 1 || s > 1 && Math.cos(Math.atan2(cz - z - 0.5, cx - x - 0.5) - begin) < 0.3) return 1e9;
        double[] p = path(s);
        return Math.hypot(cx - p[0], cz - p[1]);
    }
    private double rough(double px, double y, double pz, double size, int salt) {
        double k = y / size;
        int i = (int) Math.floor(k);
        double t = smooth(k - i);
        return 0.5 + 0.5 * (noise.at(px, pz, size, salt + 13 * (i & 63)) * (1 - t) + noise.at(px, pz, size, salt + 13 * (i + 1 & 63)) * t);
    }

    private double angle(double at) { return begin + hand * at / ring; }
    /** Height of the ramp's paving, so many blocks along it. */
    private int deck(double at) { return (int) Math.floor(road[(int) ring] + climb * Math.clamp(at, 0, end)); }
    private int dug(double at, double d) { return dug((int) Math.floor(x + 0.5 + d * Math.cos(angle(at))), (int) Math.floor(z + 0.5 + d * Math.sin(angle(at)))); }
    /** Blocks along the ramp from where it leaves the road, from 0 round to a whole turn. */
    private double along(double cx, double cz) {
        double t = hand * (Math.atan2(cz - z - 0.5, cx - x - 0.5) - begin) / (2 * Math.PI);
        return (t - Math.floor(t)) * 2 * Math.PI * ring;
    }

    /** Blocks inside a pool's rim: negative without. Scalloped, as such basins grow. */
    private static double inside(Pool p, double cx, double cz) {
        double dx = cx - p.cx, dz = cz - p.cz, a = Math.atan2(dz, dx);
        return p.wide * (1 + 0.07 * Math.abs(Math.cos(4 * a + p.phase)) + 0.05 * Math.sin(2 * a + 3 * p.phase)) - Math.hypot(dx, dz);
    }

    private void pools(RandomSource r) {
        pools.add(new Pool(x + 0.5, z + 0.5, 12 + 2 * r.nextDouble(), (int) Math.floor(shaped(x, z, base)), 6 * r.nextDouble()));
        int wanted = 8 + r.nextInt(5);
        for (int n = 0; n < 400 && pools.size() < wanted; n++) {
            double d = 22 + 46 * r.nextDouble(), a = way + (r.nextDouble() - 0.5) * 3.4, wide = 6 + 6 * r.nextDouble(), cx = x + 0.5 + d * Math.cos(a), cz = z + 0.5 + d * Math.sin(a);
            boolean clear = aside(cx, cz) > wide + 5 && !(along(cx, cz) < end + 12 && Math.abs(d - ring) < wide + 9);
            for (Pool p : pools) clear &= Math.hypot(p.cx - cx, p.cz - cz) > 1.13 * (p.wide + wide) + 1;
            if (!clear) continue;
            // A step above the lowest ground about it, so that it has a face on that side and none is a pit.
            double least = 1e9, most = -1e9;
            for (int k = 0; k < 12; k++) {
                double px = cx + wide * Math.cos(k * Math.PI / 6), pz = cz + wide * Math.sin(k * Math.PI / 6), there = shaped(px, pz, land.applyAsDouble(px, pz));
                least = Math.min(least, there); most = Math.max(most, there);
            }
            if (most - least > 7) continue;
            pools.add(new Pool(cx, cz, wide, (int) Math.round(least + 0.45 * (most - least)) + 1, 6 * r.nextDouble()));
        }
    }

    private void lilies(RandomSource r) {
        // The great one stands between the ramp's end and the spring, and its lip reaches out over the water.
        double wide = 18 + 4 * r.nextDouble(), a = angle(end - 4), d = ring - wide - 7.5;
        double cx = x + 0.5 + d * Math.cos(a), cz = z + 0.5 + d * Math.sin(a);
        int foot = dug((int) Math.floor(cx), (int) Math.floor(cz)) - 3;
        lilies.add(new Lily(cx, cz, foot, deck(end - 4) - foot, wide, 9 + r.nextInt(4), 6 * r.nextDouble(), a + Math.PI + (r.nextBoolean() ? 1 : -1) * (1.25 + 0.2 * r.nextDouble()), 0.62 + 0.25 * r.nextDouble(), false));
        int wanted = 7 + r.nextInt(3);
        for (int n = 0; n < 300 && lilies.size() < wanted; n++) {
            boolean tall = lilies.size() < 3, bare = lilies.size() >= wanted - 2;
            double b = tall ? r.nextDouble() * 2 * Math.PI : way + (r.nextDouble() - 0.5) * 3.6, w = bare ? 5 : tall ? 13 + 4 * r.nextDouble() : 8.5 + 4 * r.nextDouble(), out = 15 + (tall ? 24 : 42) * r.nextDouble();
            double px = x + 0.5 + out * Math.cos(b), pz = z + 0.5 + out * Math.sin(b), high = bare ? 12 + 24 * r.nextDouble() : tall ? 34 + 16 * r.nextDouble() : 16 + 13 * r.nextDouble();
            boolean clear = aside(px, pz) > 7 && (along(px, pz) > end + 14 || Math.abs(out - ring) > w + 8) && Math.hypot(px - x, pz - z) > 16;
            for (Lily l : lilies) clear &= Math.hypot(l.cx - px, l.cz - pz) > (Math.abs(l.foot + l.high - (base + high)) > 11 ? 0.55 : 0.95) * (l.wide + w);
            if (!clear) continue;
            lilies.add(new Lily(px, pz, dug((int) Math.floor(px), (int) Math.floor(pz)) - 3, high, w, 7 + r.nextInt(4), 6 * r.nextDouble(), r.nextDouble() * 2 * Math.PI, 0.9 + 0.9 * r.nextDouble(), bare));
        }
    }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, d = Math.hypot(cx - x - 0.5, cz - z - 0.5);
        if (d > WIDE) return natural;
        double h = shaped(cx, cz, natural), aside = aside(cx, cz);
        if (d > 15 && aside < 30) {
            double over = road[(int) d] - h, bank = Math.max(0, aside - 2.8);
            h += Math.signum(over) * Math.max(0, Math.abs(over) - bank * 0.9);
        }
        for (Pool p : pools) {
            double in = inside(p, cx, cz);
            if (in > 0) return in < 2.1 ? p.rim : in < 4 ? p.rim - 3 : p.rim - 4;
            // Its face stands steep, and is dripped down in steps.
            if (in > -14) h = Math.max(h, p.rim + in * (1.15 + 0.7 * noise.at(cx, cz, 5, 741)));
        }
        return Math.round(h);
    }
    private Pool pool(int px, int pz) { for (Pool p : pools) if (inside(p, px + 0.5, pz + 0.5) >= 2.1) return p; return null; }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, d = Math.hypot(cx - x - 0.5, cz - z - 0.5), mix = 0.55 * noise.even(px, pz, 6, 742) + 0.45 * noise.hash(px, pz, 743);
        if (d > WIDE - 2) return null;
        double near = -1e9;
        for (Pool p : pools) near = Math.max(near, inside(p, cx, cz));
        if (near >= 2.1) return Math.hypot(cx - x - 0.5, cz - z - 0.5) < 2.6 ? GLOW : mix < 0.5 ? Blocks.SAND.defaultBlockState() : CRUST[0];
        if (near > 0) return CRUST[(int) (noise.hash(px, pz, 744) * CRUST.length)];
        if (aside(cx, cz) < 2.3 && mix < 0.95 - 0.5 * d / PATH) return mix < 0.4 ? CREAM[2] : Blocks.GRAVEL.defaultBlockState();
        return near > -9 && mix < 0.8 + 0.075 * near ? CRUST[(int) (noise.hash(px, pz, 744) * CRUST.length)] : d < 60 && mix < 0.3 ? MOSS : null;
    }
    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, d = Math.hypot(cx - x - 0.5, cz - z - 0.5);
        for (Pool p : pools) if (inside(p, cx, cz) > -2.5) return 0;
        return Math.clamp((d - ring + 4) / 34, 0, 1) * Math.clamp((aside(cx, cz) - 3) / 6, 0, 1);
    }
    @Override boolean covers(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5;
        for (Pool p : pools) if (inside(p, cx, cz) > -1) return true;
        for (Lily l : lilies) if (Math.hypot(cx - l.cx, cz - l.cz) < 5) return true;
        return Math.abs(Math.hypot(cx - x - 0.5, cz - z - 0.5) - ring) < 6 && along(cx, cz) < 30;
    }
    @Override int summit() { double top = deck(end) + 12; for (Lily l : lilies) top = Math.max(top, l.foot + l.high + 10); return (int) top; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < 88 ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    /** Dead as the place is, those who tend it are there from the start. */
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int[] approach() { double[] p = path(PATH - 12); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    private int[] on(double at, double d) { return new int[]{(int) Math.floor(x + 0.5 + d * Math.cos(angle(at))), (int) Math.floor(z + 0.5 + d * Math.sin(angle(at)))}; }

    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        double[] p = path(17);
        all.put("spring", new int[]{(int) Math.floor(p[0]), (int) road[17] + 1, (int) Math.floor(p[1])});
        int[] e = on(end - 4, ring);
        all.put("ramp's end", new int[]{e[0], deck(end - 4) + 1, e[1]});
        Lily l = lilies.get(0);
        double b = angle(end - 4);
        all.put("great bowl", new int[]{(int) Math.floor(l.cx + 0.5 * l.wide * Math.cos(b)), (int) (l.foot + l.high) - 2, (int) Math.floor(l.cz + 0.5 * l.wide * Math.sin(b))});
        int n = 0;
        for (Ward w : wards) { int[] q = on(w.at, ring + 4.5 + 0.55 * w.size); all.put("ward " + ++n, new int[]{q[0], deck(w.at) + 1, q[1]}); }
        return all;
    }

    /** The bed of the spring and of a pool, the foot of the old ramp, and the ground under the wards, where things were thrown down. */
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        for (int k = 0; k < Math.min(3, pools.size()); k += 2) { Pool p = pools.get(k); double a = way + 2 + k, d = 0.5 * p.wide; all.add(find(p.cx + d * Math.cos(a), p.cz + d * Math.sin(a), from + "well")); }
        int[] old = on(gaps.get(1)[0] - 4, ring + 4);
        all.add(find(old[0], old[1], "old_world"));
        for (int k = 0; k < Math.min(2, wards.size()); k++) { int[] q = on(wards.get(wards.size() - 1 - k).at, ring + 13); all.add(find(q[0], q[1], from + (k == 0 ? "pit" : "hall"))); }
        return all;
    }

    @Override String plan() {
        return "mananthal spring " + pools.get(0).rim + " over " + base + " faces " + (int) Math.toDegrees(way) + " road " + (int) Math.toDegrees(begin) + " winds " + hand + " ring " + (int) ring + " pools " + pools.size() + " lilies " + lilies.size() + " great " + (int) lilies.get(0).high + " wards " + wards.size();
    }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x4C494C59L);
        Masonry pile = new Masonry(base);
        fallen(pile, r);
        for (Lily l : lilies) lily(pile, l);
        ramp(pile, r);
        for (Ward w : wards) ward(pile, r, w);
        bridge(pile);
        cypresses(pile, r);
        guards(pile, r);
        pile.finish(this::dug);
        beards(pile, r);
        // Last, so that nothing mends or sweeps it.
        water(pile);
        return pile.sorted();
    }

    /** How a lily's bowl lies at a distance from its stem: under side and upper side over its foot, or null outside. */
    private double[] bowl(Lily l, double q, double a) {
        double lobes = Math.abs(Math.cos(a * l.petals / 2 + l.phase)), reach = l.wide * (0.86 + 0.14 * Math.sqrt(lobes));
        if (q > reach) return null;
        double k = q / l.wide, under = l.high - 0.42 * l.wide * (1 - Math.pow(k, 0.62)) - 1.2 * Math.abs(Math.cos(a * l.petals + 2 * l.phase)) * Math.min(1, 2 * k), over = l.high - 1 - 0.2 * l.wide * (1 - Math.pow(k, 1.7)) + (q > reach - 1.4 ? 1 : 0);
        return new double[]{Math.min(under, over - 1.7), over, reach};
    }
    private boolean gone(Lily l, double q, double a, double fine) { return l.gone > 0 && apart(a, l.bite) < l.gone && q > l.wide * (0.1 + 0.7 * fine); }

    private BlockState flesh(int px, int y, int pz, boolean lip) {
        double one = noise.hash(px * 7L + y, pz * 3L - y, 745);
        if (noise.even(px + 0.5 * y, pz - 0.4 * y, 8, 746) > 0.8) return WORN[(int) (one * WORN.length)];
        return lip ? PALE[(int) (one * PALE.length)] : CREAM[(int) (one * CREAM.length)];
    }

    /** One more of them, for the city: whole but for a bite. */
    void lily(Masonry pile, RandomSource r, double cx, double cz, int foot, double high, double wide) { lily(pile, new Lily(cx, cz, foot, high, wide, 7 + r.nextInt(4), 6 * r.nextDouble(), r.nextDouble() * 2 * Math.PI, 0.3 + 0.8 * r.nextDouble(), false)); }
    private void lily(Masonry pile, Lily l) {
        int w = (int) l.wide + 2;
        boolean great = l == lilies.get(0);
        for (int px = (int) l.cx - w; px <= l.cx + w; px++) for (int pz = (int) l.cz - w; pz <= l.cz + w; pz++) {
            double dx = px + 0.5 - l.cx, dz = pz + 0.5 - l.cz, q = Math.hypot(dx, dz), a = Math.atan2(dz, dx), flute = 0.8 * Math.abs(Math.cos(2.5 * a + l.phase));
            double[] b = l.bare ? null : bowl(l, q, a);
            for (int up = 0; up <= l.high + 1; up++) {
                int y = l.foot + up;
                boolean stem = q <= 2.4 + 0.02 * l.wide + flute + 3.2 * Math.exp(-up / 2.8) && up <= (l.bare ? l.high + 7 * (rough(px, y, pz, 4, 5000) - 0.5) : l.high - 0.2 * l.wide - 1);
                boolean dish = b != null && up >= b[0] && up <= b[1];
                if (!stem && !dish) continue;
                double n = rough(px, y, pz, 6, 4000), fine = rough(px, y, pz, 3, 4600);
                if (!stem && gone(l, q, a, fine)) continue;
                // Eaten through here and there; the great bowl and stems still hold.
                if (!stem && !great && 0.6 * n + 0.4 * fine < 0.3 || stem && q > 2.2 && fine < 0.2) continue;
                boolean top = dish && up + 1 > b[1];
                pile.put(px, y, pz, top && q < b[2] - 2 && noise.even(px, pz, 5, 747) > 0.4 ? MOSS : flesh(px, y, pz, dish && q > b[2] - 1.5));
            }
        }
    }

    // The ramp ----------------------------------------------------------------------------------

    private double[] gap(double at) { for (double[] g : gaps) if (at > g[0] && at < g[1]) return g; return null; }
    private BlockState concrete(int px, int y, int pz) { return ROAD[(int) (Math.clamp(0.7 * noise.even(px + 0.4 * y, pz, 7, 748) + 0.3 * noise.hash(px * 5L + y, pz, 749), 0, 0.999) * ROAD.length)] == ROAD[2] ? ROAD[0] : ROAD[(int) (noise.hash(px * 5L + y, pz, 749) * 2)]; }

    private void ramp(Masonry pile, RandomSource r) {
        // A length beyond the end still hangs on its pier, out of reach.
        double beyond = end + 13 + 5 * r.nextDouble(), stub = beyond + 9 + 6 * r.nextDouble();
        int w = (int) ring + 9;
        for (int px = x - w; px <= x + w; px++) for (int pz = z - w; pz <= z + w; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, off = Math.hypot(cx - x - 0.5, cz - z - 0.5) - ring, at = along(cx, cz), fine = noise.even(cx, cz, 3.2, 750);
            if (Math.abs(off) > 6.2 || at > stub) continue;
            int y = deck(at);
            boolean over = at > end;
            double[] g = gap(at);
            // Broken edges run ragged.
            double cut = 2.4 * (fine - 0.5);
            boolean there = over ? at > beyond + cut && at < stub + 2 * cut : g == null || at < g[0] + 1.2 + cut || at > g[1] - 1.2 + cut;
            // The outer edge has crumbled in places.
            if (there && Math.abs(off) > 4.2 && noise.even(cx, cz, 6, 751) > 0.72) there = false;
            if (!over) for (int h = 1; h <= 4; h++) if (y + h <= dug(px, pz) || pile.get(px, y + h, pz) != null) pile.put(px, y + h, pz, AIR);
            if (there) {
                for (int h = 0; h > -3; h--) if (h > -2 || Math.abs(off) < 4.6) pile.put(px, y + h, pz, h == 0 && fine > 0.68 && Math.abs(off) > 1.6 ? MOSS : concrete(px, y + h, pz));
                boolean open = wards.stream().anyMatch(v -> Math.abs(v.at - at) < v.size + 1) && off > 0 || at < 5 || at > end - 9 && off < 0;
                if (Math.abs(off) > 5.2 && !open && noise.even(cx, cz, 4, 752) > 0.35) pile.put(px, y + 1, pz, concrete(px, y + 1, pz));
            } else if (g != null && Math.abs(off + 0.8 * Math.sin(at)) < 1.7) {
                // Boards laid over since.
                double k = noise.hash(px, pz, 753);
                if (Math.abs(off) < 1 || k > 0.2) pile.put(px, y, pz, PLANK);
                if (Math.abs(off) < 1) pile.put(px, y - 1, pz, BEAM.setValue(BlockStateProperties.AXIS, Math.abs(Math.sin(angle(at))) > 0.7 ? Direction.Axis.X : Direction.Axis.Z));
            }
        }
        for (double at = 9; at < stub; at += 21) {
            boolean broken = gap(at) != null || at > end + 2 && at < beyond;
            pier(pile, at, broken ? dug(at, ring) + (int) ((deck(at) - dug(at, ring)) * (0.25 + 0.3 * r.nextDouble())) : deck(at) - 2, broken);
        }
        pier(pile, (beyond + stub) / 2, deck(end) - 2, false);
    }

    private void pier(Masonry pile, double at, int top, boolean broken) {
        int[] m = on(at, ring);
        int foot = dug(m[0], m[1]) - 3;
        for (int px = m[0] - 6; px <= m[0] + 6; px++) for (int pz = m[1] - 6; pz <= m[1] + 6; pz++) {
            double off = Math.hypot(px + 0.5 - x - 0.5, pz + 0.5 - z - 0.5) - ring, side = Math.abs(Math.IEEEremainder(along(px + 0.5, pz + 0.5) - at, 2 * Math.PI * ring)), q = Math.hypot(off, side);
            for (int y = foot; y <= top; y++) {
                double head = broken ? 0 : Math.clamp(y - top + 4, 0, 4);
                if (q > 2.3 && !(side < 1.8 && Math.abs(off) < 2.3 + head) || broken && y > top - 4 * rough(px, y, pz, 2.5, 5200)) continue;
                if (pile.get(px, y, pz) == null || !pile.solid(px, y, pz)) pile.put(px, y, pz, noise.even(px, pz + y, 5, 754) > 0.78 ? WORN[0] : concrete(px, y, pz));
            }
            // Rods stand out of what broke.
            if (broken && q < 2 && noise.hash(px, pz, 755) > 0.7) for (int y = top - 3; y < top + 2; y++) if (pile.get(px, y, pz) == null) pile.put(px, y, pz, BARS);
        }
    }

    /** A shell of pale stone grown onto the side of the ramp, with a round door, a small window and what a sick bed needs. */
    private void ward(Masonry pile, RandomSource r, Ward v) {
        double mid = ring + 5 + 0.55 * v.size, a = angle(v.at), cx = x + 0.5 + mid * Math.cos(a), cz = z + 0.5 + mid * Math.sin(a), ux = Math.cos(a), uz = Math.sin(a);
        int y = deck(v.at), w = (int) v.size + 2;
        for (int px = (int) cx - w; px <= cx + w; px++) for (int pz = (int) cz - w; pz <= cz + w; pz++) {
            double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, q = Math.hypot(dx, dz), out = dx * ux + dz * uz, side = Math.abs(dx * uz - dz * ux);
            if (q > v.size) continue;
            for (int h = -(int) (1.5 * v.size); h <= v.size + 1; h++) {
                double wide = h <= 0 ? v.size * Math.sqrt(Math.max(0, 1 + h / (1.5 * v.size))) : v.size * Math.sqrt(Math.max(0, 1 - Math.pow((h - 1) / (v.size + 0.6), 2)));
                if (q > wide) continue;
                boolean shell = h <= 0 || q > wide - 1.2 || h > v.size - 1;
                if (!shell) { pile.put(px, y + h, pz, AIR); continue; }
                double n = rough(px, y + h, pz, 4, 5400);
                // Broken open on the far side.
                if (h > 1 && n > 0.66 && out > 0) continue;
                boolean door = out < 0 && side < 1.6 && h > 0 && h <= (side < 0.9 ? 3 : 2), window = out > 0 && side < 1 && h == 2;
                if (door || window) { pile.put(px, y + h, pz, AIR); continue; }
                if (h <= 0 && dug(px, pz) > y + h) continue;
                pile.put(px, y + h, pz, h == 0 ? noise.hash(px, pz, 756) < 0.5 ? CREAM[0] : CREAM[3] : flesh(px, y + h, pz, h > v.size - 1.5));
            }
        }
        // Straw to lie on, a lamp, and something the healers used.
        double t = a + Math.PI / 2;
        BlockState[] kept = {named("hay_block"), GLOW, named(r.nextBoolean() ? "brewing_stand" : "composter"), Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3), null};
        double[] turn = {t, t + 0.75, t + Math.PI, t + Math.PI - 0.75, a + 0.35};
        for (int k = 0; k < kept.length; k++) {
            double d = v.size - 1.9;
            int px = (int) Math.floor(cx + d * Math.cos(turn[k])), pz = (int) Math.floor(cz + d * Math.sin(turn[k]));
            if (!pile.solid(px, y, pz) || pile.solid(px, y + 1, pz)) continue;
            if (kept[k] != null) pile.put(px, y + 1, pz, kept[k]);
            else if (v == wards.get(wards.size() - 1)) chest(pile, r, px, y + 1, pz, "hoard");
            else store(pile, r, px, y + 1, pz, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP), "barrel", "elysium_atlas:chests/court/store");
        }
    }

    /** From the end of the ramp into the great bowl. */
    private void bridge(Masonry pile) {
        double a = angle(end - 4), ux = Math.cos(a), uz = Math.sin(a);
        Lily l = lilies.get(0);
        int y = deck(end - 4);
        for (double t = l.wide * 0.7; t < l.wide + 9; t += 0.4) for (double off = -1.4; off <= 1.4; off += 0.4) {
            int px = (int) Math.floor(l.cx + t * ux - off * uz), pz = (int) Math.floor(l.cz + t * uz + off * ux);
            for (int h = 1; h <= 3; h++) if (pile.get(px, y + h, pz) != null) pile.put(px, y + h, pz, AIR);
            boolean ends = pile.solid(px, y, pz) || pile.solid(px, y - 1, pz) || t < l.wide * 0.86;
            if (ends) continue;
            pile.put(px, y, pz, PLANK);
            if (Math.abs(off) < 0.6) pile.put(px, y - 1, pz, BEAM.setValue(BlockStateProperties.AXIS, Math.abs(ux) > Math.abs(uz) ? Direction.Axis.X : Direction.Axis.Z));
        }
    }

    // What fell, and what grows -----------------------------------------------------------------

    /** Bowls that came down, lying on edge, half sunk; and lumps of them about. */
    private void fallen(Masonry pile, RandomSource r) {
        int many = 3 + r.nextInt(3);
        for (int n = 0, k = 0; n < 60 && k < many; n++) {
            double a = way + (r.nextDouble() - 0.5) * 4.4, d = 28 + 34 * r.nextDouble(), wide = 9 + 6 * r.nextDouble(), cx = x + d * Math.cos(a), cz = z + d * Math.sin(a);
            if (aside(cx, cz) < wide + 4 || along(cx, cz) < end + 14 && Math.abs(d - ring) < wide + 7 || inside(pools.get(0), cx, cz) > -wide) continue;
            k++;
            double tilt = 0.5 + 0.8 * r.nextDouble(), to = r.nextDouble() * 2 * Math.PI, ux = Math.cos(to), uz = Math.sin(to), c = Math.cos(tilt), s = Math.sin(tilt);
            Lily l = new Lily(0, 0, 0, 0.42 * wide + 3, wide, 7 + r.nextInt(4), 6 * r.nextDouble(), r.nextDouble() * 6, 0.5 + 0.8 * r.nextDouble(), false);
            int w = (int) wide + 3, foot = dug((int) Math.floor(cx), (int) Math.floor(cz));
            for (int px = (int) cx - w; px <= cx + w; px++) for (int pz = (int) cz - w; pz <= cz + w; pz++) for (int y = foot - 5; y <= foot + 1.6 * wide; y++) {
                double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, u = dx * ux + dz * uz, v = -dx * uz + dz * ux, h = y - foot - 0.55 * wide * s, u2 = u * c + h * s, up = -u * s + h * c + l.high;
                double q = Math.hypot(u2, v), b = Math.atan2(v, u2);
                double[] in = bowl(l, q, b);
                if (in == null || up < in[0] || up > in[1] || y < dug(px, pz) - 2) continue;
                double fine = rough(px, y, pz, 3, 4600);
                if (gone(l, q, b, fine) || fine < 0.22) continue;
                pile.put(px, y, pz, flesh(px, y, pz, q > in[2] - 1.5));
            }
        }
        for (int n = 60 + r.nextInt(50); n > 0; n--) {
            double a = r.nextInt(3) == 0 ? r.nextDouble() * 2 * Math.PI : way + r.nextGaussian(), d = 16 + 56 * r.nextDouble(), size = 0.7 + 1.9 * r.nextDouble() * r.nextDouble(), cx = x + d * Math.cos(a), cz = z + d * Math.sin(a);
            if (aside(cx, cz) < 4 + size) continue;
            int y = dug((int) Math.floor(cx), (int) Math.floor(cz)), w = (int) Math.ceil(size);
            for (int i = -w; i <= w; i++) for (int j = -w; j <= w; j++) for (int h = -w; h <= w; h++) if (i * i + j * j + 1.5 * h * h <= size * size + 0.3)
                pile.put((int) Math.floor(cx) + i, y + 1 + h, (int) Math.floor(cz) + j, flesh((int) cx + i, y + h, (int) cz + j, n % 3 == 0));
        }
    }

    /** Old cypresses with their feet in the pools. */
    private void cypresses(Masonry pile, RandomSource r) {
        for (Pool p : pools) {
            if (p == pools.get(0) || r.nextInt(5) < 2) continue;
            double a = r.nextDouble() * 2 * Math.PI, cx = p.cx + (p.wide - 2) * Math.cos(a), cz = p.cz + (p.wide - 2) * Math.sin(a);
            int foot = dug((int) Math.floor(cx), (int) Math.floor(cz)) - 1, high = 12 + r.nextInt(8);
            if (aside(cx, cz) < 6 || lilies.stream().anyMatch(l -> Math.hypot(l.cx - cx, l.cz - cz) < 0.8 * l.wide)) continue;
            cypress(pile, r, cx, cz, foot, high, p.phase);
        }
    }
    void cypress(Masonry pile, RandomSource r, double cx, double cz, int foot, int high, double phase) {
        for (int up = 0; up <= high; up++) {
            double wide = 0.9 + 2.6 * Math.exp(-up / 2.2);
            for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) {
                double q = Math.hypot(i, j), b = Math.atan2(j, i);
                if (q <= wide * (up < 6 ? 0.75 + 0.25 * Math.cos(5 * b + phase) : 1)) pile.put((int) Math.floor(cx) + i, foot + up, (int) Math.floor(cz) + j, BEAM);
            }
        }
        for (int n = 6 + r.nextInt(3); n > 0; n--) {
            double b = r.nextDouble() * 2 * Math.PI, d = n < 3 ? 0 : 3.2 * r.nextDouble(), wide = 2.3 + 1.5 * r.nextDouble(), up = high - 6 + 7 * r.nextDouble();
            for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) for (int h = -2; h <= 2; h++) {
                int px = (int) Math.floor(cx + d * Math.cos(b)) + i, pz = (int) Math.floor(cz + d * Math.sin(b)) + j, y = foot + (int) up + h;
                if (Math.sqrt(i * i + j * j + 2.4 * h * h) < wide + 0.7 * (noise.hash(px * 3L + y, pz, 757) - 0.5) && pile.get(px, y, pz) == null) pile.put(px, y, pz, LEAF);
            }
        }
    }

    /** Gray moss in long beards under rims and boughs. */
    private void beards(Masonry pile, RandomSource r) {
        List<int[]> under = new ArrayList<>();
        pile.each((px, y, pz, state) -> { if ((state.isSolidRender() || state.is(LEAF.getBlock())) && y > dug(px, pz) + 7 && noise.hash(px * 11L + y, pz, 758) < (state.is(LEAF.getBlock()) ? 0.13 : 0.07)) under.add(new int[]{px, y, pz}); });
        under.sort(java.util.Comparator.<int[]>comparingInt(p -> p[0]).thenComparingInt(p -> p[2]).thenComparingInt(p -> p[1]));
        for (int[] p : under) {
            int long_ = 1 + (int) (7 * r.nextDouble() * r.nextDouble()), n = 0;
            while (n < long_ && pile.get(p[0], p[1] - n - 1, p[2]) == null && p[1] - n - 1 > dug(p[0], p[2]) + 2) n++;
            for (int k = 1; k <= n; k++) pile.put(p[0], p[1] - k, p[2], BEARD.setValue(net.minecraft.world.level.block.HangingMossBlock.TIP, k == n));
        }
    }

    private void water(Masonry pile) {
        for (Pool p : pools) {
            int w = (int) (1.2 * p.wide) + 1;
            for (int px = (int) p.cx - w; px <= p.cx + w; px++) for (int pz = (int) p.cz - w; pz <= p.cz + w; pz++) {
                if (pool(px, pz) != p) continue;
                for (int y = dug(px, pz) + 1; y < p.rim; y++) { BlockState there = pile.get(px, y, pz); if (there == null || there.isAir()) pile.put(px, y, pz, WATER); }
            }
        }
        // One fall is left. It wells up in a hole through the great bowl, over the spring.
        int[] f = spout();
        if (f == null) return;
        int top = Integer.MIN_VALUE;
        for (int y = summit(); y > pools.get(0).rim; y--) if (pile.solid(f[0], y, f[1])) { top = y; break; }
        if (top == Integer.MIN_VALUE) return;
        for (Direction to : Direction.Plane.HORIZONTAL) pile.put(f[0] + to.getStepX(), top, f[1] + to.getStepZ(), CREAM[0]);
        pile.put(f[0], top, f[1], WATER);
        for (int y = top - 1; y >= pools.get(0).rim; y--) pile.put(f[0], y, f[1], FALL);
    }
    /** Where the great bowl's sound side comes nearest over the middle of the spring. */
    private int[] spout() {
        Lily l = lilies.get(0);
        double a = Math.atan2(z + 0.5 - l.cz, x + 0.5 - l.cx);
        for (double d = 0.8 * l.wide; d > 5; d -= 0.5) {
            int px = (int) Math.floor(l.cx + d * Math.cos(a)), pz = (int) Math.floor(l.cz + d * Math.sin(a));
            if (pool(px, pz) == pools.get(0) && apart(a, l.bite) > l.gone + 0.15) return new int[]{px, pz};
        }
        return null;
    }

    // Those who are still here ------------------------------------------------------------------

    /** White water on teal. */
    static final Guards.Colors TEAL = new Guards.Colors(0x22E0CC, "gold", "flow", "cyan", "flow", "white", "border", "white");
    private enum Soul { PATIENT, HEALER, CAPTAIN, GIANT }

    /**
     * The patients could not die, and drowned in what kept them alive; the healers still make their rounds. Patients rise by the
     * spring and the pools with the healers among them, one giant of them below, and the captain keeps the great bowl. Guardians
     * watch the spring. On the road someone leads an armadillo about, brush in hand.
     */
    private void guards(Masonry pile, RandomSource r) {
        double[] s = path(20);
        soul(pile, (int) Math.floor(s[0] + 3.4 * Math.cos(begin + Math.PI / 2)), (int) Math.floor(s[1] + 3.4 * Math.sin(begin + Math.PI / 2)), 4 + r.nextInt(2), 2, new int[]{3, 1, 0, 0});
        double[] g = path(ring + 12);
        soul(pile, (int) Math.floor(g[0] + 3.4 * Math.cos(begin - Math.PI / 2)), (int) Math.floor(g[1] + 3.4 * Math.sin(begin - Math.PI / 2)), 1, 1, new int[]{0, 0, 0, 1});
        Lily l = lilies.get(0);
        double a = angle(end - 4);
        int[] c = {(int) Math.floor(l.cx + 0.35 * l.wide * Math.cos(a)), (int) Math.floor(l.cz + 0.35 * l.wide * Math.sin(a))};
        soul(pile, c[0], top(pile, c[0], c[1]) + 1, c[1], 1, 1, new int[]{0, 0, 1, 0});
        if (!wards.isEmpty()) { Ward w = wards.get(wards.size() / 2); int[] q = on(w.at, ring + 5 + 0.55 * w.size); soul(pile, q[0], deck(w.at) + 1, q[1], 3, 1, new int[]{2, 2, 0, 0}); }
        Pool p = pools.get(0);
        for (int n = 1 + r.nextInt(2); n > 0; n--) {
            CompoundTag one = being("guardian", r);
            one.putBoolean("PersistenceRequired", true);
            double b = r.nextDouble() * 2 * Math.PI;
            pile.live((int) Math.floor(p.cx + 4.5 * Math.cos(b)), p.rim - 2, (int) Math.floor(p.cz + 4.5 * Math.sin(b)), one);
        }
        // The armadillo is on a lead, and is brushed for its scutes, as anyone may.
        CompoundTag keeper = who(Soul.HEALER), pet = being("armadillo", r), held = new CompoundTag();
        int[] id = {r.nextInt(), r.nextInt(), r.nextInt(), r.nextInt()};
        keeper.putIntArray("UUID", id);
        keeper.putBoolean("PersistenceRequired", true);
        keeper.getCompoundOrEmpty("equipment").put("mainhand", Guards.item("brush"));
        keeper.getCompoundOrEmpty("drop_chances").putFloat("mainhand", 0.25f);
        held.putIntArray("UUID", id);
        pet.put("leash", held);
        pet.putBoolean("PersistenceRequired", true);
        double[] q = path(ring + 22 + 6 * r.nextDouble());
        int px = (int) Math.floor(q[0]), pz = (int) Math.floor(q[1]);
        pile.live(px, dug(px, pz) + 1, pz, keeper);
        pile.live(px + 1, dug(px + 1, pz) + 1, pz, pet);
    }
    private int top(Masonry pile, int px, int pz) { for (int y = summit(); y > base; y--) if (pile.solid(px, y, pz)) return y; return dug(px, pz); }
    private void soul(Masonry pile, int px, int pz, int all, int atOnce, int[] weights) { soul(pile, px, dug(px, pz) + 1, pz, all, atOnce, weights); }
    static void soul(Masonry pile, int px, int y, int pz, int all, int atOnce, int[] weights) {
        List<Guards.Post> posts = new ArrayList<>();
        for (Soul s : Soul.values()) if (weights[s.ordinal()] > 0) posts.add(new Guards.Post(who(s), weights[s.ordinal()]));
        Guards.spawner(pile, new int[]{px, pz}, y, all, atOnce, "drowned", posts);
    }

    /** All have something on their heads, or the day would burn them. None of it is dropped. */
    private static CompoundTag who(Soul who) {
        CompoundTag one = new CompoundTag(), worn = new CompoundTag(), none = new CompoundTag();
        one.putString("id", "minecraft:drowned");
        for (String[] part : Guards.PARTS) {
            boolean head = part[0].equals("head"), chest = part[0].equals("chest"), low = !head && !chest;
            CompoundTag pale = Guards.armor(TEAL, "netherite", part, "matcha:electrum"), mail = Guards.armor(TEAL, "chainmail", part, null);
            switch (who) {
                case PATIENT -> { if (head) worn.put(part[0], mail); else if (low) worn.put(part[0], Guards.armor(TEAL, "leather", part, null)); }
                // Robes, and a hood.
                case HEALER -> worn.put(part[0], Guards.armor(TEAL, "leather", part, null));
                case CAPTAIN -> worn.put(part[0], head ? Guards.banner(TEAL) : chest ? mail : pale);
                case GIANT -> worn.put(part[0], pale);
            }
        }
        if (who == Soul.CAPTAIN) worn.put("mainhand", Guards.item("trident"));
        if (who == Soul.GIANT) worn.put("mainhand", Guards.item("mace"));
        for (String slot : worn.keySet()) none.putFloat(slot, 0);
        one.put("equipment", worn);
        one.put("drop_chances", none);
        if (who == Soul.PATIENT) Guards.strong(one, 14, null);
        if (who == Soul.GIANT) Guards.strong(one, 60, new double[]{1.5, 0.6, 0.2});
        return one;
    }
}
