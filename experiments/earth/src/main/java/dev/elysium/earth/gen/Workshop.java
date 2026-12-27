package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A workshop of the kingdoms after the old world: a stone hall, mostly roofless, round one of Create's machines that
 * seized in the middle of its work. What went in lies on one side of it and what came out on the other, so that the place
 * tells what the machine is for without a word. A water wheel in a dry race or the stumps of a windmill's arms once drove
 * it; the line of shafts from there has pieces missing. Whoever mends the line and turns it has a working machine: the
 * press finishes the stroke it stopped in.
 *
 * <p>The seed draws the hall's size and stone (by climate), its bays, windows and doors, the drive, which way it all
 * faces, where the walls came down, which trusses still span it, what was being made, and what has grown in since.
 *
 * <p>Inside, places are given as (u, h, v): along the hall, up from its floor and across it.
 */
final class Workshop {
    /** Blocks from the middle that anything built can reach; and how far the levelled ground takes to meet the land. */
    static final int WIDE = 34, SKIRT = 14;

    enum Machine { MECHANICAL_PRESS, MECHANICAL_MIXER, MILLSTONE, CRUSHING_WHEEL, MECHANICAL_SAW, ENCASED_FAN, DEPLOYER, SPOUT;
        String id() { return name().toLowerCase(java.util.Locale.ROOT); } }
    /** What was being made: see data/workshops.json. */
    record Trade(List<String> in, List<String> out, String held, boolean heated) {}
    enum Drive { WATER, WIND }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState(), MOSS = Blocks.MOSS_BLOCK.defaultBlockState();

    final int x, z, base;
    final Machine machine;
    final Trade trade;
    final Drive drive;
    private final long seed;
    private final Noise noise;
    private final Decay decay;
    private final GateHall.Stone stone;
    private final String wood;
    /** Quarter turns, and whether the hall is mirrored across its length. */
    private final int turn;
    private final boolean mirror;
    private final int length, width, wall, bay;
    /** The machine's place along and across, where the drive comes in, and the middle of the hall across. */
    private final int m, row, entry, middle;
    /** How high a windmill's axle turns. */
    private final int axle;
    /** Where the walls gave way: along, across, and how far about. */
    private final double[] fallen;
    /** What stands in the yard along the side away from a water wheel, in pieces of Create's: a siding, a tank, a store or nothing. */
    private enum Yard { SIDING, TANK, STORE, NONE }
    private final Yard yard;
    private volatile Map<Long, List<Thing>> cubes;
    private Long2IntOpenHashMap roofs;
    private int highest;

    record Thing(int x, int y, int z, BlockState state, CompoundTag tag) {}

    /** @param facing which way the hall's door looks, in quarter turns */
    Workshop(int x, int z, int base, int facing, Machine machine, Trade trade, long seed, Noise noise, Decay decay) {
        this.x = x; this.z = z; this.base = base; this.seed = seed; this.noise = noise; this.decay = decay; this.machine = machine; this.trade = trade;
        RandomSource r = RandomSource.create(seed);
        turn = facing & 3;
        mirror = r.nextBoolean();
        GateHall.Stone[] of = GateHall.stones(decay);
        stone = of[r.nextInt(of.length)];
        String beam = BuiltInRegistries.BLOCK.getKey(stone.beam().getBlock()).getPath();
        wood = beam.replace("stripped_", "").replace("_log", "");
        bay = 4 + r.nextInt(2);
        length = bay * (bay == 4 ? 4 + r.nextInt(3) : 3 + r.nextInt(3)) + 1;
        width = 11 + 2 * r.nextInt(3);
        wall = 6 + r.nextInt(3);
        middle = width / 2;
        // Wind where little holds it back, water where there was some.
        drive = r.nextDouble() < Math.clamp(0.4 + 0.5 * decay.dust() - 0.25 * decay.green(), 0.15, 0.85) ? Drive.WIND : Drive.WATER;
        m = 8 + r.nextInt(Math.max(1, length - 13));
        row = middle + r.nextInt(3) - 1;
        entry = machine == Machine.MECHANICAL_SAW ? m : m - 5;
        axle = wall + 1 + r.nextInt(3);
        // Away from the machine, at one corner or part way along a side.
        double at = m > length / 2 ? r.nextDouble() * 3 : length - 1 - r.nextDouble() * 3;
        fallen = new double[]{at, r.nextBoolean() ? 0 : width - 1, 4 + 5 * r.nextDouble()};
        double beside = r.nextDouble();
        yard = beside < 0.45 ? Yard.SIDING : beside < 0.62 ? Yard.TANK : beside < 0.75 ? Yard.STORE : Yard.NONE;
    }

    /** Where to stand to see the machine, and the hall from its yard: x z yaw each, for pictures. */
    String views() { return look(m + 4, row + (row > middle ? -3 : 3), m, row) + " " + look(length + 13, -15, length / 2, middle) + " " + look(-15, -15, length / 2, middle) + " " + look(length + 4, width + 12, length / 2, width + 1); }
    private String look(int u, int v, int tu, int tv) {
        return px(u, v) + " " + pz(u, v) + " " + Math.round(Math.toDegrees(Math.atan2(px(u, v) - px(tu, tv), pz(tu, tv) - pz(u, v))));
    }

    String plan() { return machine.id() + " " + trade.in + " > " + trade.out + ", " + length + "x" + width + "x" + wall + " " + drive + " " + yard + " turn " + turn; }

    // Which way it lies --------------------------------------------------------------------------

    private int px(int u, int v) {
        int a = u - length / 2, b = (mirror ? width - 1 - v : v) - middle;
        return x + switch (turn) { case 0 -> a; case 1 -> -b; case 2 -> -a; default -> b; };
    }
    private int pz(int u, int v) {
        int a = u - length / 2, b = (mirror ? width - 1 - v : v) - middle;
        return z + switch (turn) { case 0 -> b; case 1 -> a; case 2 -> -b; default -> -a; };
    }
    private double[] inside(double px, double pz) {
        double dx = px - x, dz = pz - z, a, b;
        switch (turn) { case 0 -> { a = dx; b = dz; } case 1 -> { a = dz; b = -dx; } case 2 -> { a = -dx; b = -dz; } default -> { a = -dz; b = dx; } }
        double v = b + middle;
        return new double[]{a + length / 2, mirror ? width - 1 - v : v};
    }
    /** A direction inside as one in the world: u along the hall, v across it. */
    private Direction way(int du, int dv) {
        int ox = px(0, 0), oz = pz(0, 0), dx = px(du, dv) - ox, dz = pz(du, dv) - oz;
        return dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }
    private static final char U = 'u', V = 'v', H = 'h';
    private Direction.Axis axis(char of) { return of == H ? Direction.Axis.Y : of == U ? way(1, 0).getAxis() : way(0, 1).getAxis(); }

