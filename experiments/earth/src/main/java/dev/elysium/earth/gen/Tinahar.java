package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The capital of the desert wardens: giant jars of mud, shoulder to shoulder in a ring about the gate they shut in. The earth
 * they were raised from is taking them back: the slope behind has slumped against them and sand has drifted up their sides.
 * One has split open, and shows the old steel tank it was built around; others have lost their necks, or all but their foot.
 *
 * <p>The seed draws the ring, how many jars there are and how each is shaped and broken, which one holds the tank, the stairs
 * inside, the gate, what fell and where the sand lies. The land decides where the way in faces: away from the high ground.
 */
final class Tinahar extends Ruin {
    static final int WIDE = 126;
    private static final int PATH = 100, NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final BlockState AIR = Masonry.AIR, BRICK = named("mud_bricks"), MUD = named("packed_mud"), CLAY = named("orange_terracotta"), SAND = Blocks.SAND.defaultBlockState(),
            PLANK = named("oak_planks"), BEAM = named("stripped_oak_log"), GLOW = named("ochre_froglight"), POT = named("decorated_pot");
    private static final BlockState[] LIP = {named("white_terracotta"), named("calcite"), named("white_terracotta")},
            TANK = {named("waxed_exposed_copper"), named("waxed_exposed_cut_copper"), named("waxed_weathered_copper"), named("brown_terracotta"), named("waxed_exposed_copper")},
            GATE = {named("tuff_bricks"), named("polished_tuff"), named("tuff_bricks"), named("chiseled_tuff_bricks")};
    /** The outline of a jar from foot to lip: share of its height, share of its girth. */
    private static final double[] UP = {0, 0.12, 0.38, 0.62, 0.8, 0.89, 0.94, 1}, OUT = {0.78, 0.92, 1, 0.88, 0.55, 0.36, 0.37, 0.5};

    /**
     * One jar. What stands of it ends at {@code lim}; a rent runs down its side from there, or none where {@code wide} is 0.
     * @param cx its middle  @param cut the way the rent faces  @param low share of the height the rent comes down to
     */
    private record Jar(double cx, double cz, double girth, double high, double lim, double cut, double wide, double low, double door, int hand, double band, double shade, boolean tank, Stair stair) {
        double out(double up) {
            double k = Math.clamp(up / high, 0, 1);
            int i = 0;
            while (i < UP.length - 2 && k > UP[i + 1]) i++;
            return girth * (OUT[i] + (OUT[i + 1] - OUT[i]) * (k - UP[i]) / (UP[i + 1] - UP[i])) + 3.2 * Math.exp(-Math.max(0, up) / 3);
        }
        double shell(double up) { return 2.7 - Math.clamp(up / high, 0, 1); }
        double in(double up) { return out(up) - shell(up); }
        boolean whole() { return lim >= high; }
    }
    /** A stair that climbs round the inside of a jar: where it stands after each small part of the turn, and the floor it leads to. */
    private record Stair(double from, double[] up, int floor) {
        static final double PART = Math.PI / 180;
        double turned() { return (up.length - 1) * PART; }
    }

    private final double way, ring, bend;
    private final List<Jar> jars = new ArrayList<>();
    private final double[] road = new double[PATH];
    /** The gate: how many ribs, which way they lean, and how high the tallest. */
    private final int ribs;
    private final double lean, tall;
    private final Map<String, Integer> mounts;

    Tinahar(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, Map<String, Integer> mounts) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.mounts = mounts;
        land = this.land;
        stone = GateHall.Stone.of("mud_bricks mud_bricks packed_mud mud_bricks", "packed_mud", "packed_mud", "white_terracotta", "chiseled_tuff_bricks", "stripped_oak_log");
        RandomSource r = RandomSource.create(seed ^ 0x54494E41484152L);
        // Away from the high ground, and where the road stays easy.
        double kindest = -1e9, from = 0;
        for (int k = 0; k < 24; k++) {
            double a = k * Math.PI / 12, h = 2 * r.nextDouble(), last = base;
            for (int s = 40; s <= 112; s += 12) {
                double there = land.applyAsDouble(x + s * Math.cos(a), z + s * Math.sin(a));
                h -= 0.12 * Math.max(-6, there - base) + 0.5 * Math.max(0, Math.abs(there - last) - 5);
                last = there;
            }
            if (h > kindest) { kindest = h; from = a; }
        }
        way = from;
        ring = 29 + 6 * r.nextDouble();
        bend = (5 + 8 * r.nextDouble()) * (r.nextBoolean() ? 1 : -1);
        ribs = 7 + r.nextInt(4);
        lean = (0.2 + 0.35 * r.nextDouble()) * (r.nextBoolean() ? 1 : -1);
        tall = 14 + 7 * r.nextDouble();
        jars(r);

