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
 * The capital of those who let everyone in, and still do: one round roof of turf that comes down to the ground on every side, about a
 * hearth under the open sky that has not gone out, with tables all the way round it. Each people that came built its own chimney, of
 * the stone it knew, and no two are alike. It grew about the silos of an old grain elevator, their first shelter. Where the snow once
 * broke the roof in it has been boarded over with new planks.
 *
 * <p>The seed draws its girth, where it was mended, and the chimneys: how many, of what, how tall, and which way they lean.
 */
final class Tealloch extends Ruin {
    static final int WIDE = 90;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final BlockState AIR = Masonry.AIR, LOG = named("dark_oak_log"), PALE = named("stripped_spruce_log"), PLANK = named("spruce_planks"), POST = named("dark_oak_fence"), SLAB = named("spruce_slab"), SNOW = Blocks.SNOW_BLOCK.defaultBlockState(),
            TURF = Blocks.GRASS_BLOCK.defaultBlockState(), MOSS = named("moss_block"), EARTH = named("coarse_dirt"), GRAVEL = Blocks.GRAVEL.defaultBlockState(), BARREL = Blocks.BARREL.defaultBlockState();
    private static final BlockState[] ROUGH = {named("cobblestone"), named("andesite"), named("cobblestone"), named("mossy_cobblestone"), named("stone")}, SILO = {named("light_gray_concrete_powder"), named("smooth_stone"), named("light_gray_concrete_powder"), named("stone")};
    private static final BlockState[] NEW = {named("oak_planks"), named("stripped_oak_log")};
    /** The silos are painted anew each summer. */
    private static final BlockState[] BANDS = {named("red_terracotta"), named("yellow_terracotta"), named("light_blue_terracotta"), named("white_terracotta")};
    /** What the peoples built in. */
    static final BlockState[][] KINDS = {ROUGH, {named("bricks"), named("bricks"), named("granite")}, {named("mud_bricks"), named("packed_mud")}, {named("sandstone"), named("cut_sandstone")}, {named("polished_granite"), named("granite")}, {named("tuff_bricks"), named("tuff")}, {named("stone_bricks"), named("cracked_stone_bricks")}};
    static final Kingdom WHOSE = Kingdom.named("tealloch");

    private record Chimney(double a, double r, double thick, double high, double leanX, double leanZ, int kind, boolean lit) {}
    private record Silo(double u, double v, double r, double high) {}

    /** The way its great door looks. Smaller ones stand a sixth of the round apart from it. */
    final double way;
    final int floor;
    private final double size, phase, gave, starts;
    private final List<Chimney> chimneys = new ArrayList<>();
    private final List<Silo> silos = new ArrayList<>();