    // Ground -------------------------------------------------------------------------------------

    /** Blocks out from the hall and its yard. */
    private double outside(double px, double pz) {
        double[] at = inside(px, pz);
        double du = Math.max(Math.max(-4 - at[0], at[0] - (length + 3)), 0), dv = Math.max(Math.max(-5 - at[1], at[1] - (width + (yard == Yard.NONE ? 3 : 6))), 0);
        return Math.hypot(du, dv);
    }

    double ground(int px, int pz, double natural) {
        double out = outside(px, pz);
        if (out >= SKIRT) return natural;
        double t = out / SKIRT;
        t = t * t * (3 - 2 * t);
        return base * (1 - t) + natural * t;
    }

    boolean covers(int px, int pz) { return outside(px, pz) < 2; }

    /** The yard: trodden stone before the door, thinning out. Null where the region's own soil stays. */
    BlockState cover(int px, int pz) {
        double[] at = inside(px, pz);
        if (at[0] < 0 || at[0] >= length || at[1] < 0 || at[1] >= width) {
            double far = Math.hypot(Math.max(0, at[0] - length), at[1] - middle);
            return at[0] >= length && far < 11 && noise.even(px, pz, 3, 401) > 0.25 + far / 14 ? GRAVEL : null;
        }
        return null;
    }

    double trees(int px, int pz) { return Math.clamp((outside(px, pz) - 3) / 16, 0, 1); }

    // Pieces -------------------------------------------------------------------------------------

    private static final ConcurrentHashMap<String, BlockState> BLOCKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Block, String> ENTITIES = new ConcurrentHashMap<>();

