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
 * Where those live who never settled: halls on wheels taller than houses, drawn up in a ring about a mound with the judge's seat on
 * it, under old wind towers that no longer turn. It is one of the few capitals that never fell. The canvas is patched in whatever
 * colors came down the road, the fires are lit, and one hall stands on its boards while its wheel is made new.
 *
 * <p>The seed draws how the halls lie, which of them waits for its wheel, and the towers with their blades.
 */
final class Umrith extends Ruin {
    static final int WIDE = 96;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final BlockState AIR = Masonry.AIR, WOOD = named("dark_oak_log"), SPOKE = named("stripped_spruce_log"), HOOP = named("stripped_oak_log"), HUB = named("waxed_exposed_cut_copper"), BARREL = Blocks.BARREL.defaultBlockState(), RUT = named("packed_mud");
    private static final BlockState[] DECK = {named("spruce_planks"), named("oak_planks")}, IRON = {named("white_concrete_powder"), named("light_gray_concrete_powder"), named("white_concrete_powder"), named("smooth_quartz")}, STONES = {named("cobblestone"), named("mossy_cobblestone")};
    static final BlockState LIGHT = named("white_wool"), GOLD = named("yellow_wool");
    /** What they have to patch and paint with: whatever came down the road. */
    static final String[] PAINT = {"yellow", "orange", "red", "light_blue", "lime", "magenta", "white", "cyan"};
    /** Canvas: broad stripes of two colors, with patches sewn on where it tore. */
    static BlockState canvas(Noise noise, int px, int y, int pz, boolean stripe, int one, int two) {
        double patch = noise.even(px + 0.7 * y, pz - 0.7 * y, 5, 1090);
        int of = patch > 0.86 ? (int) (noise.even(px, pz, 14, 1091) * 7.99) : stripe ? one : two;
        return named(PAINT[of] + "_wool");
    }
    static final Kingdom WHOSE = Kingdom.named("umrith");

    /** @param a the way it stands from the middle  @param r its wheels  @param half half its length  @param roll how far it leans  @param canvas how much of that is left  @param stands whether one can still walk in it  @param shaft which end one goes up at */
    private record Hall(double a, double d, double r, double half, double roll, double canvas, boolean stands, int lost, int shaft) {}
    private record Tower(double a, double d, double high, double leanX, double leanZ, double[] blades, double phase) {}

    final double way;
    final int floor;
    private final List<Hall> halls = new ArrayList<>();
    private final List<Tower> towers = new ArrayList<>();
    private final Map<String, Integer> mounts;