        double h = base;
        for (int s = 0; s < PATH; s++) {
            double[] p = path(s);
            road[s] = h = s < ring + 6 ? base : Math.clamp(land.applyAsDouble(p[0], p[1]), h - 0.6, h + 0.6);
        }
    }

    /** Sets the jars round the ring, touching or nearly, with the way in between the first and the last. */
    private void jars(RandomSource r) {
        double mouth = (6.5 + 1.5 * r.nextDouble()) / ring, room = 2 * Math.PI - 2 * mouth;
        List<Double> girths = new ArrayList<>();
        double used = 0;
        while (true) {
            double g = 11 + 7.5 * r.nextDouble(), takes = 2 * Math.asin((g - 1) / ring);
            if (used + takes > room + 0.12) break;
            girths.add(g); used += takes;
        }
        int n = girths.size();
        double gap = (room - used) / n;
        // The one with the tank stands to one side, where the way in shows it; the tallest across from it or beyond.
        boolean left = r.nextBoolean();
        int tank = left ? 1 : n - 2, tallest = left ? n - 2 - r.nextInt(2) : 1 + r.nextInt(2);
        if (tallest == tank) tallest = n / 2;
        double at = way + mouth;
        int stubs = 0;
        for (int k = 0; k < n; k++) {
            double g = girths.get(k), half = Math.asin((g - 1) / ring), a = at + gap / 2 + half;
            at += 2 * half + gap;
            if (k == tank) g = Math.max(g, 15.5);
            double cx = x + 0.5 + ring * Math.cos(a), cz = z + 0.5 + ring * Math.sin(a), in = a + Math.PI, high = g * (2.9 + 1.1 * r.nextDouble());
            double cut = 0, wide = 0, low = 0, lim = high + 1;
            // By the way in they are low, so that the ring stands open there.
            boolean front = k == 0 || k == n - 1;
            if (k == tallest) {
                // Still whole to its lip, but cracked from there to the belly, on the side that one comes from.
                high = g * (4.2 + 0.6 * r.nextDouble()); lim = high + 1;
                cut = way + (r.nextDouble() - 0.5) * 1.4; wide = 0.32 + 0.25 * r.nextDouble(); low = 0.34 + 0.2 * r.nextDouble();
            }
            else if (k == tank) { cut = way + (left ? 1 : -1) * (0.15 + 0.5 * r.nextDouble()); wide = 0.85 + 0.35 * r.nextDouble(); low = 0.06 + 0.08 * r.nextDouble(); lim = high * (0.78 + 0.1 * r.nextDouble()); }
            else if (front || stubs < 1 && r.nextInt(3) == 0) { lim = high * (front ? 0.2 + 0.25 * r.nextDouble() : 0.45 + 0.2 * r.nextDouble()); if (!front) stubs++; }
            else if (r.nextInt(3) > 0) lim = high * (0.6 + 0.3 * r.nextDouble());
            if (k != tank && k != tallest && !front && r.nextInt(3) > 0) { cut = in + (r.nextDouble() - 0.5) * 2.2; wide = 0.28 + 0.4 * r.nextDouble(); low = 0.42 + 0.25 * r.nextDouble(); }
            int hand = r.nextBoolean() ? 1 : -1;
            double band = 0.56 + 0.12 * r.nextDouble();
            Jar bare = new Jar(cx, cz, g, high, lim, cut, wide, low, in, hand, band, r.nextDouble(), k == tank, null);
            double goal = Math.min(0.6 * high, lim - 9);
            jars.add(k == tank || goal < 12 ? bare : new Jar(cx, cz, g, high, lim, cut, wide, low, in, hand, band, bare.shade, false, stair(bare, goal, 0.62 + 0.12 * r.nextDouble())));
        }
    }

    private Stair stair(Jar j, double goal, double slope) {
        List<Double> up = new ArrayList<>();
        double y = 0;
        while (y < goal) { up.add(y); y += slope * (j.in(y) - 1.4) * Stair.PART; }
        int floor = (int) goal;
        up.add((double) floor);
        return new Stair(j.door + j.hand * 3.2 / j.in(0), up.stream().mapToDouble(d -> Math.min(d, floor)).toArray(), floor);
    }

    // Shape --------------------------------------------------------------------------------------

    private static double apart(double a, double b) { return Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI)); }

    private double[] path(double s) {
        double off = bend * Math.sin(Math.clamp((s - ring - 12) / (PATH - ring - 12), 0, 1) * Math.PI * 1.3);
        return new double[]{x + 0.5 + s * Math.cos(way) - off * Math.sin(way), z + 0.5 + s * Math.sin(way) + off * Math.cos(way)};
    }
    /** The way the road leaves, and where it ends. */
    double faces() { return way; }
    double[] end() { return path(PATH - 2); }
    double ring() { return ring; }
    private double aside(double cx, double cz) {
        double s = Math.hypot(cx - x - 0.5, cz - z - 0.5);
        if (s >= PATH - 1 || Math.cos(Math.atan2(cz - z - 0.5, cx - x - 0.5) - way) < 0.3) return 1e9;
        double[] p = path(s);
        return Math.hypot(cx - p[0], cz - p[1]);
    }
    /** Value noise in the round, 0..1. */
    private double rough(double px, double y, double pz, double size, int salt) {
        double k = y / size;
        int i = (int) Math.floor(k);
        double t = k - i;
        t = t * t * (3 - 2 * t);
        return 0.5 + 0.5 * (noise.at(px, pz, size, salt + 13 * (i & 63)) * (1 - t) + noise.at(px, pz, size, salt + 13 * (i + 1 & 63)) * t);
    }

    /** Blocks outside the ring of jars and the walls between them: below zero within. */
    private double outside(double cx, double cz) {
        double e = Math.hypot(cx - x - 0.5, cz - z - 0.5) - ring - 2;
        for (Jar j : jars) e = Math.min(e, Math.hypot(cx - j.cx, cz - j.cz) - j.out(0));
        return e;
    }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, d = Math.hypot(cx - x - 0.5, cz - z - 0.5);
        if (d > WIDE) return natural;
        double e = outside(cx, cz), h = natural;
        if (e <= 0) h = base;
        else if (e < 60) {
            // Behind, the slope has slumped against the jars; at the sides, sand has drifted up them.
            double back = 0.5 - 0.5 * Math.cos(apart(Math.atan2(cz - z, cx - x), way)), n = noise.even(cx, cz, 17, 710);
            double bank = 25 * back * back * (0.4 + 0.85 * n) + 9 * Math.max(0, noise.at(cx, cz, 23, 711)) * (1 - 0.6 * back) - 1;
            double foot = base + bank * Math.exp(-e / (7 + 9 * n));
            double over = foot - natural;
            h = natural + Math.signum(over) * Math.max(0, Math.abs(over) - e * (over > 0 ? 0.55 : 0.9));
        }
        double aside = aside(cx, cz);
        if (d > ring - 6 && aside < 40) {
            double over = road[(int) d] - h, bank = Math.max(0, aside - 2.8);
            h += Math.signum(over) * Math.max(0, Math.abs(over) - bank * (over > 0 ? 0.9 : 1.3));
        }
        return Math.round(h);
    }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, d = Math.hypot(cx - x - 0.5, cz - z - 0.5), mix = 0.55 * noise.even(px, pz, 6, 712) + 0.45 * noise.hash(px, pz, 713);
        if (d > WIDE - 2) return null;
        double e = outside(cx, cz);
        if (e <= 0) return mix < 0.42 ? MUD : mix < 0.55 ? BRICK : mix < 0.62 ? SAND : Blocks.COARSE_DIRT.defaultBlockState();
        if (aside(cx, cz) < 2.4 && mix < 0.9 - 0.5 * d / PATH) return mix < 0.4 ? MUD : Blocks.COARSE_DIRT.defaultBlockState();
        // Washed mud under the jars, thinning out into the country's own soil.
        double far = e / 26;
        return mix < 0.75 - far ? noise.even(px, pz, 9, 714) < 0.5 ? MUD : Blocks.COARSE_DIRT.defaultBlockState() : null;
    }
    @Override double trees(int px, int pz) { return Math.clamp((outside(px + 0.5, pz + 0.5) - 7) / 20, 0, 1) * Math.clamp((aside(px + 0.5, pz + 0.5) - 3) / 6, 0, 1); }
    @Override boolean covers(int px, int pz) { return outside(px + 0.5, pz + 0.5) < 3; }
    @Override int summit() { double top = tall + 4; for (Jar j : jars) top = Math.max(top, Math.min(j.high, j.lim) + 4); return base + (int) top; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < ring + 60 ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    /** Dead as the place is, those who guard it are there from the start. */
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int[] approach() { double[] p = path(PATH - 12); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }

    private int[] spot(Jar j, double angle, double d) { return new int[]{(int) Math.floor(j.cx + d * Math.cos(angle)), (int) Math.floor(j.cz + d * Math.sin(angle))}; }
    /** Where the stair comes out on its floor, and the floor's middle. */
    private Jar loft() { return jars.stream().filter(j -> j.stair != null).max(java.util.Comparator.comparingInt(j -> j.stair.floor)).orElse(null); }
    private Jar tank() { return jars.stream().filter(Jar::tank).findFirst().orElseThrow(); }

    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        all.put("court", new int[]{(int) (x + 15 * Math.cos(way)), base + 1, (int) (z + 15 * Math.sin(way))});
        Jar t = tank(), l = loft();
        all.put("tank", new int[]{(int) Math.floor(t.cx), base + 1, (int) Math.floor(t.cz)});
        if (l != null) all.put("loft", new int[]{(int) Math.floor(l.cx), base + l.stair.floor + 1, (int) Math.floor(l.cz)});
        int n = 0;
        for (Jar j : jars) if (j.stair != null && j != l) all.put("jar " + ++n, new int[]{(int) Math.floor(j.cx), base + j.stair.floor + 1, (int) Math.floor(j.cz)});
        return all;
    }

    /** Silt in a jar that broke, the foot of the old tank, under the lips that fell, and the heap outside the wall. */
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        Jar t = tank();
        int[] foot = spot(t, t.door + 2.2, 4);
        all.add(new Buried(foot[0], base, foot[1], "old_world"));
        jars.stream().filter(j -> silted(j)).limit(2).forEach(j -> { int[] p = spot(j, j.door + Math.PI, j.in(0) * 0.35); all.add(new Buried(p[0], silt(j, p[0], p[1]), p[1], from + "well")); });
        for (int k = -1; k <= 1; k += 2) {
            double a = way + k * (0.75 + 0.2 * noise.hash(x, k, 720)), d = ring;
            while (outside(x + 0.5 + d * Math.cos(a), z + 0.5 + d * Math.sin(a)) < 5) d++;
            all.add(find(x + 0.5 + d * Math.cos(a), z + 0.5 + d * Math.sin(a), from + (k < 0 ? "hall" : "pit")));
            all.add(find(x + 0.5 + (d + 3) * Math.cos(a + 0.09), z + 0.5 + (d + 3) * Math.sin(a + 0.09), from + (k < 0 ? "hall" : "pit")));
        }
        return all;
    }

    @Override String plan() {
        return "tinahar ring " + (int) ring + " faces " + (int) Math.toDegrees(way) + " jars " + jars.size() + " standing " + jars.stream().map(j -> (int) Math.min(j.high, j.lim) + (j.tank ? "t" : j.stair != null ? "s" : "")).toList() + " ribs " + ribs;
    }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x4A415253L);
        Masonry pile = new Masonry(base);
        fallen(pile, r);
        shells(pile);
        way(pile);
        for (Jar j : jars) {
            if (j.tank) tank(pile, j);
            if (silted(j)) fill(pile, j);
            if (j.stair != null) climb(pile, r, j);
            door(pile, j);
            pegs(pile, r, j);
        }
        gate(pile);
        kept(pile, r);
        guards(pile, r);
        pile.finish(this::dug);
        return pile.sorted();
    }

    /** What is left of a jar's side at a place, whether or not its shell passes there. */
    private boolean stands(Jar j, double up, double a, double n, double fine) {
        if (up > j.high) return false;
        if (!j.whole()) { double ragged = 4 * Math.sin(2 * a + 6 * j.shade) + 9 * (n - 0.5) + 3 * (fine - 0.5); if (up > j.lim + ragged - 4) return false; }
        if (j.wide > 0) {
            double k = up / j.high - j.low;
            if (k > 0 && apart(a, j.cut) < j.wide * Math.pow(Math.min(1, 2.6 * k), 0.55) + 0.5 * (fine - 0.5)) return false;
        }
        return true;
    }

    private void shells(Masonry pile) {
        int w = (int) ring + 26, top = summit() - base;
        for (int px = x - w; px <= x + w; px++) for (int pz = z - w; pz <= z + w; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, d = Math.hypot(cx - x - 0.5, cz - z - 0.5), round = Math.atan2(cz - z - 0.5, cx - x - 0.5);
            List<Jar> near = new ArrayList<>(2);
            for (Jar j : jars) if (Math.hypot(cx - j.cx, cz - j.cz) < j.girth + 5) near.add(j);
            // The wall that joins them, low and slumped.
            double wall = 5 + 4 * Math.sin(3 * round + 1) + 12 * (noise.even(cx, cz, 9, 715) - 0.4), gate = apart(round, way) * d;
            if (gate < 11) wall = Math.max(wall, 13);
            int foot = Math.min(dug(px, pz), base);
            for (int y = foot - 2; y <= base + top; y++) {
                double up = y - base;
                Jar own = null;
                boolean within = false;
                double n = 0, fine = 0;
                for (Jar j : near) {
                    double q = Math.hypot(cx - j.cx, cz - j.cz), a = Math.atan2(cz - j.cz, cx - j.cx), ribbed = 0.3 * Math.cos(a * Math.round(j.girth * 1.1)) * Math.clamp(1 - up / j.high, 0, 1);
                    if (q > j.out(up) + ribbed) continue;
                    if (n == 0) { n = rough(px, y, pz, 7, 720); fine = rough(px, y, pz, 3.4, 1900); }
                    if (q < j.in(up)) { within |= up < j.lim; continue; }
                    // Holes worn through, seldom near the foot.
                    if (stands(j, up, a, n, fine) && 0.7 * n + 0.3 * fine > 0.31 - 0.45 * Math.clamp(0.45 - up / j.high, 0, 1)) own = j;
                }
                if (within) continue;
                if (own != null) { pile.put(px, y, pz, mud(own, px, y, pz, up, fine)); continue; }
                double thick = Math.clamp(3.4 - 0.09 * Math.max(0, up), 1.2, 4);
                if (up <= wall && Math.abs(d - ring) < thick) pile.put(px, y, pz, noise.hash(px * 7L + y, pz, 716) < 0.55 ? BRICK : MUD);
            }
        }
    }

    private BlockState mud(Jar j, int px, int y, int pz, double up, double fine) {
        double k = up / j.high, one = noise.hash(px * 7L + y, pz * 3L - y, 717);
        if (k > 0.925 + 0.05 * (fine - 0.5)) return LIP[(int) (one * LIP.length)];
        double q = Math.hypot(px + 0.5 - j.cx, pz + 0.5 - j.cz);
        if (q > j.out(up) - 1.3 && (Math.abs(up - j.band * j.high) < 1.2 || Math.abs(up - (j.band - 0.07) * j.high) < 0.6)) return CLAY;
        // Coursed brick below, more and more smoothed over with plain mud, and in patches washed bare again.
        return noise.even(px + 0.6 * y, pz - 0.4 * y, 8, 718) * 0.7 + one * 0.3 < 0.42 + 0.2 * (j.shade - 0.5) ? MUD : BRICK;
    }

    /** The way in: a keyhole through the wall, with a pale brow over it. */
    private void way(Masonry pile) {
        double ux = Math.cos(way), uz = Math.sin(way);
        for (int s = (int) ring - 16; s <= ring + 12; s++) for (double off = -8; off <= 8; off += 0.5) for (double part = 0; part < 1; part += 0.5) {
            int px = (int) Math.floor(x + 0.5 + (s + part) * ux - off * uz), pz = (int) Math.floor(z + 0.5 + (s + part) * uz + off * ux);
            double side = Math.abs(-(px + 0.5 - x - 0.5) * uz + (pz + 0.5 - z - 0.5) * ux);
            for (int up = 1; up <= 11; up++) {
                double half = up <= 5 ? 1.9 : Math.sqrt(Math.max(0, 10.5 - (up - 7) * (up - 7)));
                BlockState there = pile.get(px, base + up, pz);
                if (side < half) { if (there != null) pile.put(px, base + up, pz, AIR); }
                else if (side < half + 1.1 && up > 4 && there != null && !there.isAir() && Math.abs(s - ring) > 1.4) pile.put(px, base + up, pz, LIP[0]);
            }
        }
    }

    /** A doorway from the court into a jar. */
    private void door(Masonry pile, Jar j) {
        double ux = Math.cos(j.door), uz = Math.sin(j.door);
        for (double t = j.in(0) - 4; t < j.out(0) + 3; t += 0.5) for (double off = -1.4; off <= 1.4; off += 0.4) {
            int px = (int) Math.floor(j.cx + t * ux - off * uz), pz = (int) Math.floor(j.cz + t * uz + off * ux);
            for (int up = 1; up <= (Math.abs(off) < 0.9 ? 4 : 3); up++) if (pile.get(px, base + up, pz) != null) pile.put(px, base + up, pz, AIR);
        }
    }

    // Inside ------------------------------------------------------------------------------------

    private boolean silted(Jar j) { return !j.tank && j.stair == null; }
    /** How high the silt lies in a jar whose top has gone: heaped at the back, thin by the door. */
    private int silt(Jar j, int px, int pz) {
        double dx = px + 0.5 - j.cx, dz = pz + 0.5 - j.cz, back = -(dx * Math.cos(j.door) + dz * Math.sin(j.door)) / j.in(0);
        return base + (int) Math.max(0, 1.5 + 4.5 * back + 1.5 * noise.at(px, pz, 6, 719));
    }
    private void fill(Masonry pile, Jar j) {
        int w = (int) j.girth + 1;
        for (int px = (int) j.cx - w; px <= j.cx + w; px++) for (int pz = (int) j.cz - w; pz <= j.cz + w; pz++) {
            if (Math.hypot(px + 0.5 - j.cx, pz + 0.5 - j.cz) >= j.in(1) + 0.5) continue;
            int top = silt(j, px, pz);
            for (int y = base + 1; y <= top; y++) if (!pile.solid(px, y, pz)) pile.put(px, y, pz, y < top ? MUD : noise.even(px, pz, 5, 721) < 0.5 ? SAND : MUD);
        }
    }

    /** The old world's tank, which the jar was built around: a drum of plates with a domed head, rusted through in places. */
    private void tank(Masonry pile, Jar j) {
        double wide = j.in(0) - 3.2, head = 0.58 * j.high;
        int w = (int) wide + 2;
        for (int px = (int) j.cx - w; px <= j.cx + w; px++) for (int pz = (int) j.cz - w; pz <= j.cz + w; pz++) {
            double dx = px + 0.5 - j.cx, dz = pz + 0.5 - j.cz, q = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
            if (q > wide) continue;
            for (int up = -1; up <= head + 5; up++) {
                double round = up <= head ? wide : wide * Math.sqrt(Math.max(0, 1 - Math.pow((up - head) / 5.5, 2)));
                if (q > round || q < round - 1.35 && (up <= head || q < round - 2.6)) continue;
                double n = rough(px, base + up, pz, 6, 2600);
                // Eaten away from above, most on the side that lies open.
                if (up > 6 && n > 0.62 || up > head - 9 + 7 * Math.sin(2 * a + 5 * j.shade)) continue;
                pile.put(px, base + up, pz, up % 8 == 3 ? TANK[1] : TANK[(int) (Math.clamp(0.75 * noise.even(px + 0.5 * up, pz - 0.4 * up, 7, 722) + 0.25 * noise.hash(px + 5L * up, pz, 723), 0, 0.999) * TANK.length)]);
            }
        }
        // Its hatch.
        for (double t = wide - 3; t < wide + 1.5; t += 0.5) for (double off = -1; off <= 1; off += 0.5) {
            int px = (int) Math.floor(j.cx + t * Math.cos(j.door) - off * Math.sin(j.door)), pz = (int) Math.floor(j.cz + t * Math.sin(j.door) + off * Math.cos(j.door));
            for (int up = 1; up <= 3; up++) if (pile.get(px, base + up, pz) != null) pile.put(px, base + up, pz, AIR);
        }
    }

    /** A stair of mud round the inside of a jar, up to a floor of boards under its shoulder, with a window on the court. */
    private void climb(Masonry pile, RandomSource r, Jar j) {
        Stair s = j.stair;
        int w = (int) j.girth + 1, last = s.up.length - 1;
        double most = j.in(s.floor);
        for (int px = (int) j.cx - w; px <= j.cx + w; px++) for (int pz = (int) j.cz - w; pz <= j.cz + w; pz++) {
            double dx = px + 0.5 - j.cx, dz = pz + 0.5 - j.cz, q = Math.hypot(dx, dz), round = j.hand * (Math.atan2(dz, dx) - s.from);
            round -= 2 * Math.PI * Math.floor(round / (2 * Math.PI));
            boolean well = false;
            for (double t = round; t <= s.turned(); t += 2 * Math.PI) {
                double up = s.up[(int) (t / Stair.PART)];
                int y = (int) Math.floor(up);
                if (q > j.in(up) + 0.8 || q < j.in(up) - 2.9) continue;
                well |= y < s.floor && y > s.floor - 4;
                if (y >= s.floor) continue;
                for (int h = 1; h <= 3; h++) if (pile.get(px, base + y + h, pz) != null && q < j.in(up) + 0.2) pile.put(px, base + y + h, pz, AIR);
                for (int h = 0; h > -2 && y + h > 0; h--) if (!pile.solid(px, base + y + h, pz)) pile.put(px, base + y + h, pz, h == 0 && noise.hash(px, pz, 724) < 0.4 ? BRICK : MUD);
            }
            if (q > most + 0.8 || well) continue;
            // Boards on beams; some have gone, away from where one walks.
            boolean rotten = q < most - 4 && noise.even(px, pz, 3.5, 725) > 0.72 && q > 2.5;
            if (!rotten && !pile.solid(px, base + s.floor, pz)) pile.put(px, base + s.floor, pz, Math.floorMod(px, 4) == 0 ? BEAM.setValue(BlockStateProperties.AXIS, Direction.Axis.Z) : PLANK);
        }
        // The window looks at the gate.
        double ux = Math.cos(j.door), uz = Math.sin(j.door);
        for (double t = most - 1; t < most + 4; t += 0.5) for (double off = -2; off <= 2; off += 0.4) for (int up = 1; up <= 4 - (Math.abs(off) > 1.2 ? 1 : 0); up++) {
            int px = (int) Math.floor(j.cx + t * ux - off * uz), pz = (int) Math.floor(j.cz + t * uz + off * ux);
            if (up > 1 && pile.solid(px, base + s.floor + up, pz)) pile.put(px, base + s.floor + up, pz, AIR);
        }
    }

    /** Beam ends in a line that winds round the outside, as on a mud tower: what the plasterers stood on. */
    private void pegs(Masonry pile, RandomSource r, Jar j) {
        double a = 2 * Math.PI * r.nextDouble(), rise = 1.1 + 0.7 * r.nextDouble();
        for (double up = 4; up < Math.min(j.lim - 5, 0.8 * j.high); up += rise) {
            a += 2.6 / j.out(up) * j.hand;
            if (r.nextInt(5) == 0) continue;
            double ux = Math.cos(a), uz = Math.sin(a), out = j.out(up);
            Direction.Axis along = Math.abs(ux) > Math.abs(uz) ? Direction.Axis.X : Direction.Axis.Z;
            int[] in = spot(j, a, out - 1);
            if (!pile.solid(in[0], base + (int) up, in[1])) continue;
            int[] was = in;
            for (double t = out - 1; t < out + 1.8; t += 0.3) {
                int[] p = spot(j, a, t);
                // Face to face all the way.
                if (p[0] != was[0] && p[1] != was[1]) { if (pile.get(p[0], base + (int) up, was[1]) == null) pile.put(p[0], base + (int) up, was[1], BEAM.setValue(BlockStateProperties.AXIS, along)); }
                if (pile.get(p[0], base + (int) up, p[1]) == null) pile.put(p[0], base + (int) up, p[1], BEAM.setValue(BlockStateProperties.AXIS, along));
                was = p;
            }
        }
    }

    // The gate ----------------------------------------------------------------------------------

    private void ball(Masonry pile, double cx, double cy, double cz, double size, BlockState[] of, int salt) {
        for (int px = (int) Math.floor(cx - size); px <= cx + size; px++) for (int y = (int) Math.floor(cy - size); y <= cy + size; y++) for (int pz = (int) Math.floor(cz - size); pz <= cz + size; pz++)
            if (Math.pow(px + 0.5 - cx, 2) + Math.pow(y + 0.5 - cy, 2) + Math.pow(pz + 0.5 - cz, 2) <= size * size) pile.put(px, y, pz, of[(int) (noise.hash(px * 5L + y, pz, salt) * of.length)]);
    }

    /** What they shut in: ribs of old stone like a hand about a light, some reaching high over it, some snapped. */
    private void gate(Masonry pile) {
        for (int px = x - 11; px <= x + 11; px++) for (int pz = z - 11; pz <= z + 11; pz++) if (Math.hypot(px - x, pz - z) < 9.8 + noise.at(px, pz, 4, 726)) pile.put(px, base, pz, GATE[(int) (noise.hash(px, pz, 727) * GATE.length)]);
        double heart = base + 8.5, mx = x + 0.5, mz = z + 0.5;
        ball(pile, mx, heart, mz, 2.7, new BlockState[]{GLOW}, 728);
        for (int k = 0; k < ribs; k++) {
            double a = way + Math.PI / ribs + 2 * Math.PI * k / ribs;
            boolean cups = k % 2 == 0;
            double high = cups ? 9.5 : tall * (0.75 + 0.25 * noise.hash(k, x, 729)), ends = !cups && noise.hash(k, z, 730) < 0.35 ? 0.35 + 0.3 * noise.hash(k, x, 731) : 1;
            for (double t = 0; t <= ends; t += 0.02) {
                double d = cups ? 7.6 - 5 * t * t : 7.8 + 1.6 * Math.sin(t * Math.PI) - 4.2 * t * t, b = a + lean * t * (cups ? 0.6 : 2);
                // A vein of the light runs up some of them.
                boolean lit = !cups && noise.even(k * 9, t * 14, 2, 732) > 0.66;
                ball(pile, mx + d * Math.cos(b), base + 0.5 + t * high, mz + d * Math.sin(b), 1.35 - 0.35 * t, lit ? new BlockState[]{GATE[0], GLOW, GATE[1]} : GATE, 733);
            }
        }
    }

    // What fell, and what they kept --------------------------------------------------------------

    /** Lengths of jar that came down outside: curved pieces, some with a pale lip, half under the sand. */
    private void fallen(Masonry pile, RandomSource r) {
        for (int n = 4 + r.nextInt(3); n > 0; n--) {
            double size = 6 + 4 * r.nextDouble(), length = 7 + 8 * r.nextDouble(), a = way + (r.nextBoolean() ? 1 : -1) * (0.45 + 1.7 * r.nextDouble()), turned = a + (r.nextDouble() - 0.5) * 2, d = ring;
            while (outside(x + d * Math.cos(a), z + d * Math.sin(a)) < 8 + 9 * noise.hash(n, x, 734)) d++;
            double cx = x + d * Math.cos(a), cz = z + d * Math.sin(a), ax = Math.cos(turned), az = Math.sin(turned), y = dug((int) cx, (int) cz);
            if (aside(cx, cz) < 5 + length / 2) continue;
            double tip = (r.nextDouble() - 0.5) * 1.2, arc = 0.75 + 0.5 * r.nextDouble();
            boolean lip = r.nextInt(3) > 0;
            int w = (int) (length / 2 + size) + 2;
            for (int px = (int) cx - w; px <= cx + w; px++) for (int pz = (int) cz - w; pz <= cz + w; pz++) for (int py = (int) (y - size); py <= y + size; py++) {
                double dx = px + 0.5 - cx, up = py - (y - size * 0.6), dz = pz + 0.5 - cz, t = dx * ax + dz * az, side = -dx * az + dz * ax, q = Math.hypot(up, side), k = rough(px, py, pz, 5, 3000 + 900 * n);
                // Wider toward the belly.
                if (Math.abs(q - size - 0.18 * t) > 1.4 || Math.abs(Math.atan2(side, up) - tip) > arc * (0.7 + 0.6 * k) || Math.abs(t) > length / 2 * (0.75 + 0.5 * k) || py < dug(px, pz) - 3) continue;
                double one = noise.hash(px * 5L + py, pz, 735);
                pile.put(px, py, pz, lip && t < -length / 2 + 3 ? LIP[(int) (one * LIP.length)] : Math.abs(t - 1) < 0.8 ? CLAY : one < 0.6 ? BRICK : MUD);
            }
        }
        for (int n = 70 + r.nextInt(50); n > 0; n--) {
            double a = r.nextDouble() * 2 * Math.PI, size = 0.7 + 1.9 * r.nextDouble() * r.nextDouble(), d = ring;
            double want = 2 + Math.abs(r.nextGaussian()) * 14;
            while (d < WIDE - 20 && outside(x + d * Math.cos(a), z + d * Math.sin(a)) < want) d++;
            double cx = x + d * Math.cos(a), cz = z + d * Math.sin(a);
            if (aside(cx, cz) < 4 + size) continue;
            int y = dug((int) Math.floor(cx), (int) Math.floor(cz));
            ball(pile, cx, y + 0.8, cz, size, new BlockState[]{BRICK, MUD, BRICK, MUD, CLAY}, 736 + n);
        }
    }

    /** Pots along the walls, and a store or two among them. */
    private void kept(Masonry pile, RandomSource r) {
        int chests = 0;
        for (Jar j : jars) {
            boolean up = j.stair != null;
            for (int n = 3 + r.nextInt(4); n > 0; n--) {
                // On the floor, away from the door, or on the boards away from the stair.
                double a = j.door + Math.PI + (r.nextDouble() - 0.5) * 3, d = Math.max(2, (j.tank ? j.in(0) - 6 : j.in(0) - 4.5) - 1.5 * r.nextDouble());
                int[] p = spot(j, a, d);
                int y = up && n < 3 ? base + j.stair.floor : silted(j) ? silt(j, p[0], p[1]) : base;
                if (y > base + 1 && !silted(j)) p = spot(j, a, 0.45 * j.in(y - base));
                BlockState under = pile.get(p[0], y, p[1]), here = pile.get(p[0], y + 1, p[1]);
                if (here != null && !here.isAir() || y > base && (under == null || !under.isSolidRender())) continue;
                if (n == 1 && chests < 3) {
                    if (chests++ == 0) chest(pile, r, p[0], y + 1, p[1], "hoard");
                    else store(pile, r, p[0], y + 1, p[1], Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP), "barrel", "elysium_atlas:chests/court/store");
                } else { pile.put(p[0], y + 1, p[1], POT); CompoundTag pot = new CompoundTag(); pot.putString("id", "minecraft:decorated_pot"); pile.tag(p[0], y + 1, p[1], pot); }
            }
        }
    }

    // Those who still guard it ------------------------------------------------------------------

    /** A white ring on orange: the wall, and what is in it. */
    static final Guards.Colors ORANGE = new Guards.Colors(0xF2602A, "quartz", "wayfinder", "orange", "border", "white", "circle", "white");
    enum Warden { SPEAR, ARCHER, CAPTAIN, GIANT }

    /**
     * Wardens who dried out at their posts. Spears stand about the gate and look at it, not at whoever comes; more of them
     * rise with archers in the court, and one giant; the captain keeps the highest floor. A pack animal is on the road.
     */
    private void guards(Masonry pile, RandomSource r) {
        double a = way + Math.PI * (0.35 + 0.3 * r.nextDouble());
        warden(pile, about(a, 13), 4 + r.nextInt(2), 2, new int[]{3, 2, 0, 0});
        warden(pile, about(a + Math.PI * (0.7 + 0.5 * r.nextDouble()), 13), 1, 1, new int[]{0, 0, 0, 1});
        Jar l = loft(), t = tank();
        if (l != null) warden(pile, new int[]{(int) Math.floor(l.cx), (int) Math.floor(l.cz)}, base + l.stair.floor + 1, 1, 1, new int[]{0, 0, 1, 0});
        warden(pile, spot(t, t.door + Math.PI, 2.5), 2, 1, new int[]{2, 1, 0, 0});
        double[] on = path(ring + 22 + 14 * r.nextDouble());
        int[] at = {(int) Math.floor(on[0]), (int) Math.floor(on[1])};
        warden(pile, at, dug(at[0], at[1]) + 1, 2 + r.nextInt(2), 1, new int[]{1, 2, 0, 0});
        // Those who stand and look inward: there from the start, and once only.
        for (int n = 3 + r.nextInt(3), k = 0; k < n; k++) {
            double b = way + Math.PI / 5 + 2 * Math.PI * (k + 0.5) / n;
            int[] p = about(b, 15.5);
            if (pile.solid(p[0], base + 1, p[1])) continue;
            pile.live(p[0], base + 1, p[1], watching(b));
        }
        if (mounts.isEmpty()) return;
        String animal = mounts.containsKey("minecraft:donkey") ? "minecraft:donkey" : mounts.keySet().stream().sorted().skip(r.nextInt(mounts.size())).findFirst().orElseThrow();
        CompoundTag rider = who(Warden.ARCHER);
        rider.putBoolean("PersistenceRequired", true);
        CompoundTag mount = Mounts.under(animal, rider, r);
        mount.putBoolean("PersistenceRequired", true);
        if (animal.equals("minecraft:donkey")) pack(mount, r);
        double[] p = path(ring + 40 + 10 * r.nextDouble());
        int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
        pile.live(px, dug(px, pz) + 1, pz, mount);
    }

    /** One who stands, and looks back toward the gate from a place that lies this way from it. */
    static CompoundTag watching(double from) {
        CompoundTag one = who(Warden.SPEAR);
        one.putBoolean("PersistenceRequired", true);
        ListTag turn = new ListTag();
        turn.add(FloatTag.valueOf((float) Math.toDegrees(Math.atan2(Math.cos(from), -Math.sin(from))))); turn.add(FloatTag.valueOf(0));
        one.put("Rotation", turn);
        return one;
    }

    /** It carries chests, as a player's can: water pots and fodder. */
    private static void pack(CompoundTag donkey, RandomSource r) {
        donkey.putBoolean("ChestedHorse", true);
        ListTag load = new ListTag();
        String[] of = {"hay_block", "decorated_pot", "apple", "lead"};
        for (int k = 0; k < of.length; k++) {
            CompoundTag one = Guards.item(of[k]);
            one.putInt("count", k == 3 ? 1 : 1 + r.nextInt(3));
            one.putByte("Slot", (byte) (k * 3 + r.nextInt(3)));
            load.add(one);
        }
        donkey.put("Items", load);
    }

    private int[] about(double angle, double d) { return new int[]{(int) Math.floor(x + 0.5 + d * Math.cos(angle)), (int) Math.floor(z + 0.5 + d * Math.sin(angle))}; }
    private void warden(Masonry pile, int[] at, int all, int atOnce, int[] weights) { warden(pile, at, base + 1, all, atOnce, weights); }
    static void warden(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) {
        List<Guards.Post> posts = new ArrayList<>();
        for (Warden w : Warden.values()) if (weights[w.ordinal()] > 0) posts.add(new Guards.Post(who(w), weights[w.ordinal()]));
        Guards.spawner(pile, at, y, all, atOnce, "husk", posts);
    }

    /** Dressed for its post. The archers are parched, which the day would burn bareheaded. None of it is dropped. */
    static CompoundTag who(Warden who) {
        CompoundTag one = new CompoundTag(), worn = new CompoundTag(), none = new CompoundTag();
        one.putString("id", who == Warden.ARCHER ? "minecraft:parched" : "minecraft:husk");
        for (String[] part : Guards.PARTS) {
            boolean head = part[0].equals("head"), chest = part[0].equals("chest"), feet = part[0].equals("feet");
            CompoundTag dark = Guards.armor(ORANGE, "copper", part, "matcha:hepatizon");
            switch (who) {
                case SPEAR -> worn.put(part[0], head ? Guards.armor(ORANGE, "chainmail", part, null) : dark);
                case ARCHER -> { if (!feet) worn.put(part[0], Guards.armor(ORANGE, "chainmail", part, null)); }
                case CAPTAIN -> worn.put(part[0], head ? Guards.banner(ORANGE) : chest ? dark : Guards.armor(ORANGE, "golden", part, null));
                case GIANT -> worn.put(part[0], head ? Guards.armor(ORANGE, "netherite", part, null) : dark);
            }
        }
        worn.put("mainhand", Guards.item(switch (who) { case SPEAR -> "stone_spear"; case ARCHER -> "bow"; case CAPTAIN -> "golden_spear"; case GIANT -> "mace"; }));
        for (String slot : worn.keySet()) none.putFloat(slot, 0);
        one.put("equipment", worn);
        one.put("drop_chances", none);
        if (who == Warden.GIANT) Guards.strong(one, 60, new double[]{1.55, 0.6, 0.2});
        return one;
    }
}