    static boolean known(String id) { return BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).isPresent(); }
    private static BlockState plain(String id) {
        return BLOCKS.computeIfAbsent(id, k -> BuiltInRegistries.BLOCK.getOptional(Identifier.parse(k)).orElseThrow(() -> new IllegalStateException("no block " + k)).defaultBlockState());
    }
    private static BlockState with(BlockState s, String name, Object value) {
        for (Property<?> p : s.getProperties()) if (p.getName().equals(name)) return set(s, p, value.toString());
        throw new IllegalStateException(s + " has no " + name);
    }
    private static <T extends Comparable<T>> BlockState set(BlockState s, Property<T> p, String value) {
        return s.setValue(p, p.getValue(value).orElseThrow(() -> new IllegalStateException(p + " is never " + value)));
    }
    private static BlockState create(String name) { return plain("create:" + name); }
    private BlockState along(String name, char axis) { return with(create(name), "axis", axis(axis).getName()); }

    /** What kind of thing a block that holds something is saved as. */
    private static String entity(BlockState s) {
        return ENTITIES.computeIfAbsent(s.getBlock(), b -> {
            for (var type : BuiltInRegistries.BLOCK_ENTITY_TYPE) if (type.isValid(s)) return BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString();
            throw new IllegalStateException("nothing is kept in " + s);
        });
    }

    private static CompoundTag item(String id, int count) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id); tag.putInt("count", count);
        return tag;
    }
    private static ListTag list(CompoundTag... of) { ListTag list = new ListTag(); for (CompoundTag t : of) list.add(t); return list; }

    /** An item as it lies on a belt or a depot. */
    private static CompoundTag lying(String id, int count, float at, RandomSource r) {
        CompoundTag tag = new CompoundTag();
        tag.put("Item", item(id, count));
        tag.putFloat("Pos", at); tag.putFloat("PrevPos", at);
        tag.putFloat("Offset", 0); tag.putFloat("PrevOffset", 0);
        tag.putInt("InSegment", 0); tag.putInt("Angle", r.nextInt(360));
        tag.putString("InDirection", "up");
        return tag;
    }

    private final class Pile {
        final Long2ObjectOpenHashMap<Thing> at = new Long2ObjectOpenHashMap<>();
        final RandomSource r = RandomSource.create(seed ^ 0x574F524BL);
        /** Heights are kept from the floor: a packed position ends at 2,047, below much of the Rockies. */
        void put(int u, int h, int v, BlockState state, CompoundTag tag) {
            int px = px(u, v), pz = pz(u, v);
            at.put(BlockPos.asLong(px, h, pz), new Thing(px, base + h, pz, state, tag));
        }
        void put(int u, int h, int v, BlockState state) { put(u, h, v, state, null); }
        BlockState get(int u, int h, int v) { Thing t = at.get(BlockPos.asLong(px(u, v), h, pz(u, v))); return t == null ? null : t.state; }
        boolean empty(int u, int h, int v) { BlockState s = get(u, h, v); return s == null || s.isAir(); }
    }

    Map<Long, List<Thing>> blocks() {
        Map<Long, List<Thing>> known = cubes;
        if (known != null) return known;
        synchronized (this) { return cubes != null ? cubes : (cubes = build()); }
    }

    private Map<Long, List<Thing>> build() {
        Pile pile = new Pile();
        floor(pile);
        walls(pile);
        trusses(pile);
        rubble(pile);
        leftovers(pile);
        if (drive == Drive.WATER) race(pile); else sails(pile);
        yard(pile);
        int[] line = works(pile);
        shafts(pile, line);
        growth(pile);

        Map<Long, List<Thing>> made = new HashMap<>();
        Long2IntOpenHashMap top = new Long2IntOpenHashMap();
        top.defaultReturnValue(Built.NOTHING);
        int high = base;
        for (Thing t : pile.at.values()) {
            made.computeIfAbsent(BlockPos.asLong(t.x >> 4, t.y >> 4, t.z >> 4), k -> new ArrayList<>()).add(t);
            high = Math.max(high, t.y);
            if (t.state.propagatesSkylightDown() && t.state.getLightDampening() == 0) continue;
            long col = BlockPos.asLong(t.x, 0, t.z);
            if (t.y > top.get(col)) top.put(col, t.y);
        }
        roofs = top;
        highest = high;
        return made;
    }

    // The hall -----------------------------------------------------------------------------------

    private BlockState masonry(int u, int h, int v) {
        double streak = noise.hash(px(u, v), pz(u, v), 410), one = noise.hash(px(u, v) * 31L + h, pz(u, v), 411);
        if (h <= 1 + (int) (3 * streak * decay.moss()) && one < 0.7) return one < 0.35 ? stone.worn() : stone.rubble();
        return one < 0.13 ? stone.worn() : one < 0.2 ? stone.rubble() : stone.wall()[(int) (one * 97) % stone.wall().length];
    }

    /** How much of the height still stands at a place, 0 to 1 and over. */
    private double stands(int u, int v) {
        double d = Math.hypot(u - fallen[0], v - fallen[1]) / fallen[2];
        return Math.clamp(d * d * 0.9, 0, 1) * 1.12 - 0.3 * noise.even(px(u, v), pz(u, v), 5, 412) + Math.clamp(-decay.toll(), -0.1, 0.12);
    }

    private void floor(Pile p) {
        for (int v = 1; v < width - 1; v++) for (int u = 1; u < length - 1; u++) {
            double lost = noise.even(px(u, v), pz(u, v), 5, 413), about = Math.hypot(u - m, v - row);
            // Paving holds round the machine; elsewhere the land comes through.
            if (about > 4 && lost < 0.18 + 0.3 * decay.green()) continue;
            double one = noise.hash(px(u, v), pz(u, v), 414);
            p.put(u, 0, v, lost < 0.45 && one < decay.moss() * 0.7 ? MOSS : one < 0.1 ? GRAVEL : one < 0.35 ? stone.worn() : one < 0.5 ? stone.rubble() : stone.trim());
            for (int h = 1; h <= 2; h++) p.put(u, h, v, AIR);
        }
        // Nothing stands on empty air where the land falls away under a corner.
        for (int v = -1; v <= width; v++) for (int u = -1; u <= length; u++) if (u <= 0 || v <= 0 || u >= length - 1 || v >= width - 1)
            for (int h = 0; h > -4; h--) if (u >= 0 && v >= 0 && u < length && v < width) p.put(u, h, v, masonry(u, h, v));
    }

    private void walls(Pile p) {
        int doorHalf = 1 + p.r.nextInt(2), doorHigh = 3 + doorHalf, slope = 1;
        int sideDoor = bay * (1 + p.r.nextInt(Math.max(1, (length - 1) / bay - 1))) + bay / 2 + (bay == 4 ? 0 : 1);
        boolean arched = p.r.nextBoolean(), tall = p.r.nextInt(3) > 0;
        for (int v = 0; v < width; v++) for (int u = 0; u < length; u++) {
            boolean end = u == 0 || u == length - 1, side = v == 0 || v == width - 1;
            if (!end && !side) continue;
            int full = side ? wall : wall + slope * (middle - Math.abs(v - middle)) + 1;
            int high = (int) Math.round(full * Math.min(1, stands(u, v) + (end && !side ? 0.12 : 0)));
            for (int h = 1; h <= high; h++) {
                boolean open = false;
                BlockState state = masonry(u, h, v);
                if (u == length - 1) {
                    int off = Math.abs(v - middle);
                    open = off <= doorHalf && h <= doorHigh - (arched ? off / 2 : 0);
                    if (!open && off <= doorHalf + 1 && h <= doorHigh + 1) state = stone.trim();
                    // An eye high in the gable.
                    if (off + Math.abs(h - wall) <= 1 && h > doorHigh + 1) open = true;
                } else if (u == 0) {
                    int off = Math.abs(v - middle);
                    open = drive == Drive.WATER && off <= 1 && h >= 3 && h <= 5 - (off > 0 ? 1 : 0);
                } else {
                    int in = Math.floorMod(u, bay), off = Math.abs(in - bay / 2);
                    boolean window = in != 0 && (bay == 4 ? in == 2 : in == 2 || in == 3);
                    open = window && h >= 3 && h <= (tall ? wall - 2 : 4);
                    if (window && h == 2) state = stone.trim();
                    if (v == width - 1 && u == sideDoor && h <= 2) open = true;
                    // The drive comes through whole wall.
                    if (v == 0 && drive == Drive.WATER && Math.abs(u - entry) <= 1 && h <= 3) open = false;
                }
                if (h == full && side) state = stone.trim();
                if (!open) p.put(u, h, v, state);
            }
            // Buttresses, stepped in at the top.
            if (side && Math.floorMod(u, bay) == 0 && !(v == 0 && drive == Drive.WATER && Math.abs(u - entry) <= 2)) {
                int out = v == 0 ? -1 : width;
                for (int h = -3; h <= Math.min(high - 1, wall - 2); h++) p.put(u, h, out, h == wall - 2 ? stone.trim() : masonry(u, h, out));
            }
        }
    }

    private BlockState log(char axis) { return with(stone.beam(), "axis", axis(axis).getName()); }

    /** Timbers across the hall at every bay: whole, broken off at one wall, or gone; some keep a patch of roof between them. */
    private void trusses(Pile p) {
        BlockState across = log(V), post = log(H), ridge = log(U);
        BlockState stair = plain("minecraft:" + wood + "_stairs"), plank = plain("minecraft:" + wood + "_planks");
        int bays = (length - 1) / bay;
        boolean[] whole = new boolean[bays + 1];
        for (int n = 1; n < bays; n++) {
            int u = n * bay;
            double left = stands(u, 0), right = stands(u, width - 1), fate = p.r.nextDouble();
            boolean a = left > 0.9, b = right > 0.9;
            if (a && b && fate < 0.6) {
                whole[n] = true;
                for (int v = 1; v < width - 1; v++) p.put(u, wall, v, across);
                for (int v = 0; v < width; v++) { int h = wall + 1 + middle - Math.abs(v - middle); p.put(u, h, v, v == middle ? ridge : with(with(stair, "facing", way(0, v < middle ? 1 : -1).getName()), "half", "bottom")); }
                for (int h = wall + 1; h <= wall + middle; h++) p.put(u, h, middle, post);
            } else if (fate < 0.85) {
                int reach = 2 + p.r.nextInt(middle);
                for (int k = 1; k <= reach; k++) { if (a) p.put(u, wall, k, across); else if (b) p.put(u, wall, width - 1 - k, across); }
            }
        }
        double keep = 0.25 + 0.3 * p.r.nextDouble();
        for (int n = 1; n < bays - 1; n++) if (whole[n] && whole[n + 1]) for (int u = n * bay + 1; u < (n + 1) * bay; u++) {
            p.put(u, wall + 1 + middle, middle, ridge);
            for (int v = 0; v < width; v++) {
                if (v == middle || noise.even(px(u, v), pz(u, v), 4, 415) > keep) continue;
                int h = wall + 1 + middle - Math.abs(v - middle);
                p.put(u, h, v, noise.hash(px(u, v), pz(u, v), 416) < 0.12 ? plank : with(with(stair, "facing", way(0, v < middle ? 1 : -1).getName()), "half", "bottom"));
            }
        }
    }

    /** What came down lies where it fell, inside and out, and never on the machine. */
    private void rubble(Pile p) {
        double reach = fallen[2] * 0.95;
        for (int v = -4; v < width + 4; v++) for (int u = -4; u < length + 4; u++) {
            double d = Math.hypot(u - fallen[0], v - fallen[1]) / reach;
            if (d >= 1 || u > m - 6 && u < m + 5 && v > 0 && v < width - 1) continue;
            int high = (int) Math.round(2.6 * (1 - d) * (0.4 + noise.even(px(u, v), pz(u, v), 3, 417)));
            for (int h = 1; h <= high; h++) if (p.empty(u, h, v)) {
                double one = noise.hash(px(u, v) * 17L + h, pz(u, v), 418);
                p.put(u, h, v, one < 0.45 ? stone.rubble() : one < 0.75 ? stone.worn() : one < 0.85 ? log(p.r.nextBoolean() ? U : V) : stone.wall()[0]);
            }
        }
    }

    /** What people left about: stores by the way in, a bench, a stool. */
    private void leftovers(Pile p) {
        BlockState stair = plain("minecraft:" + wood + "_stairs"), slab = plain("minecraft:" + wood + "_slab"), fence = plain("minecraft:" + wood + "_fence");
        BlockState[] bench = {Blocks.CRAFTING_TABLE.defaultBlockState(), Blocks.STONECUTTER.defaultBlockState(), Blocks.CAULDRON.defaultBlockState(), Blocks.COMPOSTER.defaultBlockState(), with(slab, "type", "top"), with(slab, "type", "top"), fence, stair};
        int far = row > middle ? 1 : width - 2;
        for (int n = 3 + p.r.nextInt(5), u = 2 + p.r.nextInt(3); n > 0 && u < length - 2; n--, u += 1 + p.r.nextInt(4)) {
            if (stands(u, far) < 0.6 || !p.empty(u, 1, far) || Math.abs(u - entry) < 2) continue;
            if (p.r.nextInt(3) == 0) {
                BlockState barrel = with(Blocks.BARREL.defaultBlockState(), "facing", p.r.nextInt(3) == 0 ? way(0, far == 1 ? 1 : -1).getName() : "up");
                CompoundTag tag = new CompoundTag();
                // A little of what the machine was fed, in one barrel in two.
                if (p.r.nextBoolean()) {
                    CompoundTag some = item(trade.in.get(p.r.nextInt(trade.in.size())), 1 + p.r.nextInt(4));
                    some.putByte("Slot", (byte) p.r.nextInt(27));
                    tag.put("Items", list(some));
                }
                p.put(u, 1, far, barrel, tag);
            } else p.put(u, 1, far, bench[p.r.nextInt(bench.length)]);
        }
    }

    // What drove it ------------------------------------------------------------------------------

    /** A great wheel in a race that has run dry, and what is left of the flume that fed it. */
    private void race(Pile p) {
        int from = entry - 4 - p.r.nextInt(4), to = entry + 5 + p.r.nextInt(5);
        for (int u = from; u <= to; u++) for (int v = -3; v <= -1; v++) for (int h = -3; h <= 0; h++) {
            boolean bed = v == -2 && h > -2;
            if (!bed) { if (h > -3 || v == -2) p.put(u, h, v, masonry(u, h, v)); }
            else p.put(u, h, v, h == -1 && noise.hash(px(u, v), pz(u, v), 420) < 0.3 ? GRAVEL : AIR);
        }
        p.put(entry, 1, -2, with(along("large_water_wheel", V), "extension", false));
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            // The pieces round the hub each point back to the one before, corners the way Create itself lays them.
            Direction side = d[1] != 0 ? (d[1] > 0 ? Direction.UP : Direction.DOWN) : way(d[0], 0);
            p.put(entry + d[0], 1 + d[1], -2, with(create("water_wheel_structure"), "facing", side.getOpposite().getName()));
            Direction next = side.getClockWise(axis(V));
            int nu = next == way(1, 0) ? 1 : next == way(-1, 0) ? -1 : 0;
            p.put(entry + d[0] + nu, 1 + d[1] + next.getStepY(), -2, with(create("water_wheel_structure"), "facing", next.getOpposite().getName()));
        }
        BlockState post = log(H), plank = with(plain("minecraft:" + wood + "_slab"), "type", "bottom"), rail = plain("minecraft:" + wood + "_trapdoor");
        for (int u = entry + 2, end = to + 3; u <= end; u++) {
            if (p.r.nextInt(6) == 0 && u > entry + 4) { u += p.r.nextInt(3); continue; }
            p.put(u, 4, -2, plank);
            for (int side : new int[]{-3, -1}) if (p.r.nextInt(4) > 0) p.put(u, 4, side, with(with(rail, "open", true), "facing", way(0, side == -3 ? -1 : 1).getName()));
            if ((u - entry) % 4 == 3) for (int h = 1; h <= 3; h++) p.put(u, h, -3, post);
        }
    }

    /** The stumps of a windmill's arms on the gable, rags of cloth still on them. */
    private void sails(Pile p) {
        p.put(-1, axle, middle, with(create("windmill_bearing"), "facing", way(-1, 0).getName()));
        // Whatever fell, the wall behind the axle still bears it.
        for (int h = 1; h <= axle; h++) for (int v = middle - 1; v <= middle + 1; v++) if (p.empty(0, h, v)) p.put(0, h, v, masonry(0, h, v));
        int reach = Math.min(axle - 1, 6 + p.r.nextInt(4));
        BlockState hub = log(U), frame = with(create("sail_frame"), "facing", way(-1, 0).getName());
        String[] cloths = {"white_sail", "light_gray_sail", "brown_sail"};
        BlockState cloth = with(create(cloths[p.r.nextInt(cloths.length)]), "facing", way(-1, 0).getName());
        p.put(-2, axle, middle, hub);
        for (int arm = 0; arm < 4; arm++) {
            int du = arm == 0 ? 1 : arm == 1 ? -1 : 0, dh = arm == 2 ? 1 : arm == 3 ? -1 : 0;
            int whole = p.r.nextInt(4) == 0 ? reach : 1 + p.r.nextInt(reach);
            for (int k = 1; k <= whole; k++) {
                p.put(-2, axle + dh * k, middle + du * k, log(du != 0 ? V : H));
                // Cloth to one side of each arm, always the same way round.
                for (int w = 1; w <= 2; w++) if (k > 1 && p.r.nextDouble() < (w == 1 ? 0.75 : 0.45))
                    p.put(-2, axle + dh * k + du * w, middle + du * k - dh * w, p.r.nextDouble() < 0.4 ? cloth : frame);
            }
        }
    }

    // The yard -----------------------------------------------------------------------------------

    private void yard(Pile p) {
        int lane = width + 3;
        switch (yard) {
            case SIDING -> siding(p, lane);
            case TANK -> {
                int side = 2, high = 2 + p.r.nextInt(3), from = 2 + p.r.nextInt(length - 6);
                for (int u = from - 1; u <= from + side; u++) for (int v = lane - 1; v <= lane + side; v++) if (noise.hash(px(u, v), pz(u, v), 430) < 0.85) p.put(u, 0, v, masonry(u, 0, v));
                tank(p, from, 1, lane, side, high);
            }
            case STORE -> store(p, 2 + p.r.nextInt(length - 8), 1, lane, 2, 3 + p.r.nextInt(3));
            case NONE -> {}
        }
    }

    /** A length of track with pieces gone, and sometimes the truck that was being loaded when the work stopped. */
    private void siding(Pile p, int lane) {
        int from = -3 + p.r.nextInt(4), to = length + 2 - p.r.nextInt(4), long_ = 5 + p.r.nextInt(3), truck = from + 1 + p.r.nextInt(Math.max(1, to - from - long_ - 1));
        boolean stands = p.r.nextInt(10) < 7;
        for (int u = truck - 1; u <= truck + long_; u++) for (int v = lane - 1; v <= lane + 1; v++) stands &= p.empty(u, 1, v);
        BlockState rail = with(create("track"), "shape", way(1, 0).getAxis() == Direction.Axis.X ? "xo" : "zo");
        int gone = 0;
        for (int u = from; u <= to; u++) {
            for (int v = lane - 1; v <= lane + 1; v++) if (noise.hash(px(u, v), pz(u, v), 431) < (v == lane ? 0.9 : 0.55)) p.put(u, 0, v, GRAVEL);
            boolean under = stands && u >= truck && u < truck + long_;
            if (gone == 0 && p.r.nextInt(7) == 0) gone = 1 + p.r.nextInt(3);
            if (gone > 0 && !under) { gone--; continue; }
            if (p.empty(u, 1, lane)) p.put(u, 1, lane, rail);
        }
        if (!stands) return;
        BlockState bogey = with(create("small_bogey"), "axis", way(1, 0).getAxis().getName()), casing = create("andesite_casing"), planks = plain("minecraft:" + wood + "_planks");
        p.put(truck + 1, 2, lane, bogey);
        p.put(truck + long_ - 2, 2, lane, bogey);
        for (int u = truck; u < truck + long_; u++) for (int v = lane - 1; v <= lane + 1; v++) {
            boolean frame = v == lane || u == truck || u == truck + long_ - 1;
            if (frame || p.r.nextInt(5) > 0) p.put(u, 3, v, frame ? casing : planks);
        }
        int load = p.r.nextInt(4), at = truck + 1 + p.r.nextInt(long_ - 4), side = lane - p.r.nextInt(2);
        if (load == 0) tank(p, at, 4, side, 2, 2);
        else if (load == 1) store(p, at, 4, side, 2, 3);
        else for (int u = truck; u < truck + long_; u++) for (int v = lane - 1; v <= lane + 1; v++)
            // Loose stone or timber, most of it gone since.
            if (p.get(u, 3, v) != null && p.r.nextInt(5) < 2) p.put(u, 4, v, load == 2 ? stone.rubble() : log(U));
    }

    /** A square tank, which joins up by itself once the game runs. */
    private void tank(Pile p, int u0, int h0, int v0, int side, int high) {
        for (int u = u0; u < u0 + side; u++) for (int v = v0; v < v0 + side; v++) for (int h = 0; h < high; h++) {
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("Uninitialized", true); tag.putBoolean("Window", false);
            p.put(u, h0 + h, v, with(with(with(create("fluid_tank"), "bottom", h == 0), "top", h == high - 1), "shape", "plain"), tag);
        }
    }

    /** A vault lying along the hall. It joins up as a tank does. */
    private void store(Pile p, int u0, int h0, int v0, int side, int length) {
        for (int u = u0; u < u0 + length; u++) for (int v = v0; v < v0 + side; v++) for (int h = 0; h < side; h++) {
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("Uninitialized", true);
            p.put(u, h0 + h, v, along("item_vault", U), tag);
        }
    }

    // The works ----------------------------------------------------------------------------------

    private void depot(Pile p, int u, String id, int count) {
        CompoundTag tag = new CompoundTag();
        if (id != null) tag.put("HeldItem", lying(id, count, 0.5F, p.r));
        p.put(u, 1, row, create("depot"), tag);
    }

    /** A belt along the row through the machine's place, with what lay on it: raw before the middle, made after it. */
    private void belt(Pile p, int from, int to, String under) {
        int n = to - from + 1;
        BlockPos first = new BlockPos(px(from, row), base + 1, pz(from, row));
        ListTag items = new ListTag();
        // Create keeps them from the front of the belt to its back.
        for (int k = n - 1; k >= 0; k--) {
            int u = from + k;
            float at = k + 0.5F + (u == m ? 0 : 0.3F * (p.r.nextFloat() - 0.5F));
            String id = u == m ? under : u < m ? trade.in.get(Math.floorMod(k, trade.in.size())) : trade.out.getFirst();
            if (id != null && (u == m || p.r.nextInt(5) < 3 || u == m + 1)) items.add(lying(id, 1, at, p.r));
        }
        for (int k = 0; k < n; k++) {
            CompoundTag tag = new CompoundTag();
            tag.put("Controller", new IntArrayTag(new int[]{first.getX(), first.getY(), first.getZ()}));
            tag.putBoolean("IsController", k == 0);
            tag.putInt("Length", n); tag.putInt("Index", k);
            if (k == 0) { CompoundTag all = new CompoundTag(); all.put("Items", items); all.putBoolean("PositiveOrder", true); tag.put("Inventory", all); }
            BlockState s = with(with(with(create("belt"), "facing", way(1, 0).getName()), "slope", "horizontal"), "part", k == 0 ? "start" : k == n - 1 ? "end" : "middle");
            p.put(from + k, 1, row, s, tag);
        }
    }

    /** Feeds the machine from one side and empties it at the other: on a belt, or from table to table. */
    private void feed(Pile p, String under, boolean beltAllowed) {
        if (beltAllowed && p.r.nextInt(3) > 0) { belt(p, m - 3 + p.r.nextInt(2), m + 3 + p.r.nextInt(2), under); return; }
        depot(p, m, under, 1);
        tables(p, 2);
    }
    private void tables(Pile p, int off) {
        for (int k = 0; k < Math.min(2, trade.in.stream().distinct().count()); k++) depot(p, m - off - k, trade.in.stream().distinct().toList().get(k), 1 + p.r.nextInt(3));
        depot(p, m + off, trade.out.getFirst(), 1 + p.r.nextInt(2));
        if (p.r.nextBoolean()) depot(p, m + off + 1, null, 0);
    }

    /** A frame of timber that carried a machine hung over the row. */
    private void gantry(Pile p, int near, int off, int high) {
        for (int h = 1; h <= high; h++) for (int v : new int[]{row - near, row + off}) if (p.empty(m, h, v)) p.put(m, h, v, log(H));
        for (int v = row - near; v <= row + off; v++) if (p.empty(m, high, v)) p.put(m, high, v, log(V));
    }

    private boolean first() { return axis(U) == Direction.Axis.X; }

    /** Sets up the machine at work. Returns the line of shafts it needs: its height, how far across, and where it ends. */
    private int[] works(Pile p) {
        // Room to stand and see.
        for (int u = m - 5; u <= m + 5; u++) for (int v = Math.max(1, row - 3); v <= Math.min(width - 2, row + 3); v++) for (int h = 1; h <= 4; h++) if (u > 0 && u < length - 1) p.put(u, h, v, AIR);
        switch (machine) {
            case MECHANICAL_PRESS -> {
                feed(p, trade.in.getFirst(), true);
                CompoundTag tag = new CompoundTag();
                // Stopped just short of the bottom of its stroke; turned again, it goes on from there.
                tag.putBoolean("Running", true); tag.putInt("Mode", 1); tag.putInt("Ticks", 96 + p.r.nextInt(20));
                p.put(m, 3, row, with(create("mechanical_press"), "facing", way(1, 0).getName()), tag);
                gantry(p, 2, 2, 4);
                return new int[]{3, row, m - 1};
            }
            case DEPLOYER -> {
                feed(p, trade.in.getFirst(), false);
                CompoundTag tag = new CompoundTag(), hand = item(trade.held, 1), all = new CompoundTag();
                hand.putByte("Slot", (byte) 0);
                all.put("Inventory", list(hand));
                tag.put("Inventory", all); tag.put("HeldItem", item(trade.held, 1));
                tag.putString("State", "expanding"); tag.putString("Mode", "use"); tag.putInt("Timer", 200 + p.r.nextInt(500));
                p.put(m, 3, row, with(with(create("deployer"), "facing", "down"), "axis_along_first", first()), tag);
                gantry(p, 2, 2, 4);
                return new int[]{3, row, m - 1};
            }
            case MECHANICAL_MIXER -> {
                CompoundTag tag = new CompoundTag(), all = new CompoundTag();
                ListTag in = new ListTag();
                Map<String, Integer> what = new java.util.TreeMap<>();
                for (String one : trade.in) what.merge(one, 1, Integer::sum);
                what.forEach((id, n) -> in.add(item(id, n)));
                all.put("Input", in); tag.put("Inventory", all);
                p.put(m, 1, row, with(create("basin"), "facing", way(1, 0).getName()), tag);
                if (trade.heated) p.put(m, 0, row, create("blaze_burner"));
                p.put(m, 3, row, create("mechanical_mixer"));
                tables(p, 2);
                p.put(m, 3, row - 1, along("cogwheel", H));
                gantry(p, 2, 2, 5);
                return new int[]{4, row - 1, m};
            }
            case MILLSTONE -> {
                CompoundTag tag = new CompoundTag();
                tag.put("Inventory", list(item(trade.in.getFirst(), 1 + p.r.nextInt(3)), item(trade.out.getFirst(), 1 + p.r.nextInt(3))));
                p.put(m, 1, row, create("millstone"), tag);
                tables(p, 2);
                p.put(m, 1, row - 1, along("cogwheel", H));
                for (int h = 2; h <= 3; h++) p.put(m, h, row - 1, along("shaft", H));
                return new int[]{4, row - 1, m};
            }
            case CRUSHING_WHEEL -> {
                for (int side : new int[]{-1, 1}) {
                    p.put(m + side, 3, row, along("crushing_wheel", V));
                    p.put(m + side, 3, row - 1, along("shaft", V));
                    for (int v : new int[]{row - 1, row + 1}) for (int h = 1; h <= 2; h++) p.put(m + side, h, v, create("andesite_casing"));
                }
                depot(p, m, trade.out.getFirst(), 1 + p.r.nextInt(3));
                depot(p, m - 3, trade.in.getFirst(), 1 + p.r.nextInt(3));
                depot(p, m + 3, trade.out.getFirst(), 1 + p.r.nextInt(2));
                // The far wheel takes its turn through a second box, which runs it the other way.
                p.put(m, 3, row - 2, along("shaft", U));
                p.put(m + 1, 3, row - 2, along("gearbox", H));
                return new int[]{3, row - 2, m - 1};
            }
            case MECHANICAL_SAW -> {
                CompoundTag tag = new CompoundTag();
                tag.put("Inventory", list(item(trade.in.getFirst(), 1)));
                tag.putFloat("ProcessingTime", 20); tag.putFloat("RecipeTime", 50);
                p.put(m, 1, row, with(with(with(create("mechanical_saw"), "facing", "up"), "axis_along_first", !first()), "flipped", false), tag);
                tables(p, 1);
                return new int[]{1, row - 1, m};
            }
            case ENCASED_FAN -> {
                // The trough keeps its water: walled at the sides, the fan behind and a table before it.
                p.put(m - 1, 1, row, with(create("encased_fan"), "facing", way(1, 0).getName()));
                p.put(m, 0, row, stone.trim());
                p.put(m, 1, row, Blocks.WATER.defaultBlockState());
                for (int v : new int[]{row - 1, row + 1}) for (int u = m - 1; u <= m; u++) p.put(u, 1, v, stone.trim());
                depot(p, m + 1, trade.in.getFirst(), 1);
                depot(p, m + 2, trade.out.getFirst(), 2 + p.r.nextInt(5));
                p.put(m - 1, 1, row + 2, create("depot"), withItem(trade.in.getFirst(), 1 + p.r.nextInt(3), p.r));
                return new int[]{1, row, m - 2};
            }
            default -> {
                feed(p, trade.in.getFirst(), true);
                p.put(m, 3, row, create("spout"));
                BlockState pipe = create("fluid_pipe");
                for (String d : new String[]{"north", "south", "east", "west", "up", "down"}) pipe = with(pipe, d, false);
                Direction on = way(1, 0), back = way(-1, 0);
                p.put(m, 4, row, with(with(pipe, "down", true), back.getName(), true));
                p.put(m - 1, 4, row, with(create("mechanical_pump"), "facing", on.getName()));
                // The tank stands behind the belt's end, a pipe over its lid.
                for (int h = 1; h <= 3; h++) {
                    CompoundTag tag = new CompoundTag();
                    tag.putBoolean("Uninitialized", true); tag.putBoolean("Window", true);
                    p.put(m - 2, h, row + 1, with(with(with(create("fluid_tank"), "bottom", h == 1), "top", h == 3), "shape", "window"), tag);
                }
                p.put(m - 2, 4, row + 1, with(with(pipe, "down", true), way(0, -1).getName(), true));
                p.put(m - 2, 4, row, with(with(pipe, way(0, 1).getName(), true), on.getName(), true));
                // The honey found its own way out.
                for (int n = 0; n < 3; n++) { int u = m - 3 + p.r.nextInt(3), v = row + 2; if (p.empty(u, 1, v) && p.r.nextBoolean()) p.put(u, 0, v, Blocks.HONEYCOMB_BLOCK.defaultBlockState()); }
                p.put(m - 1, 4, row - 1, along("cogwheel", U));
                return new int[]{4, row - 1, m - 2};
            }
        }
    }

    private static CompoundTag withItem(String id, int count, RandomSource r) { CompoundTag tag = new CompoundTag(); tag.put("HeldItem", lying(id, count, 0.5F, r)); return tag; }

    /** The line of shafts from the drive to the machine, a gearbox at each turn, and then the pieces that are gone. */
    private void shafts(Pile p, int[] line) {
        int lh = line[0], lv = line[1], end = line[2];
        List<int[]> way = new ArrayList<>();
        if (drive == Drive.WATER) { way.add(new int[]{entry, 1, -1}); way.add(new int[]{entry, 1, 1}); way.add(new int[]{entry, lh, 1}); }
        else { way.add(new int[]{0, axle, middle}); way.add(new int[]{entry, axle, middle}); way.add(new int[]{entry, axle, 1}); way.add(new int[]{entry, lh, 1}); }
        way.add(new int[]{entry, lh, lv});
        way.add(new int[]{end, lh, lv});
        // The box over a mixer or a millstone turns the line down.
        if (machine == Machine.MECHANICAL_MIXER || machine == Machine.MILLSTONE) way.add(new int[]{end, lh - 1, lv});
        if (machine == Machine.CRUSHING_WHEEL) way.add(new int[]{end, lh, lv + 1});
        List<int[]> turns = new ArrayList<>();
        for (int[] c : way) {
            if (!turns.isEmpty() && java.util.Arrays.equals(turns.getLast(), c)) continue;
            // Straight on is no turn.
            if (turns.size() > 1 && axisOf(turns.get(turns.size() - 2), turns.getLast()) == axisOf(turns.getLast(), c)) turns.removeLast();
            turns.add(c);
        }
        List<int[]> loose = new ArrayList<>();
        boolean down = machine == Machine.MECHANICAL_MIXER || machine == Machine.MILLSTONE || machine == Machine.CRUSHING_WHEEL;
        for (int n = 0; n + 1 < turns.size(); n++) {
            int[] a = turns.get(n), b = turns.get(n + 1);
            char along = axisOf(a, b);
            int len = Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
            boolean last = n + 2 == turns.size();
            if (last && down) break;
            for (int k = n == 0 ? 0 : 1; k < len + (last ? 1 : 0); k++) {
                int u = a[0] + (b[0] - a[0]) * k / len, h = a[1] + (b[1] - a[1]) * k / len, v = a[2] + (b[2] - a[2]) * k / len;
                boolean through = v == 0 || u == 0 || !p.empty(u, h, v);
                boolean cog = p.get(u, h, v) != null && p.get(u, h, v).is(create("cogwheel").getBlock());
                if (cog) continue;
                p.put(u, h, v, along(through ? "andesite_encased_shaft" : "shaft", along));
                if (!through && v >= 0) loose.add(new int[]{u, h, v});
            }
            if (!last) {
                char next = axisOf(b, turns.get(n + 2));
                char left = along != U && next != U ? U : along != V && next != V ? V : H;
                p.put(b[0], b[1], b[2], along("gearbox", left));
            }
        }
        // At least one piece is always gone, or a stream let back into the race would start it all by itself.
        int gone = 1 + p.r.nextInt(Math.max(1, Math.min(5, loose.size() / 3)));
        int at = p.r.nextInt(loose.size());
        for (int k = 0; k < gone; k++) {
            int[] s = loose.get((at + k) % loose.size());
            p.put(s[0], s[1], s[2], AIR);
            // Some of it still lies below.
            if (s[1] > 1 && p.r.nextInt(3) == 0 && p.empty(s[0], 1, s[2]) && !p.empty(s[0], 0, s[2])) p.put(s[0], 1, s[2], along("shaft", p.r.nextBoolean() ? U : V));
        }
    }
    private static char axisOf(int[] a, int[] b) { return a[0] != b[0] ? U : a[2] != b[2] ? V : H; }

    // What grew since ----------------------------------------------------------------------------

    private void growth(Pile p) {
        double much = Math.clamp(0.1 + 0.6 * Math.max(decay.climbers(), decay.moss() * 0.7) - 0.5 * decay.dust() - 0.4 * decay.cold(), 0, 0.7);
        for (int v = -2; v <= width + 1; v++) for (int u = -2; u <= length + 1; u++) {
            boolean near = Math.abs(u - m) < 5 && Math.abs(v - row) < 3;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int h = 2 + (int) (noise.hash(px(u, v), pz(u, v), 421 + d[0] + 2 * d[1]) * (wall + 2));
                BlockState behind = p.get(u + d[0], h, v + d[1]);
                if (near || behind == null || !behind.canOcclude() || !p.empty(u, h, v) || p.r.nextDouble() > much * 0.8 * Math.clamp(2.4 * noise.even(px(u, v), pz(u, v), 6, 426) - 0.5, 0, 1.4)) continue;
                BlockState vine = Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(way(d[0], d[1])), true);
                for (int k = 0, len = 2 + p.r.nextInt(5); k < len && h - k > 0 && p.empty(u, h - k, v); k++) p.put(u, h - k, v, vine);
            }
            // Sand and leaves gather along the walls.
            if (u < 1 || v < 1 || u > length - 2 || v > width - 2 || near || !p.empty(u, 1, v)) continue;
            double drift = noise.even(px(u, v), pz(u, v), 4, 427) + (u == 1 || v == 1 || u == length - 2 || v == width - 2 ? 0.2 : 0);
            if (decay.dust() > 0.4 && drift > 1.05 - 0.6 * decay.dust()) {
                // Heaped against a wall, elsewhere only over the floor: a lone block of sand looks like a crate.
                boolean wallside = u == 1 || v == 1 || u == length - 2 || v == width - 2;
                p.put(u, 0, v, Blocks.SAND.defaultBlockState());
                if (wallside) p.put(u, 1, v, Blocks.SAND.defaultBlockState());
            }
            else if (p.get(u, 0, v) != null && p.get(u, 0, v).is(Blocks.MOSS_BLOCK) && p.r.nextInt(4) == 0) p.put(u, 1, v, Blocks.MOSS_CARPET.defaultBlockState());
        }
    }

    // Into the world -----------------------------------------------------------------------------

    /** Where the machine stands, for those who look for it, and where to stand to see it. */
    BlockPos works() {
        int u = machine == Machine.CRUSHING_WHEEL ? m + 1 : machine == Machine.ENCASED_FAN ? m - 1 : m;
        return new BlockPos(px(u, row), base + (machine == Machine.MILLSTONE || machine == Machine.MECHANICAL_SAW || machine == Machine.ENCASED_FAN ? 1 : 3), pz(u, row));
    }

    int roof(int px, int pz) { blocks(); return roofs.get(BlockPos.asLong(px, 0, pz)); }
    int top() { blocks(); return highest; }

    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities) {
        for (Thing t : blocks().getOrDefault(BlockPos.asLong(cx, cy, cz), List.of())) {
            section.setBlockState(t.x & 15, t.y & 15, t.z & 15, t.state, false);
            if (!t.state.hasBlockEntity()) continue;
            CompoundTag tag = t.tag == null ? new CompoundTag() : t.tag.copy();
            tag.putString("id", entity(t.state));
            tag.putInt("x", t.x); tag.putInt("y", t.y); tag.putInt("z", t.z);
            blockEntities.add(tag);
        }
    }

    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) {
        int v = 1 << level, need = Math.max(1, v * v * v / 16);
        Map<Integer, int[]> full = new HashMap<>();
        Map<Integer, BlockState> seen = new HashMap<>();
        for (List<Thing> cube : blocks().values()) for (Thing t : cube) {
            int vx = Math.floorDiv(t.x - x0, v), vy = Math.floorDiv(t.y - y0, v), vz = Math.floorDiv(t.z - z0, v);
            if (vx < 0 || vz < 0 || vy < 0 || vx > 15 || vz > 15 || vy >= height || t.y < base || !t.state.canOcclude()) continue;
            int key = (vy * 16 + vz) * 16 + vx;
            full.computeIfAbsent(key, k -> new int[1])[0]++;
            seen.putIfAbsent(key, t.state);
        }
        full.forEach((key, n) -> { if (n[0] >= need) out.set(key & 15, key >> 8, key >> 4 & 15, seen.get(key)); });
    }
}