    Tealloch(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, double way) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.way = way;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x5445414CL);
        floor = base + 1;
        size = 50 + 4 * r.nextDouble();
        phase = 6 * r.nextDouble();
        int side = r.nextBoolean() ? 1 : -1;
        gave = way + side * (0.75 + 0.35 * r.nextDouble());
        starts = way - side * (1.7 + 0.8 * r.nextDouble());
        double v = -8 * side;
        for (int k = 0, n = 3 + r.nextInt(2); k < n; k++) { silos.add(new Silo(-19 - 3.5 * r.nextDouble(), v, 6.4 + 1.2 * r.nextDouble(), 36 + 32 * r.nextDouble())); v += 13.2 * side; }
        int many = 17 + r.nextInt(5);
        for (int k = 0; k < many; k++) {
            double a = 2 * Math.PI * (k + 0.35 * r.nextDouble()) / many + phase, d = new double[]{25, 34, 40}[k % 3] + 4 * r.nextDouble(), thick = 2.5 + 1.6 * r.nextDouble(), high = (18 + 28 * Math.pow(r.nextDouble(), 0.8)) * (r.nextInt(5) < 2 ? 0.6 : 1);
            double lx = 0.1 * r.nextGaussian() * high, lz = 0.1 * r.nextGaussian() * high;
            double cx = x + 0.5 + d * Math.cos(a), cz = z + 0.5 + d * Math.sin(a);
            if (door(cx, cz) < thick + 3.6 || silos.stream().anyMatch(s -> Math.hypot(u(cx, cz) - s.u, v(cx, cz) - s.v) < s.r + thick + 1.5)) continue;
            chimneys.add(new Chimney(a, d, thick, high, lx, lz, r.nextInt(KINDS.length), true));
        }
    }

    // Shape --------------------------------------------------------------------------------------

    double[] at(double u, double v) { return new double[]{x + 0.5 + u * Math.cos(way) - v * Math.sin(way), z + 0.5 + u * Math.sin(way) + v * Math.cos(way)}; }
    private double u(double cx, double cz) { return (cx - x - 0.5) * Math.cos(way) + (cz - z - 0.5) * Math.sin(way); }
    private double v(double cx, double cz) { return -(cx - x - 0.5) * Math.sin(way) + (cz - z - 0.5) * Math.cos(way); }
    double from(double cx, double cz) { return Math.hypot(cx - x - 0.5, cz - z - 0.5); }
    /** Blocks to the middle line of the nearest way in; the first is the great one. */
    private double door(double cx, double cz) { double a = Math.atan2(cz - z - 0.5, cx - x - 0.5) - way, near = Math.IEEEremainder(a, Math.PI / 3); return Math.abs(near) * from(cx, cz); }
    private boolean great(double a) { return Kigume.apart(a, way) < Math.PI / 6; }
    /** How far the eaves are from the middle. */
    double eaves(double a) { return size + 3 * Math.sin(5 * a + phase); }
    /** How hard the snow once pressed on a side: over about 0.6 it came through, and there the roof is new. */
    private double mended(double a) { double p = Kigume.apart(a, gave) / 0.72, q = Kigume.apart(a, starts) / 0.42; return Math.exp(-p * p) + Math.exp(-q * q); }
    /** The height of the roof over the floor: a ring that rises to the crown and dips to the smoke hole. */
    private static double roofed(double q, double out) { return 27 * (q < 25 ? 0.55 + 0.45 * Math.pow(Math.clamp((q - 13) / 12, 0, 1), 0.7) : 1 - Math.pow(Math.clamp((q - 25) / (out - 25), 0, 1), 1.15)); }

    @Override double ground(int px, int pz, double natural) {
        double q = from(px + 0.5, pz + 0.5);
        if (q > WIDE) return natural;
        double t = Math.clamp((q - 60) / 28, 0, 1);
        t = t * t * (3 - 2 * t);
        return Math.round(floor * (1 - t) + natural * t);
    }
    @Override BlockState cover(int px, int pz) {
        double q = from(px + 0.5, pz + 0.5), mix = noise.hash(px, pz, 1001);
        if (q < size + 2) return mix < 0.45 ? EARTH : mix < 0.7 ? Blocks.DIRT_PATH.defaultBlockState() : mix < 0.85 ? GRAVEL : named("cobblestone");
        return q < 66 && mix < 0.25 ? EARTH : null;
    }
    @Override double trees(int px, int pz) { return Math.clamp((from(px, pz) - 66) / 12, 0, 1); }
    @Override boolean covers(int px, int pz) { return from(px, pz) < 60; }
    @Override int summit() { return floor + 74; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        return Math.hypot(dx, dz) < WIDE ? summit() : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    private int[] spot(double u, double v) { double[] p = at(u, v); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    @Override int[] approach() { return spot(66, 0); }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        int[] h = spot(11.5, 0), t = spot(-30, 0), s = spot(30, 0);
        all.put("hearth", new int[]{h[0], floor + 1, h[1]});
        all.put("tables", new int[]{s[0], floor + 1, s[1]});
        Silo first = silos.getFirst();
        int[] in = spot(first.u, first.v);
        all.put("silo", new int[]{in[0], floor + 1, in[1]});
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        double[] a = at(60, 11), b = {x + 0.5 + 44 * Math.cos(gave), z + 0.5 + 44 * Math.sin(gave)}, c = {x + 0.5 + 58 * Math.cos(way + 2.6), z + 0.5 + 58 * Math.sin(way + 2.6)}, d = at(-12, 0);
        all.add(find(a[0], a[1], from + "pit"));
        all.add(find(c[0], c[1], from + "pit"));
        all.add(find(d[0], d[1], "old_world"));
        return all;
    }
    @Override String plan() { return "tealloch floor " + floor + " door " + (int) Math.toDegrees(way) + " chimneys " + chimneys.size() + " silos " + silos.size(); }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x484541525448L);
        Masonry pile = new Masonry(base);
        roof(pile);
        frame(pile, r);
        tables(pile, r);
        hearth(pile);
        silos(pile);
        for (Chimney c : chimneys) chimney(pile, c);
        guests(pile, r);
        guards(pile, r);
        return pile.finish(this::dug);
    }

    private static BlockState of(Noise noise, BlockState[] kind, int px, int y, int pz) { return kind[(int) (noise.hash(px * 7L + y, pz * 3L - y, 1002) * kind.length)]; }
    /** Turf, with old snow where the sun does not get to it. */
    static BlockState sod(Noise noise, int px, int pz, double north) {
        double n = noise.even(px, pz, 9, 1003) + 0.12 * (noise.hash(px, pz, 1004) - 0.5);
        return n < 0.46 + 0.34 * north ? SNOW : noise.hash(px, pz, 1005) < 0.14 ? MOSS : TURF;
    }

    private void roof(Masonry pile) {
        int n = (int) size + 5;
        for (int px = x - n; px <= x + n; px++) for (int pz = z - n; pz <= z + n; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, q = from(cx, cz), a = Math.atan2(cz - z - 0.5, cx - x - 0.5), out = eaves(a);
            if (q > out || q < 13) continue;
            double top = floor + roofed(q, out), gone = mended(a) * (0.75 + 0.7 * noise.even(px, pz, 8, 1006)), aside = door(cx, cz);
            double wide = great(a) ? 8.5 : 4.4, high = great(a) ? 16 : 7.5, arch = aside < wide ? high * Math.sqrt(1 - aside * aside / (wide * wide)) : 0;
            boolean passage = q > 30 && arch > 0;
            boolean fresh = gone >= 0.62;
            for (int y = (int) Math.ceil(top - 3.2); y <= top; y++) {
                if (y <= floor || passage && y - floor < arch) continue;
                pile.put(px, y, pz, y > top - 1 ? fresh ? NEW[Math.floorMod((int) (q / 1.4), 5) == 0 ? 1 : 0] : sod(noise, px, pz, -Math.sin(a)) : y > top - 2 && !fresh ? Blocks.DIRT.defaultBlockState() : passage && y - floor < arch + 1.2 ? LOG : PLANK);
            }
            // Its foot stands on stones, and the sides of a way in are boarded up to the roof.
            if (q > out - 5 && !passage) for (int y = floor + 1; y < top - 2; y++) pile.put(px, y, pz, of(noise, ROUGH, px, y, pz));
            else if (q > 38 && !passage && aside < wide + 1.2) for (int y = floor + 1; y < top - 2; y++) pile.put(px, y, pz, y % 5 == 0 ? LOG : PLANK);
        }
    }

    private void frame(Masonry pile, RandomSource r) {
        for (int k = 0; k < 30; k++) {
            double a = way + Math.PI / 30 + 2 * Math.PI * k / 30, c = Math.cos(a), s = Math.sin(a), out = eaves(a), to = out - 3;
            for (double d = 20; d + 3 <= to; d += 3) Kigume.tube(pile, new double[]{x + 0.5 + d * c, floor + roofed(d, out) - 4, z + 0.5 + d * s}, new double[]{x + 0.5 + (d + 3) * c, floor + roofed(d + 3, out) - 4, z + 0.5 + (d + 3) * s}, 0.85, LOG, false);
            if (k % 2 == 0) Kigume.tube(pile, new double[]{x + 0.5 + 27 * c, floor - 1, z + 0.5 + 27 * s}, new double[]{x + 0.5 + 26 * c, floor + 23, z + 0.5 + 26 * s}, 1.2, PALE, false);
        }
        for (double d : new double[]{20, 33}) for (double a = 0; a < 2 * Math.PI; a += 0.6 / d) {
            int px = (int) Math.floor(x + 0.5 + d * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + d * Math.sin(a));
            pile.put(px, (int) (floor + roofed(d, eaves(a)) - 4), pz, LOG);
        }
    }

    /** One long table that goes all the way round, with a seat for everybody. */
    private void tables(Masonry pile, RandomSource r) {
        for (int px = x - 48; px <= x + 48; px++) for (int pz = z - 48; pz <= z + 48; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, q = from(cx, cz), a = Math.atan2(cz - z - 0.5, cx - x - 0.5);
            if (door(cx, cz) < 5 || pile.get(px, floor + 1, pz) != null) continue;
            if (Math.abs(q - 31) < 0.9) { if (noise.hash(px, pz, 1009) < 0.09) pile.put(px, floor + 2, pz, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 1 + (int) (3.9 * noise.hash(px, pz, 1008))).setValue(BlockStateProperties.LIT, true)); pile.put(px, floor + 1, pz, named("spruce_slab").setValue(BlockStateProperties.SLAB_TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP)); }
            else if ((Math.abs(q - 28.6) < 0.5 || Math.abs(q - 33.4) < 0.5) && noise.hash(px, pz, 1010) < 0.85) pile.put(px, floor + 1, pz, SLAB);
            else if (q > 39.5 && q < 42.5 && noise.hash(px, pz, 1011) < 0.25) pile.put(px, floor + 1, pz, new BlockState[]{named("red_carpet"), named("white_carpet"), named("brown_carpet"), Blocks.HAY_BLOCK.defaultBlockState()}[(int) (noise.even(px, pz, 5, 1012) * 3.99)]);
        }
        for (int k = 0, put = 0; k < 40 && put < 5; k++) {
            double a = r.nextDouble() * 6.28, d = 43;
            int px = (int) Math.floor(x + 0.5 + d * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + d * Math.sin(a));
            if (door(px + 0.5, pz + 0.5) < 8 || pile.get(px, floor + 1, pz) != null) continue;
            if (put++ == 0) chest(pile, r, px, floor + 1, pz, "hoard"); else store(pile, r, px, floor + 1, pz, BARREL, "barrel", "elysium_atlas:chests/court/store");
        }
    }

    /** Whoever came last sleeps along the outer wall, a bed each, and nobody asks for how long. */
    private void guests(Masonry pile, RandomSource r) {
        String[] from = {"snow", "taiga", "plains", "desert", "savanna", "swamp", "jungle"}, dyes = {"red", "white", "brown", "orange", "blue", "green", "yellow"};
        for (int k = 0, slept = 0; k < 90 && slept < 16; k++) {
            double a = r.nextDouble() * 2 * Math.PI, d = 37.5;
            int[] p = {(int) Math.floor(x + 0.5 + d * Math.cos(a)), (int) Math.floor(z + 0.5 + d * Math.sin(a))};
            if (door(p[0] + 0.5, p[1] + 0.5) < 7 || pile.get(p[0], floor + 1, p[1]) != null || pile.get(p[0], floor + 2, p[1]) != null) continue;
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) if (pile.get(p[0] + i, floor + 1, p[1] + j) == null && !pile.solid(p[0] + i, floor, p[1] + j)) pile.put(p[0] + i, floor, p[1] + j, PLANK);
            if (!Folk.bed(pile, p, floor + 1, a, dyes[r.nextInt(dyes.length)])) continue;
            slept++;
            double in = 35.5;
            int[] q = {(int) Math.floor(x + 0.5 + in * Math.cos(a)), (int) Math.floor(z + 0.5 + in * Math.sin(a))};
            if (r.nextInt(4) > 0 && pile.get(q[0], floor + 1, q[1]) == null) pile.live(q[0], floor + 1, q[1], Folk.villager(r, from[r.nextInt(from.length)], "none", r.nextInt(4) == 0));
        }
        // Lanterns on the inner ring of beams.
        for (double a = 0; a < 2 * Math.PI; a += Math.PI / 9) for (double d : new double[]{20, 33}) {
            int px = (int) Math.floor(x + 0.5 + d * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + d * Math.sin(a)), y = (int) (floor + roofed(d, eaves(a)) - 4);
            if (!pile.solid(px, y, pz)) continue;
            int down = 2 + r.nextInt(4);
            for (int k = 1; k < down; k++) if (pile.get(px, y - k, pz) == null) pile.put(px, y - k, pz, named("iron_chain"));
            if (pile.get(px, y - down, pz) == null) pile.put(px, y - down, pz, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
        }
    }

    private void hearth(Masonry pile) {
        for (int px = x - 11; px <= x + 11; px++) for (int pz = z - 11; pz <= z + 11; pz++) {
            double q = from(px + 0.5, pz + 0.5), a = Math.atan2(pz - z, px - x), rim = 8.6 + 0.9 * Math.cos(9 * a);
            if (q > rim) continue;
            for (int y = floor; y <= floor + (q > 6.2 ? 2 : 1); y++) pile.put(px, y, pz, q > 6.2 ? of(noise, ROUGH, px, y, pz) : noise.hash(px, pz, 1013) < 0.5 ? GRAVEL : named("coal_block"));
            if (q < 1.6 || q < 5.6 && noise.hash(px, pz, 1007) < 0.22) pile.put(px, floor + 2, pz, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true).setValue(BlockStateProperties.SIGNAL_FIRE, q < 1.6));
        }
    }

    private void silos(Masonry pile) {
        for (int k = 0; k < silos.size(); k++) {
            Silo s = silos.get(k);
            double[] c = at(s.u, s.v);
            int n = (int) s.r + 1;
            for (int px = (int) c[0] - n; px <= c[0] + n; px++) for (int pz = (int) c[1] - n; pz <= c[1] + n; pz++) {
                double dx = px + 0.5 - c[0], dz = pz + 0.5 - c[1], q = Math.hypot(dx, dz);
                if (q > s.r) continue;
                double top = floor + s.high + 0.45 * (s.r - q);
                // A hatch toward the hearth.
                boolean hatch = dx * Math.cos(way) + dz * Math.sin(way) > 0 && Math.abs(-dx * Math.sin(way) + dz * Math.cos(way)) < 1.6;
                for (int y = floor - 1; y <= top; y++) {
                    boolean shell = q > s.r - 1.7;
                    if (y > floor && (!shell || hatch && y < floor + 5)) { pile.put(px, y, pz, AIR); continue; }
                    pile.put(px, y, pz, y > floor + 27 && (y - floor) / 5 % 2 == 0 ? BANDS[k % BANDS.length] : of(noise, SILO, px, y, pz));
                }
            }
            int[] b = {(int) Math.floor(c[0] - 2 * Math.cos(way)), (int) Math.floor(c[1] - 2 * Math.sin(way))};
            pile.put(b[0], floor + 1, b[1], Blocks.HAY_BLOCK.defaultBlockState());
        }
    }

    private void chimney(Masonry pile, Chimney c) {
        double bx = x + 0.5 + c.r * Math.cos(c.a), bz = z + 0.5 + c.r * Math.sin(c.a), top = floor + 14 + c.high;
        BlockState[] kind = KINDS[c.kind];
        // Which side the fire is on.
        double in = c.a + Math.PI;
        for (int y = floor - 1; y <= top + 2; y++) {
            double t = Math.max(0, (y - floor) / (top - floor)), cx = bx + c.leanX * t * t, cz = bz + c.leanZ * t * t, wide = c.thick * (y > top ? 1.05 : 1.25 - 0.4 * Math.min(1, t * 1.6)) + (y < floor + 4 ? 0.7 : 0);
            int n = (int) wide + 1;
            for (int px = (int) cx - n; px <= cx + n; px++) for (int pz = (int) cz - n; pz <= cz + n; pz++) {
                double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, q = Math.hypot(dx, dz);
                if (q > wide) continue;
                boolean fire = y > floor && y < floor + 4 && dx * Math.cos(in) + dz * Math.sin(in) > 0 && Math.abs(-dx * Math.sin(in) + dz * Math.cos(in)) < 1.3, flue = q < 0.8 && y > top - 4;
                pile.put(px, y, pz, fire || flue ? AIR : of(noise, kind, px, y, pz));
            }
        }
        double tx = bx + c.leanX * 0.9, tz = bz + c.leanZ * 0.9;
        if (c.lit) pile.put((int) Math.floor(tx), (int) top - 3, (int) Math.floor(tz), Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.SIGNAL_FIRE, true));
        pile.put((int) Math.floor(bx + 1.6 * Math.cos(in)), floor + 1, (int) Math.floor(bz + 1.6 * Math.sin(in)), Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, c.lit));
    }

    /** Soldiers at the table, by the hearth and behind the silos, and one who walks a wolf. */
    private void guards(Masonry pile, RandomSource r) {
        stand(pile, 16, 4, 4 + r.nextInt(2), 2, new int[]{3, 1, 0, 0});
        stand(pile, 36, 0, 3, 1, new int[]{1, 2, 1, 0});
        stand(pile, -36, 0, 1, 1, new int[]{0, 0, 0, 1});
        for (int s = -1; s <= 1; s += 2) { int[] p = spot(size + 6, 11 * s); Guards.flag(pile, p[0], dug(p[0], p[1]) + 1, p[1], 5, WHOSE.colors, City.facing(way)); }
        // The wolf's walk goes past the door.
        CompoundTag keeper = WHOSE.standing("fighter");
        int[] p = spot(60, -4), q = spot(61, -6);
        if (dug(p[0], p[1]) == dug(q[0], q[1])) Guards.led(pile, r, p, q, dug(p[0], p[1]) + 1, keeper, "minecraft:wolf");
        else pile.live(p[0], dug(p[0], p[1]) + 1, p[1], keeper);
    }
    private void stand(Masonry pile, double u, double v, int all, int atOnce, int[] weights) {
        int[] p = spot(u, v);
        for (int y = 1; y <= 3; y++) if (pile.get(p[0], floor + y, p[1]) != null) pile.put(p[0], floor + y, p[1], AIR);
        WHOSE.keepers(pile, p[0], floor + 1, p[1], all, atOnce, weights);
    }
}
