package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A radio tower of the old world: legs that lean together round a slender mast, a round hut at its foot with the
 * transmitter, and a line of shafts out to a flywheel. Its tubes have burnt out, some of the mast is gone and nothing turns
 * the shaft; whoever sees to all three has a tower that carries a voice past the horizon.
 *
 * <p>The seed draws its height, how many legs, how they curve and which way they are turned, the bracing between them, the
 * dishes, the rust, and whether its head has come down and lies in the grass.
 */
final class OldTower {
    /** Blocks from the middle that anything built can reach; and how far the levelled ground takes to meet the land. */
    static final int WIDE = 30, SKIRT = 12;
    private static final int HUT = 3, SET = 2;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), CONCRETE = named("light_gray_concrete"), WORN = named("andesite"), CRACKED = named("cobblestone");
    private static final BlockState[] STEEL = {named("polished_deepslate"), named("polished_deepslate"), named("gray_concrete"), named("tuff_bricks")},
            RUST = {named("brown_terracotta"), named("brown_terracotta"), named("granite"), named("terracotta")};
    /** Waxed, so that it stays rust and does not turn green in time. */
    private static final BlockState BARS = named("iron_bars"), RUSTED_BARS = named("waxed_exposed_copper_bars");
    private static final BooleanProperty[] SIDES = {BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST};
    private static final int[][] WAYS = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    private static BlockState named(String name) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState(); }
    private static BlockState radio(String name, BlockState otherwise) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("elysium_radio", name)).map(Block::defaultBlockState).orElse(otherwise);
    }
    static boolean known() { return radio("transmitter", null) != null; }

    final int x, z, base;
    private final long seed;
    private final Noise noise;
    private final Decay decay;
    private final IntBinaryOperator surface;
    /** Which way the door looks. */
    private final Direction door;
    private final int high, legs;
    /** How far out the legs stand, how strongly they curve in, and where the legs end and the mast goes on alone. */
    private final double foot, curve, turn, rust;
    private final int frame;
    /** Where the tower has broken off, or above its tip. */
    private final int cut;
    private enum Brace { CROSS, ZIGZAG, SLANT }
    private final Brace brace;
    private volatile Map<Long, List<Thing>> cubes;
    private Long2IntOpenHashMap roofs;
    private final List<BlockPos> gaps = new ArrayList<>();

    private record Thing(int x, int y, int z, BlockState state, CompoundTag tag) {}

    /** @param surface the finished ground, for what has fallen onto it */
    OldTower(int x, int z, int base, long seed, Noise noise, Decay decay, IntBinaryOperator surface) {
        this.x = x; this.z = z; this.base = base; this.seed = seed; this.noise = noise; this.decay = decay; this.surface = surface;
        RandomSource r = RandomSource.create(seed);
        door = Direction.from2DDataValue(r.nextInt(4));
        double tall = Math.pow(r.nextDouble(), 1.3);
        high = (int) (EarthMasts.least("high") + (EarthMasts.most("high") - EarthMasts.least("high")) * tall);
        double many = r.nextDouble();
        legs = many < 0.4 ? 3 : many < 0.58 ? 4 : many < 0.8 ? 5 : 6;
        foot = Math.clamp(high * (0.095 + 0.04 * r.nextDouble()), 6.2, 11);
        curve = r.nextDouble() < 0.4 ? 1 : 1.2 + 0.9 * r.nextDouble();
        // The door opens between two legs.
        turn = Math.atan2(door.getStepZ(), door.getStepX()) + Math.PI / legs + (r.nextDouble() - 0.5) * 0.3;
        frame = (int) (high * (0.8 + 0.12 * r.nextDouble()));
        cut = r.nextDouble() < 0.35 - 0.3 * decay.dust() + 0.2 * decay.frost() ? (int) (high * (0.5 + 0.35 * r.nextDouble())) : high + 9;
        rust = Math.clamp(0.25 + 0.6 * r.nextDouble() + 0.5 * decay.salt() - 0.3 * decay.dust(), 0.1, 0.95);
        brace = Brace.values()[r.nextInt(3)];
    }

    String plan() { return high + " high, " + legs + " legs" + (cut < high ? ", broken at " + cut : "") + ", " + brace + ", rust " + Math.round(rust * 100) + ", door " + door; }

    // Ground -------------------------------------------------------------------------------------

    private double out(int px, int pz) { return Math.hypot(px - x, pz - z); }

    /** Cut level into higher ground. Lower ground is only filled about the hut: beyond it the legs reach down. */
    double ground(int px, int pz, double natural) {
        if (natural < base) {
            // Steps up to the door, then a crag that meets any slope long before the tower's square ends.
            double d = out(px, pz) - HUT - 2.5;
            return Math.max(natural, base - Math.max(0, d) - 5 * Math.max(0, d - 3.5) - 1.5 * noise.even(px, pz, 5, 440) * Math.max(0, d - 3.5));
        }
        double t = (out(px, pz) - foot - 2) / SKIRT;
        if (t >= 1) return natural;
        t = Math.max(0, t);
        t = t * t * (3 - 2 * t);
        return base * (1 - t) + natural * t;
    }

    boolean covers(int px, int pz) { return out(px, pz) < foot + 4; }

    /** A ring of trodden gravel about the hut, broken up. */
    BlockState cover(int px, int pz) {
        double d = out(px, pz);
        return d < foot + 1 && noise.even(px, pz, 4, 431) > 0.3 + 0.5 * d / foot + 0.25 * decay.green() ? Blocks.GRAVEL.defaultBlockState() : null;
    }

    double trees(int px, int pz) { return Math.clamp((out(px, pz) - foot - 1) / 14, 0, 1); }

    // Pieces -------------------------------------------------------------------------------------

    /** Places are given from the middle of the hut's floor. A packed one ends at 2,047, so heights are too. */
    private final class Pile {
        final Long2ObjectOpenHashMap<Thing> at = new Long2ObjectOpenHashMap<>();
        final RandomSource r = RandomSource.create(seed ^ 0x4D415354L);
        void put(int dx, int h, int dz, BlockState state, CompoundTag tag) { at.put(BlockPos.asLong(dx, h, dz), new Thing(x + dx, base + h, z + dz, state, tag)); }
        void put(int dx, int h, int dz, BlockState state) { put(dx, h, dz, state, null); }
        BlockState get(int dx, int h, int dz) { Thing t = at.get(BlockPos.asLong(dx, h, dz)); return t == null || t.state.isAir() ? null : t.state; }

        /** Fills a straight run whose blocks all share a face with the next; thin stuff never takes the place of thick. */
        void line(double[] a, double[] b, boolean thick, double lost) {
            double len = Math.max(1, Math.hypot(Math.hypot(b[0] - a[0], b[1] - a[1]), b[2] - a[2]));
            int[] was = null;
            for (double t = 0; t <= len + 0.01; t += 0.2) {
                int[] c = {(int) Math.round(a[0] + (b[0] - a[0]) * t / len), (int) Math.round(a[1] + (b[1] - a[1]) * t / len), (int) Math.round(a[2] + (b[2] - a[2]) * t / len)};
                if (was == null) set(c, thick, lost);
                else for (int axis : new int[]{0, 2, 1}) while (was[axis] != c[axis]) { was[axis] += Integer.signum(c[axis] - was[axis]); set(was, thick, lost); }
                was = c;
            }
        }
        void set(int[] c, boolean thick, double lost) {
            BlockState there = get(c[0], c[1], c[2]);
            if (there != null && (!thick || !(there.is(BARS.getBlock()) || there.is(RUSTED_BARS.getBlock())))) return;
            if (lost > 0 && noise.hash(x + c[0] * 31L + c[1], z + c[2], 432) < lost) return;
            put(c[0], c[1], c[2], metal(c[0], c[1], c[2], thick));
        }
    }

    /** Steel, with rust that runs down it in streaks. */
    private BlockState metal(int dx, int h, int dz, boolean thick) {
        boolean gone = noise.even((x + dx) * 3 + (z + dz) * 5, (base + h) / 4.0, 3, 433) < rust;
        if (!thick) return gone ? RUSTED_BARS : BARS;
        BlockState[] of = gone ? RUST : STEEL;
        return of[(int) (noise.hash(x + dx + 7L * (h >> 1), z + dz, 434) * of.length)];
    }

    /** Blocks from the middle to the legs at a height. */
    private double reach(double h) { return 1.7 + (foot - 1.7) * Math.pow(Math.clamp(1 - h / frame, 0, 1), curve); }
    private double[] leg(int n, double h) {
        double a = turn + 2 * Math.PI * n / legs, d = reach(Math.max(0, h));
        return new double[]{d * Math.cos(a), h, d * Math.sin(a)};
    }
    /** Whether a height is above the break, which is ragged. */
    private boolean broken(int dx, int h, int dz) { return h > cut + 5 * noise.at(x + dx, z + dz, 4, 435); }

    private Map<Long, List<Thing>> blocks() {
        Map<Long, List<Thing>> known = cubes;
        if (known != null) return known;
        // What lies about follows the land, whose map may not be here yet: asked for before the lock is taken.
        List<int[]> fallen = fallen();
        int[] feet = feet();
        synchronized (this) { return cubes != null ? cubes : (cubes = build(fallen, feet)); }
    }

    private Map<Long, List<Thing>> build(List<int[]> fallen, int[] feet) {
        Pile pile = new Pile();
        frame(pile, feet);
        dishes(pile);
        pile.at.values().removeIf(t -> broken(t.x - x, t.y - base, t.z - z));
        hut(pile);
        mast(pile);
        drive(pile);
        for (int[] f : fallen) pile.set(f, f[3] == 1, 0);
        settle(pile);
        join(pile);

        Map<Long, List<Thing>> made = new HashMap<>();
        Long2IntOpenHashMap top = new Long2IntOpenHashMap();
        top.defaultReturnValue(Built.NOTHING);
        for (Thing t : pile.at.values()) {
            made.computeIfAbsent(BlockPos.asLong(t.x >> 4, t.y >> 4, t.z >> 4), k -> new ArrayList<>()).add(t);
            if (t.state.propagatesSkylightDown() && t.state.getLightDampening() == 0) continue;
            long col = BlockPos.asLong(t.x, 0, t.z);
            if (t.y > top.get(col)) top.put(col, t.y);
        }
        roofs = top;
        return made;
    }

    /** How far below the hut's floor the ground under each leg is. */
    private int[] feet() {
        int[] feet = new int[legs];
        for (int n = 0; n < legs; n++) {
            double[] at = leg(n, 0);
            feet[n] = Math.min(0, surface.applyAsInt(x + (int) Math.round(at[0]), z + (int) Math.round(at[2])) - base);
        }
        return feet;
    }

    private void frame(Pile p, int[] feet) {
        for (int n = 0; n < legs; n++) {
            double[] at = leg(n, 0);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (dx * dx + dz * dz < 5)
                for (int h = feet[n] - 4; h <= feet[n] + (dx * dx + dz * dz < 2 ? 1 : 0); h++) p.put((int) Math.round(at[0]) + dx, h, (int) Math.round(at[2]) + dz, noise.hash(x + dx + 9L * n, z + dz + h, 436) < 0.3 ? WORN : CONCRETE);
            p.line(new double[]{at[0], feet[n], at[2]}, at, true, 0);
            for (int h = 0; h < frame; h += 2) p.line(leg(n, h), leg(n, Math.min(frame, h + 2)), true, 0);
        }
        List<Integer> rings = new ArrayList<>();
        for (double h = 7; h < frame; h += Math.max(5, reach(h) * (0.95 + 0.15 * legs / 3))) rings.add((int) h);
        rings.add(frame);
        int below = 1;
        for (int k = 0; k < rings.size(); k++) {
            int h = rings.get(k);
            for (int n = 0; n < legs; n++) {
                // Lower rings are heavy ones.
                p.line(leg(n, h), leg(n + 1, h), k == 0 || k % 4 == 0 && reach(h) > 4, 0.05);
                boolean up = (n + k) % 2 == 0;
                double lost = 0.06 + 0.1 * rust;
                // The lowest stays open to walk through.
                if (k == 0) continue;
                // Where the legs have come close they need no more than rings.
                if (reach(h) > 2.7) {
                    if (brace == Brace.CROSS || brace == Brace.SLANT || up) p.line(leg(n, below), leg(n + 1, h), false, lost);
                    if (brace == Brace.CROSS || brace == Brace.ZIGZAG && !up) p.line(leg(n + 1, below), leg(n, h), false, lost);
                }
                // Stays that hold the mast.
                if ((legs < 5 || n % 2 == k % 2)) p.line(leg(n, h), new double[]{0, h, 0}, false, 0);
            }
            below = h;
        }
    }

    /** Drums and dishes on the legs, looking out. */
    private void dishes(Pile p) {
        int many = p.r.nextInt(5);
        for (int d = 0; d < many; d++) {
            int n = p.r.nextInt(legs), h = (int) (frame * (0.35 + 0.5 * p.r.nextDouble())), wide = p.r.nextInt(3) == 0 ? 3 : 2;
            double[] at = leg(n, h);
            Direction to = Direction.getApproximateNearest(at[0], 0, at[2]);
            int cx = (int) Math.round(at[0]) + 2 * to.getStepX(), cz = (int) Math.round(at[2]) + 2 * to.getStepZ(), sx = to.getStepX() == 0 ? 1 : 0, sz = 1 - sx;
            p.line(at, new double[]{cx, h, cz}, true, 0);
            double bitten = p.r.nextDouble() * 6.3;
            for (int a = -wide; a <= wide; a++) for (int b = -wide; b <= wide; b++) {
                double far = Math.hypot(a, b);
                if (far > wide + 0.3 || far > 1 && Math.cos(Math.atan2(b, a) - bitten) > 0.75 && p.r.nextDouble() < 0.7) continue;
                // A shallow bowl: its rim stands forward.
                int fore = far > wide - 0.6 ? 1 : 0;
                BlockState shell = noise.even(a * 3 + d * 40, h + b, 3, 437) < rust * 0.45 ? RUST[1] : named(far > wide - 0.6 ? "light_gray_concrete" : "white_concrete");
                p.put(cx + a * sx + fore * to.getStepX(), h + b, cz + a * sz + fore * to.getStepZ(), shell);
                if (fore == 1 && far > wide - 0.6 && far <= wide + 0.3) p.put(cx + a * sx, h + b, cz + a * sz, shell);
            }
        }
    }

    /** The round hut: its roof half gone, its door open. */
    private void hut(Pile p) {
        double fell = p.r.nextDouble() * 2 * Math.PI, open = 0.25 + 0.5 * p.r.nextDouble();
        for (int dz = -HUT - 1; dz <= HUT + 1; dz++) for (int dx = -HUT - 1; dx <= HUT + 1; dx++) {
            double d = Math.hypot(dx, dz);
            if (d > HUT + 0.6) continue;
            boolean wall = d > HUT - 0.6, way = dx * door.getStepX() + dz * door.getStepZ() > 0 && Math.abs(dx * door.getStepZ() + dz * door.getStepX()) < 1;
            boolean side = !way && wall && (dx == 0 || dz == 0) && dx * door.getStepX() + dz * door.getStepZ() == 0;
            double toll = noise.hash(x + dx, z + dz, 438);
            for (int h = -3; h <= 0; h++) p.put(dx, h, dz, h == 0 && !wall && toll < 0.3 + 0.3 * decay.green() ? decay.moss() > 0.3 ? Blocks.MOSS_BLOCK.defaultBlockState() : Blocks.GRAVEL.defaultBlockState() : CONCRETE);
            double hit = Math.cos(Math.atan2(dz, dx) - fell);
            int up = wall ? 4 - (hit > 0.6 ? 1 + (int) (3 * toll) : 0) : 0;
            for (int h = 1; h <= 4; h++) {
                boolean stone = wall && h <= up && !(way && h < 4) && !(side && (h == 2 || h == 3));
                double one = noise.hash(x + dx * 17L + h, z + dz, 439);
                p.put(dx, h, dz, stone ? one < 0.2 ? CRACKED : one < 0.45 ? WORN : CONCRETE : AIR);
            }
            boolean roof = d > 1 && (wall ? up == 4 : hit < 1 - 2 * open || toll < 0.12);
            if (roof) p.put(dx, 5, dz, toll < 0.25 ? WORN : CONCRETE);
        }
    }

    private void mast(Pile p) {
        BlockState segment = radio("rusted_antenna_mast", named("lightning_rod"));
        int foot = SET + 1, end = high;
        while (end > foot + 6 && broken(0, end, 0)) end--;
        java.util.Set<Integer> gone = new java.util.HashSet<>();
        int lost = EarthMasts.least("lost") + p.r.nextInt(EarthMasts.most("lost") - EarthMasts.least("lost") + 1);
        // Above the legs the mast stands on itself.
        int held = Math.min(end - 1, frame);
        for (int n = 0; n < lost; n++) gone.add(foot + 5 + p.r.nextInt(Math.max(1, held - foot - 6)));
        for (int h = foot; h <= end; h++) {
            if (gone.contains(h)) { if (p.get(0, h, 0) != null) p.put(0, h, 0, AIR); continue; }
            BlockState s = segment;
            for (var property : s.getProperties()) if (property.getName().equals("tip")) s = s.setValue((BooleanProperty) property, h == end || gone.contains(h + 1));
            p.put(0, h, 0, s);
        }
    }

    /** The set, and what is left of the line that turned it. */
    private void drive(Pile p) {
        p.put(0, 1, 0, CONCRETE);
        BlockState set = radio("transmitter", Blocks.BLAST_FURNACE.defaultBlockState()).setValue(BlockStateProperties.HORIZONTAL_FACING, door);
        for (var property : set.getProperties()) if (property.getName().equals("tubes")) set = set.setValue((BooleanProperty) property, false);
        p.put(0, SET, 0, set);
        int bx = -door.getStepX(), bz = -door.getStepZ(), out = HUT + 3 + p.r.nextInt(2), lost = 1 + p.r.nextInt(out - 1);
        String along = door.getAxis().getName();
        for (int n = 1; n <= out + 1; n++) {
            boolean wall = n == HUT;
            if (n == out - 1 || n == out + 1) for (int h = -7; h < SET; h++) p.put(bx * n, h, bz * n, h == 1 && n > out ? WORN : CONCRETE);
            // The flywheel ran in a pit.
            if (n == lost && !wall) { p.put(bx * n, SET, bz * n, AIR); continue; }
            p.put(bx * n, SET, bz * n, Works.part(wall ? "andesite_encased_shaft" : n == out ? "flywheel" : "shaft", BARS, "axis", along));
        }
        int side = p.r.nextBoolean() ? 1 : -1;
        CompoundTag tag = new CompoundTag();
        tag.putString("LootTable", "elysium_radio:chests/tower"); tag.putLong("LootTableSeed", seed);
        p.put(bz * 2 * side + bx, 1, bx * 2 * side + bz, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP), tag);
    }

    /** Pieces of the head where they came down, as place and whether thick: in one line away from the foot. */
    private List<int[]> fallen() {
        List<int[]> all = new ArrayList<>();
        if (cut > high) return all;
        RandomSource r = RandomSource.create(seed ^ 0x46454C4CL);
        double a = turn + Math.PI / legs + 2 * Math.PI * r.nextInt(legs) + (r.nextDouble() - 0.5) * 0.5;
        // Not over the flywheel or the door.
        double door = Math.atan2(this.door.getStepZ(), this.door.getStepX());
        if (Math.abs(Math.sin(a - door)) < 0.6) a = door + (r.nextBoolean() ? 1 : -1) * (Math.PI / 2 + (r.nextDouble() - 0.5) * 0.7);
        for (double d = foot + 3; d < WIDE - 7; ) {
            double len = Math.min(5 + r.nextInt(6), WIDE - 3 - d), lean = a + (r.nextDouble() - 0.5) * 0.5, w = 1.5;
            double sx = d * Math.cos(a), sz = d * Math.sin(a);
            List<int[]> piece = new ArrayList<>();
            for (int n = 0; n <= len; n++) for (int side = -1; side <= 1; side++) {
                if (side == 0 && n % 3 != 0) continue;
                double px = sx + n * Math.cos(lean) - side * w * Math.sin(lean), pz = sz + n * Math.sin(lean) + side * w * Math.cos(lean);
                piece.add(new int[]{(int) Math.round(px), 0, (int) Math.round(pz), side == 0 ? 0 : 1});
            }
            for (int[] c : piece) {
                // Sunk in to half its height, and following the ground it broke on.
                int ground = surface.applyAsInt(x + c[0], z + c[2]) - base;
                all.add(new int[]{c[0], ground, c[2], c[3]});
                if (noise.hash(x + c[0], z + c[2], 440) < 0.55) all.add(new int[]{c[0], ground + 1, c[2], c[3]});
            }
            d += len + 2 + r.nextInt(3);
        }
        return all;
    }

    /** Takes away whatever does not hang together with the ground. */
    private void settle(Pile p) {
        LongOpenHashSet held = new LongOpenHashSet();
        LongArrayFIFOQueue next = new LongArrayFIFOQueue();
        for (var e : p.at.long2ObjectEntrySet()) {
            int dx = BlockPos.getX(e.getLongKey()), h = BlockPos.getY(e.getLongKey()), dz = BlockPos.getZ(e.getLongKey());
            // Beyond the levelled foot only the fallen pieces lie, on the ground.
            if (!e.getValue().state.isAir() && (h <= 0 || Math.hypot(dx, dz) > foot + 2.5 && h < 8) && held.add(e.getLongKey())) next.enqueue(e.getLongKey());
        }
        while (!next.isEmpty()) {
            long at = next.dequeueLong();
            for (int[] w : WAYS) {
                long to = BlockPos.offset(at, w[0], w[1], w[2]);
                Thing t = p.at.get(to);
                if (t != null && !t.state.isAir() && held.add(to)) next.enqueue(to);
            }
        }
        p.at.long2ObjectEntrySet().removeIf(e -> !e.getValue().state.isAir() && !held.contains(e.getLongKey()));
        gaps.clear();
        int top = 0;
        for (int h = SET + 1; h <= high; h++) if (p.get(0, h, 0) != null && p.get(0, h, 0).is(radio("rusted_antenna_mast", AIR).getBlock())) top = h;
        for (int h = SET + 1; h < top; h++) if (p.get(0, h, 0) == null) gaps.add(new BlockPos(x, base + h, z));
    }

    /** Bars reach for what stands beside them. */
    private void join(Pile p) {
        for (var e : p.at.long2ObjectEntrySet()) {
            Thing t = e.getValue();
            if (!t.state.is(BARS.getBlock()) && !t.state.is(RUSTED_BARS.getBlock())) continue;
            BlockState s = t.state;
            for (int n = 0; n < 4; n++) {
                Thing o = p.at.get(BlockPos.offset(e.getLongKey(), WAYS[n][0], 0, WAYS[n][2]));
                s = s.setValue(SIDES[n], o != null && (o.state.canOcclude() || o.state.is(BARS.getBlock()) || o.state.is(RUSTED_BARS.getBlock())));
            }
            e.setValue(new Thing(t.x, t.y, t.z, s, null));
        }
    }

    // Into the world -----------------------------------------------------------------------------

    BlockPos works() { return new BlockPos(x, base + SET, z); }
    List<BlockPos> gaps() { blocks(); return List.copyOf(gaps); }
    int roof(int px, int pz) { blocks(); return roofs.get(BlockPos.asLong(px, 0, pz)); }
    int top() { return base + high + 2; }
    /** Every block, for checks and pictures. */
    void each(java.util.function.BiConsumer<BlockPos, BlockState> to) { for (List<Thing> cube : blocks().values()) for (Thing t : cube) to.accept(new BlockPos(t.x, t.y, t.z), t.state); }

    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities) {
        for (Thing t : blocks().getOrDefault(BlockPos.asLong(cx, cy, cz), List.of())) {
            section.setBlockState(t.x & 15, t.y & 15, t.z & 15, t.state, false);
            if (!t.state.hasBlockEntity()) continue;
            CompoundTag tag = t.tag == null ? new CompoundTag() : t.tag.copy();
            tag.putString("id", Workshop.entity(t.state));
            tag.putInt("x", t.x); tag.putInt("y", t.y); tag.putInt("z", t.z);
            blockEntities.add(tag);
        }
    }

    /** Lattice is mostly air, so little of it is enough to show; bars are drawn as the steel they are of. */
    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) {
        int v = 1 << level, need = Math.max(1, v * v * v / 64);
        Map<Integer, int[]> full = new HashMap<>();
        Map<Integer, BlockState> seen = new HashMap<>();
        for (List<Thing> cube : blocks().values()) for (Thing t : cube) {
            int vx = Math.floorDiv(t.x - x0, v), vy = Math.floorDiv(t.y - y0, v), vz = Math.floorDiv(t.z - z0, v);
            if (vx < 0 || vz < 0 || vy < 0 || vx > 15 || vz > 15 || vy >= height || t.y <= base || t.state.isAir()) continue;
            int key = (vy * 16 + vz) * 16 + vx;
            full.computeIfAbsent(key, k -> new int[1])[0]++;
            seen.merge(key, t.state.canOcclude() ? t.state : rust > 0.5 ? RUST[0] : STEEL[0], (a, b) -> a);
        }
        full.forEach((key, n) -> { if (n[0] >= need) out.set(key & 15, key >> 8, key >> 4 & 15, seen.get(key)); });
    }
}