    Umrith(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, double way, Map<String, Integer> mounts) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.way = way;
        this.mounts = mounts;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x554D52495448L);
        floor = base + 1;
        int many = 6, up = r.nextInt(3);
        for (int k = 0; k < many; k++) {
            boolean stands = k != up;
            halls.add(new Hall(way + (k + 0.5) * 2 * Math.PI / many + 0.05 * r.nextGaussian(), 51 + 3 * r.nextDouble(), 13 + 3 * r.nextDouble(), 15.5 + 2.5 * r.nextDouble(), stands ? 0.05 * r.nextGaussian() : (r.nextInt(3) > 0 ? 1 : -1) * (0.2 + 0.08 * r.nextDouble()), stands ? 1 : 0.75, stands, stands ? 0 : 5 + r.nextInt(4), r.nextBoolean() ? 1 : -1));
        }
        int one = 1 + r.nextInt(2);
        for (int k = 0; k < 3; k++) {
            boolean good = k < 2;
            towers.add(new Tower(way + (one + 2 * k) * 2 * Math.PI / many, 66, good ? 66 + 10 * r.nextDouble() : 30 + 26 * r.nextDouble(), (good ? 0.04 : 0.11) * r.nextGaussian(), (good ? 0.04 : 0.11) * r.nextGaussian(), new double[]{good ? 34 + 4 * r.nextDouble() : 0, good ? 14 + 8 * r.nextDouble() : 24 * r.nextDouble(), good ? 34 + 3 * r.nextDouble() : 0}, 6 * r.nextDouble()));
        }
    }

    // Shape --------------------------------------------------------------------------------------

    double from(double cx, double cz) { return Math.hypot(cx - x - 0.5, cz - z - 0.5); }
    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(way) - v * Math.sin(way), z + 0.5 + u * Math.sin(way) + v * Math.cos(way)}; }
    private int[] spot(double u, double v) { double[] p = at(u, v); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    @Override double ground(int px, int pz, double natural) {
        double q = from(px + 0.5, pz + 0.5);
        if (q > WIDE) return natural;
        double t = Math.clamp((q - 74) / 20, 0, 1), rut = q > 45 && q < 61 ? 1 : 0;
        t = t * t * (3 - 2 * t);
        double here = floor + (q < 19 ? 5 * Math.pow(Math.clamp((19 - q) / 12, 0, 1), 0.8) : 0) - rut;
        return Math.round(here * (1 - t) + natural * t);
    }
    @Override BlockState cover(int px, int pz) {
        double q = from(px + 0.5, pz + 0.5), mix = 0.5 * noise.hash(px, pz, 1061) + 0.5 * noise.even(px, pz, 6, 1062);
        if (Math.abs(q - 45) < 1.6 || Math.abs(q - 61) < 1.6 || Math.abs(q - 53) < 1.2) return mix < 0.66 ? noise.hash(px, pz, 1063) < 0.5 ? RUT : named("coarse_dirt") : null;
        return q < 72 && mix < 0.36 ? named("coarse_dirt") : null;
    }
    @Override double trees(int px, int pz) { return Math.clamp((from(px, pz) - 76) / 12, 0, 1); }
    @Override boolean covers(int px, int pz) { return from(px, pz) < 72; }
    @Override int summit() { return floor + 112; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < WIDE ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int[] approach() { return spot(78, 0); }

    /** The middle of a hall's deck, and which way it goes and out from the ring. */
    private double[] deck(Hall h) { return new double[]{x + 0.5 + h.d * Math.cos(h.a), floor + h.r * (h.stands ? 0.72 : 0.5), z + 0.5 + h.d * Math.sin(h.a)}; }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        all.put("seat", new int[]{x, dug(x, z) + 2, z});
        int n = 1;
        for (Hall h : halls) if (h.stands) { double[] c = deck(h); all.put("hall " + n++, new int[]{(int) Math.floor(c[0]), (int) Math.floor(c[1]) + 1, (int) Math.floor(c[2])}); }
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        double[] a = at(26, 5), b = at(-68, 8), d = {x + 0.5 + 60 * Math.cos(towers.getFirst().a), z + 0.5 + 60 * Math.sin(towers.getFirst().a)};
        all.add(find(a[0], a[1], from + "pit"));
        all.add(find(b[0], b[1], from + "pit"));
        all.add(find(d[0], d[1], "old_world"));
        return all;
    }
    @Override String plan() { return "umrith floor " + floor + " halls " + halls.size() + " towers " + towers.size() + " rides " + mounts.keySet(); }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x57484545L);
        Masonry pile = new Masonry(base);
        for (Tower t : towers) tower(pile, t, r);
        for (Hall h : halls) hall(pile, h, r);
        seat(pile, r);
        poles(pile, r);
        // Whatever fell across the ways up has been cleared.
        for (Hall h : halls) if (h.stands) shaft(pile, h);
        guards(pile, r);
        return pile.finish(this::dug);
    }

    /** A round length of wood or iron, of mixed blocks. */
    private void rod(Masonry pile, double[] a, double[] b, double wide, double thin, BlockState[] of) {
        double n = Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2));
        for (double t = 0; t <= 1; t += 0.5 / Math.max(1, n)) {
            double w = wide + (thin - wide) * t, cx = a[0] + (b[0] - a[0]) * t, cy = a[1] + (b[1] - a[1]) * t, cz = a[2] + (b[2] - a[2]) * t;
            int k = (int) Math.ceil(w);
            for (int i = -k; i <= k; i++) for (int j = -k; j <= k; j++) for (int h = -k; h <= k; h++) {
                int px = (int) Math.floor(cx) + i, y = (int) Math.floor(cy) + h, pz = (int) Math.floor(cz) + j;
                if (Math.sqrt(Math.pow(px + 0.5 - cx, 2) + Math.pow(y + 0.5 - cy, 2) + Math.pow(pz + 0.5 - cz, 2)) <= w) pile.put(px, y, pz, of[(int) (noise.hash(px * 3L + y, pz - 5L * y, 1064) * of.length)]);
            }
        }
    }

    /** @param c its middle  @param n the way its axle points  @param lost how many of its 36 lengths of rim are gone */
    private void wheel(Masonry pile, RandomSource r, double[] c, double[] n, double wide, int lost) {
        double len = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        double[] a = {n[0] / len, n[1] / len, n[2] / len}, u = {-a[2], 0, a[0]};
        double ul = Math.hypot(u[0], u[2]);
        if (ul < 0.1) u = new double[]{1, 0, 0}; else u = new double[]{u[0] / ul, 0, u[2] / ul};
        double[] v = {u[1] * a[2] - u[2] * a[1], u[2] * a[0] - u[0] * a[2], u[0] * a[1] - u[1] * a[0]};
        int from = r.nextInt(36);
        double[] last = null;
        BlockState[] rim = {WOOD};
        for (int k = 0; k <= 36; k++) {
            double t = k * Math.PI / 18;
            double[] p = {c[0] + wide * (u[0] * Math.cos(t) + v[0] * Math.sin(t)), c[1] + wide * (u[1] * Math.cos(t) + v[1] * Math.sin(t)), c[2] + wide * (u[2] * Math.cos(t) + v[2] * Math.sin(t))};
            // What stands on the ground is never what is missing.
            if (last != null && !(Math.floorMod(k - from, 36) < lost && (p[1] > c[1] - 0.6 * wide || Math.abs(a[1]) > 0.7))) rod(pile, last, p, 1.3, 1.3, rim);
            last = p;
        }
        for (int k = 0; k < 8; k++) {
            if (r.nextInt(100) < (lost > 0 ? 28 : 8)) continue;
            double t = 0.1 + k * Math.PI / 4;
            rod(pile, c, new double[]{c[0] + wide * (u[0] * Math.cos(t) + v[0] * Math.sin(t)), c[1] + wide * (u[1] * Math.cos(t) + v[1] * Math.sin(t)), c[2] + wide * (u[2] * Math.cos(t) + v[2] * Math.sin(t))}, 0.85, 0.85, new BlockState[]{SPOKE});
        }
        rod(pile, new double[]{c[0] - 2 * a[0], c[1] - 2 * a[1], c[2] - 2 * a[2]}, new double[]{c[0] + 2 * a[0], c[1] + 2 * a[1], c[2] + 2 * a[2]}, 2.2, 2.2, new BlockState[]{HUB, WOOD});
    }

    private void hall(Masonry pile, Hall h, RandomSource r) {
        double c = Math.cos(h.a), s = Math.sin(h.a), half = 8.5;
        double[] m = deck(h), t = {-s, 0, c}, out = {c * Math.cos(h.roll), -Math.sin(h.roll), s * Math.cos(h.roll)}, up = {c * Math.sin(h.roll), Math.cos(h.roll), s * Math.sin(h.roll)};
        for (int g = -1; g <= 1; g += 2) {
            // The side it leans to has lost its wheel, which rolled its last and lies flat.
            if (!h.stands && g * h.roll > 0) {
                double[] p = {m[0] + 24 * g * c * 0.8 + 9 * t[0], floor + 1.4, m[2] + 24 * g * s * 0.8 + 9 * t[2]};
                for (int side = 1; side >= -1 && footAt(p) < h.r + 4; side -= 2) for (double o = 9; o < 18 && footAt(p) < h.r + 4; o += 4) { p[0] = m[0] + 19 * g * c + side * o * t[0]; p[2] = m[2] + 19 * g * s + side * o * t[2]; }
                if (Math.hypot(p[0] - x, p[2] - z) > 24 && footAt(p) >= h.r + 4) wheel(pile, r, p, new double[]{0.12 * c, 1, 0.12 * s}, h.r * 0.8, h.lost);
                continue;
            }
            wheel(pile, r, new double[]{m[0] + g * (half + 3) * out[0], floor - 1 + h.r + 1, m[2] + g * (half + 3) * out[2]}, new double[]{out[0], 0, out[2]}, h.r, h.lost);
        }
        rod(pile, new double[]{m[0] - 12 * out[0], m[1] - 1.4 - 12 * out[1], m[2] - 12 * out[2]}, new double[]{m[0] + 12 * out[0], m[1] - 1.4 + 12 * out[1], m[2] + 12 * out[2]}, 1, 1, new BlockState[]{WOOD});
        int n = (int) (h.half + half + 8);
        for (int px = (int) m[0] - n; px <= m[0] + n; px++) for (int pz = (int) m[2] - n; pz <= m[2] + n; pz++) for (int y = Math.max(floor, (int) m[1] - 12); y <= m[1] + 24; y++) {
            double dx = px + 0.5 - m[0], dy = y - Math.floor(m[1]), dz = pz + 0.5 - m[2], along = dx * t[0] + dz * t[2], v = dx * out[0] + dy * out[1] + dz * out[2], w = dx * up[0] + dy * up[1] + dz * up[2];
            if (Math.abs(along) > h.half + 0.5) continue;
            double e = Math.abs(along) / h.half, wide = half * (1.08 - 0.1 * e * e), arch = Math.hypot(v, w / 1.55);
            boolean hoop = Math.abs(Math.IEEEremainder(along + h.half, h.half / 3)) < 0.55;
            BlockState state = null;
            if (Math.abs(v) <= half && w > -1.1 && w <= 0) {
                double gone = noise.even(px + 3 * y, pz, 5, 1065);
                state = Math.abs(v) > half - 1 ? WOOD : h.stands || gone < 0.6 ? DECK[Math.floorMod((int) Math.floor(along * 0.8), 2)] : null;
            } else if (w > 0 && Math.abs(arch - wide) < 0.62 && hoop && (h.stands ? true : w < 9 * (0.4 + noise.even(along * 9, v > 0 ? 40 : 0, 9, 1066)))) state = HOOP;
            else if (w > 0 && Math.abs(arch - wide - 0.7) < 0.62 && noise.even(px + 0.6 * y, pz - 0.6 * y, 8, 1067) < 0.2 + 0.78 * h.canvas) state = canvas(noise, px, y, pz, Math.abs(Math.IEEEremainder(along, h.half * 2 / 3)) < 2, 0, halls.indexOf(h) % 2 == 0 ? 6 : 1 + halls.indexOf(h));
            else if (w > 0 && arch < wide - 0.6 && h.stands) state = pile.get(px, y, pz) != null && w < 1.2 ? null : AIR;
            if (state != null) pile.put(px, y, pz, state);
        }
        if (!h.stands) return;
        int top = (int) Math.floor(m[1]), g = h.shaft;
        // In it: a long table, bedding, chests at the far end.
        for (int k = -5; k <= 5; k++) {
            double u = k * 2.2;
            put(pile, m, t, out, u, 0, top + 1, k % 2 == 0 ? DECK[0] : named("spruce_slab"));
            if (Math.abs(k) == 4) Folk.lamp(pile, (int) Math.floor(m[0] + u * t[0] - 2.4 * out[0]), top + 1, (int) Math.floor(m[2] + u * t[2] - 2.4 * out[2]), named("spruce_fence"));
            if (k % 2 == 0) { if (Folk.bed(pile, new int[]{(int) Math.floor(m[0] + u * t[0] + 5.4 * out[0]), (int) Math.floor(m[2] + u * t[2] + 5.4 * out[2])}, top + 1, Math.atan2(t[2], t[0]), PAINT[r.nextInt(PAINT.length)]) && r.nextInt(3) > 0) pile.live((int) Math.floor(m[0] + u * t[0] + 3 * out[0]), top + 1, (int) Math.floor(m[2] + u * t[2] + 3 * out[2]), Folk.villager(r, "plains", "none", r.nextInt(3) == 0)); }
            else put(pile, m, t, out, u, 3.4, top + 1, named(PAINT[r.nextInt(PAINT.length)] + "_carpet"));
            if (r.nextInt(3) == 0) put(pile, m, t, out, u, -5.6, top + 1, r.nextBoolean() ? BARREL : Blocks.HAY_BLOCK.defaultBlockState());
        }
        int bx = (int) Math.floor(m[0] - g * (h.half - 3) * t[0]), bz = (int) Math.floor(m[2] - g * (h.half - 3) * t[2]);
        if (h == halls.stream().filter(Hall::stands).findFirst().orElse(null)) chest(pile, r, bx, top + 1, bz, "hoard");
        else store(pile, r, bx, top + 1, bz, BARREL, "barrel", "elysium_atlas:chests/court/store");
        WHOSE.keepers(pile, (int) Math.floor(m[0] + 3 * out[0]), top + 1, (int) Math.floor(m[2] + 3 * out[2]), 3, 1, new int[]{2, 2, 1, 0});
    }
    /** How near a place is to where one of the ways up comes down. */
    private double footAt(double[] p) {
        double near = 1e9;
        for (Hall h : halls) if (h.stands) {
            double c = Math.cos(h.a), s = Math.sin(h.a), along = h.shaft * (h.half + 9), in = 9;
            near = Math.min(near, Math.hypot(p[0] - (x + 0.5 + (h.d - in) * c - along * s), p[2] - (z + 0.5 + (h.d - in) * s + along * c)));
        }
        return near;
    }
    private void shaft(Masonry pile, Hall h) {
        double c = Math.cos(h.a), s = Math.sin(h.a);
        double[] m = deck(h), t = {-s, 0, c};
        // The shaft was let down to walk on: it goes in to the middle of the ring.
        int g = h.shaft, top = (int) Math.floor(m[1]);
        // Straight off the end first, clear of the deck, then in.
        double down = top - floor + 1.5;
        for (double d = -1; d <= down * 1.15 + 3; d += 0.4) {
            double u = g * (h.half - 0.5 + Math.min(d, 5) + 0.55 * Math.max(0, d - 5)), in = 0.84 * Math.max(0, d - 5), cx = m[0] + u * t[0] - in * c, cz = m[2] + u * t[2] - in * s;
            int y = top - (int) Math.floor(Math.max(0, d - 2) / 1.15);
            for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
                int px = (int) Math.floor(cx) + i, pz = (int) Math.floor(cz) + j;
                if (Math.hypot(px + 0.5 - cx, pz + 0.5 - cz) > 1.8 || y <= dug(px, pz)) continue;
                BlockState there = pile.get(px, y, pz);
                if (d > 0 || there == null || there.isAir()) pile.put(px, y, pz, DECK[1]);
                for (int k = 1; k <= 3; k++) { BlockState over = pile.get(px, y + k, pz); if (over != null && !over.is(Blocks.SPRUCE_PLANKS) && !over.is(Blocks.OAK_PLANKS)) pile.put(px, y + k, pz, AIR); }
            }
        }
    }
    private static void put(Masonry pile, double[] m, double[] t, double[] out, double u, double v, int y, BlockState state) {
        int px = (int) Math.floor(m[0] + u * t[0] + v * out[0]), pz = (int) Math.floor(m[2] + u * t[2] + v * out[2]);
        BlockState there = pile.get(px, y, pz);
        if ((there == null || there.isAir()) && pile.solid(px, y - 1, pz)) pile.put(px, y, pz, state);
    }

    private void tower(Masonry pile, Tower t, RandomSource r) {
        double px = x + 0.5 + t.d * Math.cos(t.a), pz = z + 0.5 + t.d * Math.sin(t.a);
        double[] top = {px + t.leanX * t.high, floor + t.high, pz + t.leanZ * t.high};
        rod(pile, new double[]{px, floor - 3, pz}, top, 3.2, 1.9, IRON);
        // Its blades face out over the city.
        double c = Math.cos(t.a), s = Math.sin(t.a);
        double[] hub = {top[0] + 4 * c, top[1] + 1, top[2] + 4 * s};
        if (t.blades[0] > 0) rod(pile, new double[]{top[0] - 3 * c, top[1] + 1, top[2] - 3 * s}, hub, 2.1, 1.8, IRON);
        for (int k = 0; k < 3; k++) if (t.blades[k] > 4 && t.blades[0] > 0) {
            double a = t.phase + k * 2 * Math.PI / 3, l = t.blades[k];
            double[] end = {hub[0] - s * Math.cos(a) * l + 1.5 * c, Math.max(floor + 3, hub[1] + Math.sin(a) * l), hub[2] + c * Math.cos(a) * l + 1.5 * s};
            rod(pile, hub, end, 1.8, 0.8, IRON);
        } else if (t.blades[k] > 4) {
            // This one lies in the grass.
            // Outward, clear of the halls' steps.
            double a = t.a - 0.7 + 1.4 * r.nextDouble(), l = t.blades[k] + 8;
            double ax = x + 0.5 + 73 * Math.cos(t.a), az = z + 0.5 + 73 * Math.sin(t.a);
            rod(pile, new double[]{ax, floor + 1.5, az}, new double[]{ax + l * Math.cos(a), floor + 2, az + l * Math.sin(a)}, 1.9, 0.8, IRON);
        }
    }

    /** The seat every hold kept ready for whoever rides in, and a fire before it. */
    private void seat(Masonry pile, RandomSource r) {
        int y = dug(x, z);
        for (int i = -7; i <= 7; i++) for (int j = -7; j <= 7; j++) { double q = Math.hypot(i, j); if (q < 6.3) pile.put(x + i, y + (q < 4.4 ? 1 : 0), z + j, STONES[noise.hash(x + i, z + j, 1068) < 0.6 ? 0 : 1]); }
        double c = Math.cos(way), s = Math.sin(way);
        for (double e = -2; e <= 2; e += 0.5) for (int h = 0; h < 6 - Math.abs(e) * 1.4; h++) pile.put((int) Math.floor(x + 0.5 - 1.6 * c - e * s), y + 2 + h, (int) Math.floor(z + 0.5 - 1.6 * s + e * c), named("dark_oak_planks"));
        for (double e = -1; e <= 1; e += 0.5) pile.put((int) Math.floor(x + 0.5 - 0.6 * c - e * s), y + 2, (int) Math.floor(z + 0.5 - 0.6 * s + e * c), named("dark_oak_slab"));
        for (int k = 0; k < 3; k++) { double a = way + 0.6 + k * 2.1; int px = (int) Math.floor(x + 0.5 + 12 * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + 12 * Math.sin(a)); pile.put(px, dug(px, pz), pz, Blocks.HAY_BLOCK.defaultBlockState()); pile.put(px, dug(px, pz) + 1, pz, Folk.fire()); }
        int[] p = spot(24, -3), q = spot(-24, 2), g = spot(4, 9);
        WHOSE.keepers(pile, p[0], dug(p[0], p[1]) + 1, p[1], 4, 2, new int[]{3, 1, 0, 0});
        WHOSE.keepers(pile, q[0], dug(q[0], q[1]) + 1, q[1], 2, 1, new int[]{0, 0, 1, 0});
        pile.live(g[0], dug(g[0], g[1]) + 1, g[1], being("iron_golem", r));
    }
    /** Flags on long poles, each its own color. */
    private void poles(Masonry pile, RandomSource r) {
        for (int k = 0; k < 9; k++) {
            double a = way + (k + 0.5) * 2 * Math.PI / 9, d = 27 + 2 * r.nextDouble(), high = 12 + 11 * r.nextDouble(), lx = 0.07 * r.nextGaussian() * high, lz = 0.07 * r.nextGaussian() * high;
            double px = x + 0.5 + d * Math.cos(a), pz = z + 0.5 + d * Math.sin(a);
            rod(pile, new double[]{px, floor, pz}, new double[]{px + lx, floor + high, pz + lz}, 0.72, 0.72, new BlockState[]{SPOKE});
            for (int j = 1; j < 8; j++) for (int h = 0; h < 3 - (j > 5 ? 1 : 0); h++) pile.put((int) Math.floor(px + lx) + j, (int) (floor + high - h - 0.3 * j), (int) Math.floor(pz + lz), h == 1 && k % 3 == 0 ? named("black_wool") : named(PAINT[k % 3 == 0 ? 0 : k % PAINT.length] + "_wool"));
        }
    }

    /** Riders in from the plains. */
    private void guards(Masonry pile, RandomSource r) {
        if (mounts.isEmpty()) return;
        String animal = mounts.containsKey("minecraft:horse") ? "minecraft:horse" : mounts.keySet().stream().sorted().findFirst().orElseThrow();
        for (int k = 0; k < 3; k++) {
            double a = way + 0.12 + k * 2 * Math.PI / 3;
            CompoundTag mount = Mounts.under(animal, WHOSE.standing(k == 0 ? "archer" : "fighter"), r);
            mount.putBoolean("PersistenceRequired", true);
            int px = (int) Math.floor(x + 0.5 + 69 * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + 69 * Math.sin(a));
            pile.live(px, dug(px, pz) + 1, pz, mount);
        }
    }
}
