package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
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
 * The city about {@link Umrith}, in which nothing was meant to stay: wagons parked in rings round a racing ground, with a lane out to
 * each of the eight winds. Past them lie pasture and strips of grain by turns, and round it all an earth bank with stakes on it and a
 * gap for every lane. Grass has grown up through the wheels.
 */
final class WagonCity extends City {
    private static final BlockState WOOD = named("dark_oak_log"), HOOP = named("stripped_oak_log"), SPOKE = named("stripped_spruce_log"), BOARD = named("spruce_planks"), PALE = named("oak_planks"), FENCE = named("dark_oak_fence"), HAY = Blocks.HAY_BLOCK.defaultBlockState(), TURF = Blocks.GRASS_BLOCK.defaultBlockState(), RUT = named("packed_mud"), GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final double[] RINGS = {144, 184, 222};
    private static final double TRACK = 104;
    private static final String[] CROPS = {"wheat", "wheat", "wheat", "beetroots", "potatoes"};

    private final Umrith court;
    private final double way;
    private final Map<String, Integer> mounts;
    private final List<double[]> posts = new ArrayList<>(), ricks = new ArrayList<>();

    WagonCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, Map<String, Integer> mounts) {
        super(x, z, seed, gloom, noise, decay, land);
        this.mounts = mounts;
        RandomSource r = RandomSource.create(seed ^ 0x5741474F4EL);
        double wide = 304 + 14 * r.nextDouble();
        reachOut(96, a -> wide);
        double turn = r.nextDouble() * Math.PI / 4, easy = 1e9, best = 0;
        for (int k = 0; k < 8; k++) {
            double a = turn + k * Math.PI / 4, worst = 3 * r.nextDouble(), last = base;
            for (double d = 70; d < rim(a) + 14; d += 6) { double[] p = at(a, d); double h = eased().applyAsDouble(p[0], p[1]); worst += 0.4 * Math.abs(h - last); last = h; }
            if (worst < easy) { easy = worst; best = a; }
        }
        way = best;
        court = new Umrith(x, z, seed, gloom, noise, decay, land, way, mounts);
        heart = court;
        kingdom = Umrith.WHOSE;
        stone = court.stone;
        streets();
        walls(r);
        plots(r);
        fields(r);
    }

    // The plan ----------------------------------------------------------------------------------

    private double from(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }
    private double bearing(double px, double pz) { return Math.atan2(pz - z - 0.5, px - x - 0.5); }
    private double lane(int k) { return way + k * Math.PI / 4; }
    private void streets() {
        // All eight lanes go out through the bank.
        for (int k = 0; k < 8; k++) for (double d = 74; d < rim(lane(k)) + 14; d += 6) {
            double bend = 0.02 * Math.sin(d / 30 + k), next = 0.02 * Math.sin((d + 6) / 30 + k);
            street(k == 0 ? 2.8 : 2.1, at(lane(k) + (k == 0 ? 0 : bend), d), at(lane(k) + (k == 0 ? 0 : next), d + 6));
        }
        for (double ring : RINGS) for (double t = 0; t < 2 * Math.PI; t += 0.04) if (in(at(t, ring)[0], at(t, ring)[1]) > 14 && in(at(t + 0.04, ring)[0], at(t + 0.04, ring)[1]) > 14) street(1.5, at(t, ring + 3 * Math.sin(4 * t + ring)), at(t + 0.04, ring + 3 * Math.sin(4 * t + 0.16 + ring)));
    }
    @Override protected boolean open(double px, double pz) { return from(px, pz) > 128; }

    // The bank ----------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        for (int k = 0; k < 8; k++) if (k % 2 == 1 || r.nextInt(3) == 0) {
            double a = lane(k) + (r.nextBoolean() ? 1 : -1) * 21 / rim(lane(k)), wide = 8.6 + 1.4 * r.nextDouble(), whole = 0.35 + 0.65 * r.nextDouble();
            double[] p = at(a, rim(a));
            int foot = floor(p[0], p[1]), high = 11 + r.nextInt(5);
            posts.add(new double[]{p[0], p[1], wide, foot, a});
            part("fort", p[0], p[1], wide + 5, foot + high + 12, w -> drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, whole));
            marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        for (int k = 0; k < 8; k++) {
            int which = k;
            double[] g = at(lane(k), rim(lane(k)));
            part("gate", g[0], g[1], 15, floor(g[0], g[1]) + 24, w -> gate(w, which));
        }
        double[] in = at(way, rim(way) - 8);
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], span = Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI), b = a + span;
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = at(a + span / 2, rim(a + span / 2));
            part("bank", m[0], m[1], Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 10, (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(q[0], q[1])) + 20, w -> bank(w.pile(), a, span));
        }
    }
    private void bank(Masonry pile, double from, double span) {
        double length = Math.abs(span) * rim(from + span / 2);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) for (double off = -9; off <= 9; off += 0.5) {
            double[] p = at(from + span * t, rim(from + span * t) - off);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), off0 = way(cx, cz), here = Math.atan2(cz - z - 0.5, cx - x - 0.5);
            if (posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            // The way to a tower's door.
            if (in > 0 && posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] + 12 && Math.abs(-(cx - o[0]) * Math.sin(o[4]) + (cz - o[1]) * Math.cos(o[4])) < 4)) continue;
            double[] line = at(here, rim(here));
            int foot = dug(px, pz), level = floor(line[0], line[1]);
            double worn = noise.even(cx, cz, 26, 1071), high = 9.5 * Math.min(1, 0.45 + worn) * Math.min(1, Math.max(0, off0 - 1.5) / 4), top = level + high - Math.max(0, Math.abs(in) - 1.6) * (in < 0 ? 1.35 : 1.0);
            for (int y = Math.min(foot, level) - 1; y <= top; y++) pile.put(px, y, pz, y > top - 1 ? noise.hash(px, pz, 1072) < 0.8 ? TURF : named("coarse_dirt") : y > top - 3 ? DIRT : wall(px, y, pz));
            // Stakes on the crown, leaning where they lean.
            if (in < 0.2 && in > -1.2 && high > 6 && worn > 0.32 && noise.hash(px, pz, 1073) < 0.82) for (int k = 1; k <= 3 + (int) (2.4 * noise.hash(px, pz, 1074)); k++) pile.put(px, (int) Math.floor(top) + k, pz, WOOD);
        }
    }
    /** Two great poles with a beam over the road, hung with skulls of cloth; most of them have lost it. */
    private void gate(Work w, int k) {
        double a = lane(k), d = rim(a), c = Math.cos(a), s = Math.sin(a);
        double[] m = at(a, d);
        int foot = floor(m[0], m[1]), high = 11 + w.r().nextInt(3);
        boolean whole = k == 0 || w.r().nextInt(5) < 2;
        for (int g = -1; g <= 1; g += 2) {
            double px = m[0] - 5.4 * g * s, pz = m[1] + 5.4 * g * c;
            int up = whole || g > 0 && w.r().nextBoolean() ? high : 3 + w.r().nextInt(6);
            Kigume.tube(w.pile(), new double[]{px, foot - 2, pz}, new double[]{px - 0.8 * g * s, foot + up, pz + 0.8 * g * c}, 1.2, WOOD, false);
        }
        if (whole) {
            Kigume.tube(w.pile(), new double[]{m[0] + 7.5 * s, foot + high - 1, m[1] - 7.5 * c}, new double[]{m[0] - 7.5 * s, foot + high - 1, m[1] + 7.5 * c}, 0.9, WOOD, false);
            for (int i = -4; i <= 4; i++) for (int h = 2; h < 4 + w.r().nextInt(3); h++) w.pile().put((int) Math.floor(m[0] - i * s), foot + high - h, (int) Math.floor(m[1] + i * c), i % 3 == 0 ? named("black_wool") : Umrith.GOLD);
        }
        for (int g = -1; g <= 1; g += 2) {
            int px = (int) Math.floor(m[0] - 9 * c - 6 * g * s), pz = (int) Math.floor(m[1] - 9 * s + 6 * g * c);
            if (k == 0 || g > 0) Guards.flag(w.pile(), px, w.pile().solid(px, dug(px, pz) + 1, pz) ? dug(px, pz) + 5 : dug(px, pz) + 1, pz, 4, colors(), facing(a));
        }
        if (k > 0 && k % 3 > 0) return;
        double[] p = at(a, d - 14);
        int[] at = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), at, dug(at[0], at[1]) + 1, k == 0 ? 5 : 3, 2, new int[]{3, 1, k == 0 ? 1 : 0, 0});
    }

    // Wagons ------------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"judge's wagon", "wheelwright", "wheelwright", "harness maker", "smith", "kitchen wagon", "grain wagon", "grain wagon", "song wagon", "kitchen wagon", "harness maker", "smith"};
        for (String of : works) for (int n = 0; n < 160; n++) if (beside(r, r.nextInt(2), of, of.startsWith("judge") ? 11.5 : 9 + r.nextDouble(), of.startsWith("judge") ? 5.6 : 4.6, 0.6 + 0.4 * r.nextDouble())) break;
        // Parked close, end to end, a ring at a time.
        for (int n = 0; n < 3200; n++) beside(r, r.nextInt(3), "home", 5.6 + 1.6 * r.nextDouble(), 3.6 + 0.5 * r.nextDouble(), r.nextDouble());
        for (Lot o : lots) {
            part(o.of(), o.x(), o.z(), 1.2 * o.reach() + 3, o.floor() + 16, w -> wagon(w, o));
            if (!o.of().equals("home") && o.whole() > 0.3) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x()), o.floor() + 3, (int) Math.floor(o.z())});
        }
        lots.stream().filter(o -> o.of().equals("home") && o.whole() > 0.3).limit(3).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 3, (int) Math.floor(o.z())}));
        patrols(r, 90, 210);
    }
    private boolean beside(RandomSource r, int n, String of, double a, double b, double whole) {
        double t = r.nextDouble() * 2 * Math.PI, ring = RINGS[n] + 3 * Math.sin(4 * t + RINGS[n]);
        int out = r.nextBoolean() ? 1 : -1;
        double[] p = at(t, ring + out * (b + 3 + 1.4 * r.nextDouble()));
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), a, b, t + Math.PI / 2 + 0.2 * (r.nextDouble() - 0.5), out > 0 ? t + Math.PI : t, whole), 1.9, 10);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return RAMMED[(int) (noise.hash(px * 5L + y, pz * 3L - y, 1075) * RAMMED.length)]; }
    private static final BlockState[] RAMMED = {named("packed_mud"), named("mud_bricks"), named("cobblestone"), named("mud_bricks"), named("coarse_dirt")};
    @Override protected BlockState paving(int px, int pz) { return noise.hash(px, pz, 1076) < 0.6 ? RUT : named("cobblestone"); }
    @Override protected BlockState band() { return HOOP; }
    @Override protected BlockState crest() { return WOOD; }
    @Override protected Guards.Colors colors() { return Umrith.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Umrith.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return o.of().equals("kitchen wagon") || o.of().equals("judge's wagon") ? "kitchen" : null; }

    /** A bed of boards on four wheels, two blocks up, under hoops and canvas; or what the grass has left of one. */
    private void wagon(Work w, Lot o) {
        RandomSource r = w.r();
        boolean wreck = o.whole() < 0.3, home = o.of().equals("home");
        int f = o.floor(), deck = wreck ? f + 1 : f + 2, reach = (int) (1.15 * o.reach()) + 2;
        double half = o.b() - 1.2, canvas = wreck ? 0.12 : 0.3 + 0.7 * o.whole(), step = o.a() / 2.5, high = half * 1.35;
        BlockState stripe = r.nextInt(3) == 0 ? named("brown_wool") : r.nextInt(3) == 0 ? named("green_wool") : Umrith.GOLD;
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double u = o.along(px + 0.5, pz + 0.5), v = o.across(px + 0.5, pz + 0.5);
            if (Math.abs(u) > o.a() || Math.abs(v) > half + 1.6) continue;
            double e = Math.abs(u) / o.a(), wide = half + 0.6 - 0.8 * e * e * e;
            boolean hoop = Math.abs(Math.IEEEremainder(u, step)) < 0.55, rot = wreck && noise.even(px, pz, 4, 1077) > 0.55;
            if (Math.abs(v) <= wide && !rot) w.pile().put(px, deck, pz, Math.abs(v) > wide - 0.9 || Math.abs(u) > o.a() - 0.9 ? WOOD : Math.floorMod((int) Math.floor(u), 3) == 0 ? PALE : BOARD);
            for (int h = 1; h <= high + 3; h++) {
                double arch = Math.hypot(v, (h - 1) / 1.35), over = wide + 0.3;
                BlockState state = null;
                if (h == 1 && Math.abs(v) <= wide && Math.abs(v) > wide - 0.9 && !rot && Math.abs(u) < o.a() - 1.4) state = BOARD;
                else if (Math.abs(arch - over) < 0.6 && e < 0.98) {
                    if (hoop && (!wreck || h < 4)) state = HOOP;
                    else if (noise.even(px + 0.7 * h, pz - 0.7 * h, 5, 1078) < 0.16 + 0.68 * canvas) state = Math.abs(u) < 1.6 ? stripe : Umrith.LIGHT;
                }
                if (state != null) w.pile().put(px, deck + h, pz, state);
            }
        }
        // Wheels stand outside the bed; a step leads up over the tail.
        for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) if (!wreck || r.nextInt(3) == 0) wheel(w, o, i * (o.a() - 2.6), j * (half + 1.5), f + 2, 2.1);
        if (wreck) return;
        for (int g = -1; g <= 1; g += 2) for (double v = -1; v <= 1; v += 0.5) {
            int[] tail = spot(o, g * (o.a() + 0.7), v), low = spot(o, g * (o.a() + 1.7), v);
            for (int y = Math.min(dug(tail[0], tail[1]) + 1, f + 1); y <= f + 1; y++) if (y > dug(tail[0], tail[1])) w.pile().put(tail[0], y, tail[1], WOOD);
            for (int y = dug(low[0], low[1]) + 1; y <= f; y++) w.pile().put(low[0], y, low[1], BOARD);
        }
        furnish(w, o, deck + 1, half, home);
    }
    private void wheel(Work w, Lot o, double u0, double v0, int hub, double wide) {
        for (double t = 0; t < 2 * Math.PI; t += 0.2) for (double q = 0; q <= wide; q += 0.5) {
            boolean rim = q > wide - 0.7, spoke = Math.abs(Math.IEEEremainder(t, Math.PI / 2)) < 0.12;
            if (!rim && !spoke && q > 0.4) continue;
            int[] p = spot(o, u0 + q * Math.cos(t), v0);
            int y = (int) Math.floor(hub + 0.5 + q * Math.sin(t));
            if (y > dug(p[0], p[1])) w.pile().put(p[0], y, p[1], rim ? WOOD : SPOKE);
        }
    }

    private void furnish(Work w, Lot o, int y, double half, boolean home) {
        RandomSource r = w.r();
        double side = (half - 1) * (r.nextBoolean() ? 1 : -1), a = 0.6 * o.a();
        switch (o.of()) {
            case "judge's wagon" -> {
                set(w, spot(o, -a, 0), y, named("lectern")); for (int k = -3; k <= 3; k++) set(w, spot(o, k * 1.6, side), y, k % 2 == 0 ? named("bookshelf") : named("yellow_carpet"));
                int[] p = spot(o, a, -side);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, 0, 0), y, 1, 1, new int[]{0, 0, 1, 0});
            }
            case "wheelwright" -> { set(w, spot(o, 0, side), y, named("crafting_table")); set(w, spot(o, 2, side), y, named("stonecutter")); for (int k = -3; k <= 0; k++) set(w, spot(o, k * 1.3, side), y, k % 2 == 0 ? WOOD : SPOKE); full(w, spot(o, a, side), y); }
            case "harness maker" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.7, side), y, k % 2 == 0 ? named("brown_wool") : named("loom")); full(w, spot(o, a, -side), y); }
            case "smith" -> { set(w, spot(o, 0, side), y, named("anvil")); set(w, spot(o, 2, side), y, named("blast_furnace")); set(w, spot(o, -2, side), y, named("grindstone")); full(w, spot(o, a, -side), y); }
            case "kitchen wagon" -> { for (int k = -2; k <= 2; k++) set(w, spot(o, k * 1.7, side), y, k == 0 ? named("smoker") : k % 2 == 0 ? Blocks.CAULDRON.defaultBlockState() : BARREL); full(w, spot(o, a, -side), y); }
            case "grain wagon" -> { for (int k = -3; k <= 3; k++) { set(w, spot(o, k * 1.4, side), y, HAY); if (r.nextBoolean()) set(w, spot(o, k * 1.4, side), y + 1, HAY); } full(w, spot(o, a, -side), y); full(w, spot(o, -a, -side), y); }
            case "song wagon" -> { set(w, spot(o, 0, side), y, named("note_block")); set(w, spot(o, 2, side), y, named("jukebox")); for (int k = -2; k < 0; k++) set(w, spot(o, 1.6 * k, side), y, named("yellow_carpet")); full(w, spot(o, a, -side), y); }
            default -> {
                set(w, spot(o, -a, side), y, HAY);
                set(w, spot(o, -a + 1, side), y, named(r.nextBoolean() ? "yellow_carpet" : "brown_carpet"));
                if (r.nextBoolean()) set(w, spot(o, a, side), y, r.nextInt(3) == 0 ? named("crafting_table") : BARREL);
                if (r.nextInt(16) == 0) full(w, spot(o, a, -side), y);
            }
        }
        // A cold fire beside every few.
        if (r.nextInt(3) == 0) { int[] p = {(int) Math.floor(o.x() - (o.b() + 2.6) * Math.cos(o.door())), (int) Math.floor(o.z() - (o.b() + 2.6) * Math.sin(o.door()))}; int g = dug(p[0], p[1]); if (way(p[0], p[1]) > 1) w.pile().put(p[0], g + 1, p[1], Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)); }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    // Ground ------------------------------------------------------------------------------------

    /** Which eighth a place is in; grain in one, grass in the next. */
    private int eighth(double cx, double cz) { return Math.floorMod((int) Math.floor((bearing(cx, cz) - way) / (Math.PI / 4)), 8); }
    private int bed(double cx, double cz) {
        double d = from(cx, cz);
        if (d < RINGS[2] + 15 || in(cx, cz) < 13 || way(cx, cz) < 4 || eighth(cx, cz) % 2 == 0) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < 3) return -1;
        // Strips as long as a horse can pull without a rest.
        double strip = d * Math.sin(Math.IEEEremainder(bearing(cx, cz) - way - Math.PI / 8, Math.PI / 4)) / 8 + 0.4 * noise.at(cx, cz, 30, 1079);
        return Math.abs(strip - Math.rint(strip)) > 0.42 ? -1 : 100 * eighth(cx, cz) + 50 + (int) Math.rint(strip);
    }
    private void fields(RandomSource r) {
        int size = 28;
        for (int i = -WIDE; i < WIDE; i += size) for (int j = -WIDE; j < WIDE; j += size) {
            int px0 = x + i, pz0 = z + j;
            double mx = px0 + size / 2.0, mz = pz0 + size / 2.0;
            boolean any = false;
            for (int k = 0; k < 36 && !any; k++) any = bed(px0 + 2 + k % 6 * 5, pz0 + 2 + k / 6 * 5) >= 0;
            if (any) part("field", mx, mz, size * 0.72, floor(mx, mz) + 26, w -> grown(w, px0, pz0, size));
        }
        for (int n = 0; n < 300 && ricks.size() < 16; n++) {
            double[] p = at(r.nextDouble() * 2 * Math.PI, RINGS[2] + 20 + 50 * r.nextDouble());
            if (eighth(p[0], p[1]) % 2 == 1 || in(p[0], p[1]) < 14 || way(p[0], p[1]) < 6 || ricks.stream().anyMatch(q -> Math.hypot(q[0] - p[0], q[1] - p[1]) < 20)) continue;
            ricks.add(p);
            double wide = 2 + 1.6 * r.nextDouble();
            part("rick", p[0], p[1], 5, floor(p[0], p[1]) + 9, w -> { int f = dug((int) Math.floor(p[0]), (int) Math.floor(p[1])); for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) for (int h = -1; h < 5; h++) if (Math.hypot(i, j) < wide * Math.sqrt(Math.max(0, 1 - h / 5.0)) + 0.4 * noise.hash(i + x, j + h, 1080)) w.pile().put((int) Math.floor(p[0]) + i, f + h, (int) Math.floor(p[1]) + j, h < 0 ? DIRT : HAY); });
        }
        // Rails on both sides of the course, with a gap at every lane.
        for (int k = 0; k < 32; k++) {
            double a0 = way + k * Math.PI / 16;
            double[] m = at(a0 + Math.PI / 32, TRACK);
            part("rails", m[0], m[1], 22, floor(m[0], m[1]) + 9, w -> { for (double ring : new double[]{TRACK - 14, TRACK + 14}) for (double t = a0; t < a0 + Math.PI / 16; t += 0.5 / ring) { double[] p = at(t, ring); int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]); if (way(px + 0.5, pz + 0.5) > 1.5 && noise.even(px, pz, 7, 1081) < 0.6) w.pile().put(px, dug(px, pz) + 1, pz, FENCE); } });
        }
        if (mounts.isEmpty()) return;
        String animal = mounts.containsKey("minecraft:horse") ? "minecraft:horse" : mounts.keySet().stream().sorted().findFirst().orElseThrow();
        for (int k = 0; k < 2; k++) {
            double[] p = at(way + 0.5 + k * 3 + r.nextDouble(), TRACK);
            part("rider", p[0], p[1], 2, floor(p[0], p[1]) + 5, w -> { CompoundTag mount = Mounts.under(animal, Umrith.WHOSE.standing("captain"), w.r()); mount.putBoolean("PersistenceRequired", true); int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]); w.pile().live(px, dug(px, pz) + 1, pz, mount); });
        }
    }
    private void grown(Work w, int px0, int pz0, int size) {
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int bed = bed(px + 0.5, pz + 0.5);
            if (bed < 0) continue;
            BlockState on = cover(px, pz);
            double one = noise.hash(px, pz, 1082);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.35) w.pile().put(px, dug(px, pz) + 1, pz, named("short_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed, CROPS.length)]);
            crop = crop.is(Blocks.BEETROOTS) ? crop.setValue(BlockStateProperties.AGE_3, Math.min(3, (int) (1 + 3 * one))) : crop.setValue(BlockStateProperties.AGE_7, Math.min(7, (int) (3 + 6 * one)));
            w.pile().put(px, dug(px, pz) + 1, pz, crop);
        }
    }

    @Override protected double dig(double px, double pz, double height) {
        for (double[] o : posts) { double q = Math.hypot(px - o[0], pz - o[1]) - o[2]; if (q < 12) { double t = Math.clamp((q - 4) / 8, 0, 1); height = o[3] * (1 - t) + height * t; } }
        return height;
    }
    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, a = Math.atan2(cz - z, cx - x), q = Math.hypot(cx - x, cz - z), off = Math.abs(Math.IEEEremainder(a - way, Math.PI / 4)) * q, past = q - rim(a);
        return Math.clamp(Math.min(past > -20 ? Math.max((off - 8) / 8, (past - 30) / 16) : 1, super.trees(px, pz)), 0, 1);
    }
    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 1083) + 0.45 * noise.hash(px, pz, 1084), d = from(cx, cz);
        if (in < -8 && w >= 0) return null;
        BlockState own = court.cover(px, pz);
        if (own != null) return own;
        if (w < 0) return mix < 0.4 ? RUT : mix < 0.7 ? DIRT : mix < 0.8 ? GRAVEL : null;
        // The course: hoofs have kept the grass off it, in lanes.
        if (Math.abs(d - TRACK) < 12) return Math.abs(Math.IEEEremainder(d + 2 * noise.at(cx, cz, 25, 1085), 6)) < 1.7 ? mix < 0.72 ? noise.hash(px, pz, 1086) < 0.5 ? RUT : DIRT : null : mix < 0.36 ? DIRT : null;
        if (bed(cx, cz) >= 0) return mix < 0.64 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return w < 2.5 && mix < 0.45 ? DIRT : mix < 0.12 ? DIRT : null;
    }
}
