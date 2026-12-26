package dev.elysium.earth.gen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * One side of a buried computer, where the people who ran it came and went: rooms on a grid, grown out from a door in
 * the chamber wall like the pieces of a vanilla structure. The seed picks how they branch and what each is. Every wing
 * ends somewhere people needed to go (the tram, the bunks, the pumps, the repair bay, the control room), and a painted
 * line of that place's colour runs along the floor from the core to it. What the rooms say is said only by what was
 * left in them.
 */
final class Wing {
    /** A room's side, the rooms across a wing, and how far out they go. */
    static final int CELL = 24, ACROSS = 3, DEEP = 4;
    /** Blocks between the chamber's radius and the first rooms: its shell lies between. */
    static final int GAP = 4;

    enum Kind {
        // Where a wing leads.
        TRAM("white_terracotta", 11), QUARTERS("yellow_terracotta", 7), PUMPS("light_blue_terracotta", 14), WORKSHOP("orange_terracotta", 11), CONTROL("red_terracotta", 10),
        // What lies on the way.
        STACKS(null, 16), ARCHIVE(null, 10), CANTEEN(null, 7), CHECKPOINT(null, 8), COMMONS(null, 9);

        final String paint;
        final int high;
        Kind(String paint, int high) { this.paint = paint; this.high = high; }
    }

    private static BlockState block(String name) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState(); }
    private static BlockState lit(String name) { return block(name).setValue(BlockStateProperties.LIT, true); }
    private static BlockState top(String slab) { return block(slab).setValue(SlabBlock.TYPE, SlabType.TOP); }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), TILES = block("deepslate_tiles"), CRACKED = block("cracked_deepslate_tiles"),
            BRICKS = block("deepslate_bricks"), PLATE = block("polished_deepslate"), BLACK = block("polished_blackstone"), RUBBLE = block("cobbled_deepslate"),
            TUFF = block("polished_tuff"), SMOOTH = block("smooth_basalt"), STONE = block("smooth_stone"),
            PIPE = block("waxed_oxidized_copper"), CUT = block("waxed_oxidized_cut_copper"), WORN = block("waxed_weathered_cut_copper"), GRATE = block("waxed_oxidized_copper_grate"),
            BARS = block("iron_bars"), CHAIN = block("iron_chain"), GLASS = block("tinted_glass"), PANE = block("glass"), ROD = block("waxed_oxidized_lightning_rod"),
            WATER = Blocks.WATER.defaultBlockState(), WEB = block("cobweb"), DIM = lit("waxed_oxidized_copper_bulb"), LAMP = lit("waxed_weathered_copper_bulb"),
            DEAD = block("waxed_oxidized_copper_bulb"), RAIL = block("rail"), TABLE_LEG = block("spruce_fence"), TABLE = block("spruce_pressure_plate"),
            BOARD = top("dark_oak_slab"), BUNK = block("spruce_slab"), BUNK_HIGH = top("spruce_slab"), BLANKET = block("light_gray_carpet"), PILLOW = block("white_carpet"),
            POT = block("potted_dead_bush"), DEAD_BUSH = block("dead_bush"), CAULDRON = block("cauldron"), ANVIL = block("chipped_anvil"), GRIND = block("grindstone"),
            BENCH = block("crafting_table"), SHELF = block("chiseled_bookshelf"), BEAD = block("pearlescent_froglight"),
            CANDLES = block("candle").setValue(CandleBlock.CANDLES, 3), CANDLE_LIT = block("candle").setValue(CandleBlock.CANDLES, 2).setValue(BlockStateProperties.LIT, true);

    /** One room: its place on the grid, what it is, which sides open, and the side it is entered from (grid directions). */
    private static final class Room {
        boolean stocked;
        final int a, b;
        Kind kind;
        boolean out, back, left, right;
        int from = 0; // 0 back (towards the chamber), 1 left, 2 right
        long key;
        double fallen;
        Room(int a, int b) { this.a = a; this.b = b; }
    }

    final Direction way;
    final Kind goal;
    private final int start;
    private final Room[][] rooms = new Room[DEEP][ACROSS];
    private final Noise noise;
    private final BlockState paint;
    /** Where the chests stand, in the chamber's own coordinates: x, y, z. */
    final List<int[]> chests = new ArrayList<>();

    Wing(Direction way, Kind goal, int radius, long seed, Noise noise) {
        this.way = way;
        this.goal = goal;
        this.start = radius + GAP;
        this.noise = noise;
        this.paint = block(goal.paint);
        RandomSource r = RandomSource.create(seed);
        // The trunk: from the door outwards, stepping sideways now and then, to the goal.
        int a = 0, b = 1, length = 2 + r.nextInt(DEEP - 1);
        List<Room> all = new ArrayList<>();
        Room here = rooms[0][1] = new Room(0, 1);
        all.add(here);
        boolean turned = false;
        while (all.size() < length + 1) {
            int nb = b + (r.nextBoolean() ? 1 : -1);
            if (!turned && r.nextInt(3) == 0 && nb >= 0 && nb < ACROSS && rooms[a][nb] == null) {
                here = join(here, a, b = nb);
                turned = true;
            } else if (a + 1 < DEEP) {
                here = join(here, ++a, b);
                turned = false;
            } else break;
            all.add(here);
        }
        Room end = here;
        end.kind = goal;
        // Side rooms off the trunk.
        int more = 1 + r.nextInt(4);
        for (int tries = 0; tries < 24 && more > 0; tries++) {
            Room from = all.get(r.nextInt(all.size()));
            if (from == end) continue;
            int na = from.a, nb = from.b;
            switch (r.nextInt(3)) { case 0 -> na++; case 1 -> nb--; default -> nb++; }
            if (na >= DEEP || nb < 0 || nb >= ACROSS || rooms[na][nb] != null) continue;
            all.add(join(from, na, nb));
            more--;
        }
        Kind[] ways = {Kind.STACKS, Kind.STACKS, Kind.ARCHIVE, Kind.CANTEEN, Kind.CHECKPOINT, Kind.COMMONS};
        Kind last = null;
        for (Room room : all) {
            if (room.kind == null) {
                Kind k = ways[r.nextInt(ways.length)];
                if (k == last) k = ways[r.nextInt(ways.length)];
                room.kind = last = k;
            }
            room.key = r.nextLong() >>> 20;
            // Further out, more has come down.
            room.fallen = Math.max(0, r.nextDouble() - 0.45) * (0.5 + 0.25 * room.a);
        }
        // Whoever was last here left their things in some rooms and not others.
        for (Room room : all) {
            int want = room.kind == goal ? 2 : r.nextInt(3) == 0 ? 1 : 0;
            for (int i = 0; i < want; i++) {
                room.stocked = true;
                int f = 1, s = (i & 1) == 0 ? -9 : 8;
                chests.add(place(room, f, s, 1));
            }
        }
    }

    private Room join(Room from, int a, int b) {
        Room known = rooms[a][b];
        if (known != null) return known;
        Room room = rooms[a][b] = new Room(a, b);
        if (a > from.a) { from.out = true; room.back = true; room.from = 0; }
        else if (b > from.b) { from.right = true; room.left = true; room.from = 1; }
        else { from.left = true; room.right = true; room.from = 2; }
        return room;
    }

    /** A room's own coordinates (f: on from its entrance, s: to the right of that) to the chamber's. */
    private int[] place(Room room, int f, int s, int y) {
        int du = room.from == 0 ? f : room.from == 1 ? -s : s, dv = room.from == 0 ? s : room.from == 1 ? f : -f;
        int u = start + room.a * CELL + CELL / 2 + du, v = (room.b - 1) * CELL + dv;
        return new int[]{way.getStepX() * u - way.getStepZ() * v, y, way.getStepZ() * u + way.getStepX() * v};
    }

    private Direction forward(Room room) { return room.from == 0 ? way : room.from == 1 ? way.getClockWise() : way.getCounterClockWise(); }

    BlockState paint() { return paint; }

    List<String> rooms() {
        List<String> out = new ArrayList<>();
        for (Room[] row : rooms) for (Room room : row) if (room != null) {
            int[] at = place(room, 0, 0, 1);
            out.add(room.kind + " " + at[0] + " " + at[2] + " " + forward(room).getSerializedName());
        }
        return out;
    }

    /** The furthest out any room of it can be. */
    int length() { return GAP + DEEP * CELL; }

    boolean touches(int x0, int z0, int x1, int z1) {
        int far = start + DEEP * CELL, half = ACROSS * CELL / 2 + 1;
        int ex = way.getStepX() * far, ez = way.getStepZ() * far;
        return x0 <= Math.max(0, ex) + half && x1 >= Math.min(0, ex) - half && z0 <= Math.max(0, ez) + half && z1 >= Math.min(0, ez) - half;
    }

    /** The block at a place in the chamber's coordinates, or null where this wing has nothing. */
    BlockState at(int x, int y, int z) {
        int u = x * way.getStepX() + z * way.getStepZ() - start, v = -x * way.getStepZ() + z * way.getStepX();
        if (u < -GAP || y < -5 || y > 20) return null;
        // The passage through the chamber's shell.
        if (u < 0) return Math.abs(v) <= 3 && y >= 0 && y <= 6 ? y == 0 ? (v == 0 ? paint : PLATE) : Math.abs(v) == 3 || y == 6 ? BLACK : AIR : null;
        int a = u / CELL, b = Math.floorDiv(v + CELL * ACROSS / 2, CELL);
        if (a >= DEEP || b < 0 || b >= ACROSS) return null;
        Room room = rooms[a][b];
        if (room == null) return null;
        int du = u - a * CELL - CELL / 2, dv = v - (b - 1) * CELL;
        int f = room.from == 0 ? du : room.from == 1 ? dv : -dv, s = room.from == 0 ? dv : room.from == 1 ? -du : du;
        boolean open = du == -12 ? room.back || a == 0 && b == 1 : du == 11 ? room.out : dv == -12 ? room.left : dv == 11 && room.right;
        boolean wall = du == -12 || du == 11 || dv == -12 || dv == 11;
        int high = room.kind.high;
        if (y > high + 1) return null;
        int cross = du == -12 || du == 11 ? dv : du;
        boolean corner = (du == -12 || du == 11) && (dv == -12 || dv == 11);
        if (wall && open && !corner && Math.abs(cross) <= 2 && y >= 1 && y <= 5) {
            // A frame, and what is left of its door.
            if (Math.abs(cross) == 2 || y == 5) return y == 5 && cross == 0 ? LAMP : CUT;
            return noise.hash(room.key + (du == -12 ? 1 : du == 11 ? 2 : dv == -12 ? 3 : 4), 0, 201) < 0.25 && y >= 4 ? BARS : AIR;
        }
        int ax = x + 1291 * y;
        if (y == high + 1) return BRICKS;
        if (y <= 0) {
            BlockState sunk = sunken(room, f, s, y);
            if (sunk != null) return sunk;
            if (y < 0) return TILES;
        }
        if (wall) {
            if (y == 0) return PLATE;
            if (y == 3 && noise.hash(ax, z, 202) < 0.9) return paintBand(room, cross);
            if (y == high - 1 && Math.floorMod(cross, 6) == 0) return noise.hash(ax, z, 203) < 0.35 ? DIM : DEAD;
            if (Math.floorMod(cross, 6) == 3) return PLATE;
            return noise.hash(ax, z, 204) < 0.16 ? CRACKED : y < 3 ? TILES : BRICKS;
        }
        if (y == 0) {
            // The painted line from the core: down the middle of each passage, one block left of centre.
            if (line(room, du, dv) && noise.hash(x, z, 205) < 0.93) return paint;
            double q = noise.hash(x, z, 206);
            return q < 0.06 ? CRACKED : q < 0.09 ? GRATE : (Math.floorMod(f, 6) == 0 || Math.floorMod(s, 6) == 0) ? PLATE : TILES;
        }
        // What has come down.
        if (room.fallen > 0) {
            double heap = (noise.at(x, z, 9, 207) - (0.75 - room.fallen)) * 14;
            if (heap > 0 && y <= heap && Math.abs(f) > 2 && Math.abs(s) > 2) return noise.hash(ax, z, 208) < 0.2 ? CRACKED : noise.hash(ax, z, 209) < 0.1 ? PIPE : RUBBLE;
        }
        // Services run along the ceiling of every room: a duct, cables, hangers.
        if (y == high && Math.abs(s - 7) <= 1) return s == 7 && Math.floorMod(f, 5) == 0 ? GRATE : PIPE;
        if (y == high && (s == -7 || s == -5) && noise.hash(ax, z, 210) < 0.92) return BLACK;
        if (y == high && s == 0 && Math.floorMod(f, 8) == 4) return noise.hash(room.key, f, 211) < 0.3 ? LAMP : DEAD;
        if (y > high - 4 && noise.hash(x, z, 212) < 0.006) return CHAIN;
        // A way through to whatever was left behind.
        if (room.stocked && f == 0 && Math.abs(s) <= 9 && y <= 2) return AIR;
        BlockState thing = furnish(room, f, s, y, x, z);
        if (thing != null) return thing;
        if (y == high && noise.hash(x, z, 213) < 0.03) return WEB;
        return AIR;
    }

    private BlockState paintBand(Room room, int cross) { return room.kind.paint != null ? block(room.kind.paint) : Math.floorMod(cross, 12) < 2 ? paint : BLACK; }

    /** Whether the floor line passes here: from the way in to each way out that leads on to the goal, else straight on. */
    private boolean line(Room room, int du, int dv) {
        boolean in = room.from == 0 ? dv == -1 && du <= 0 : room.from == 1 ? du == 1 && dv <= 0 : du == -1 && dv >= 0;
        boolean onward = room.out && dv == -1 && du >= 0 || room.right && du == 1 && dv >= -1 || room.left && du == -1 && dv <= 0;
        return in || onward;
    }

    /** Below the floor: the pumps' pool and the tram's trench. */
    private BlockState sunken(Room room, int f, int s, int y) {
        if (room.kind == Kind.PUMPS && f >= -6 && f <= 9 && Math.abs(s) <= 9 && Math.abs(s) >= 2) {
            if (y == -4) return noise.hash(f + room.key, s, 214) < 0.05 ? LAMP : SMOOTH;
            return y == 0 && (f == -6 || f == 9 || Math.abs(s) == 9 || Math.abs(s) == 2) ? CUT : y == 0 && Math.floorMod(f, 7) == 0 ? GRATE : y < 0 ? WATER : AIR;
        }
        if (room.kind == Kind.TRAM && f >= 1 && f <= 7) {
            if (y == -3) return RUBBLE;
            if (y == -2) return f == 4 || Math.floorMod(s, 3) == 0 ? PLATE : RUBBLE;
            if (y == -1) {
                // The rails run across the room, whichever way it is turned.
                if ((f != 3 && f != 5) || noise.hash(f, s + room.key, 215) >= 0.85) return AIR;
                return RAIL.setValue(BlockStateProperties.RAIL_SHAPE, forward(room).getAxis() == Direction.Axis.X ? RailShape.NORTH_SOUTH : RailShape.EAST_WEST);
            }
            return AIR;
        }
        return null;
    }

    /** A stair seat whose back is towards one side of the room: 1 ahead, -1 behind, 2 right, -2 left. */
    private BlockState seat(Room room, String stairs, int back) {
        Direction ahead = forward(room), d = back == 1 ? ahead : back == -1 ? ahead.getOpposite() : back == 2 ? ahead.getClockWise() : ahead.getCounterClockWise();
        return block(stairs).setValue(StairBlock.FACING, d);
    }

    private BlockState furnish(Room room, int f, int s, int y, int x, int z) {
        double q = noise.hash(x + 131L * y, z, 216), bay = noise.hash(room.key + f / 4 * 31L, s / 4, 217);
        int a = Math.abs(s);
        switch (room.kind) {
            case STACKS -> {
                if (Math.floorMod(f, 5) <= 1 && a >= 3 && a <= 9 && f > -9 && f < 9) {
                    int tall = 7 + (int) (noise.hash(room.key + Math.floorDiv(f, 5), Integer.signum(s), 218) * 7);
                    if (y > tall) return null;
                    if (y == tall || a == 3 || a == 9) return PLATE;
                    if (y % 3 == 0) return WORN;
                    return q < 0.04 ? DIM : q > 0.92 ? DEAD : BLACK;
                }
                // A service ladder frame left against one stack.
                if (a == 2 && f == -4 && y <= 7) return BARS;
            }
            case ARCHIVE -> {
                if (Math.floorMod(s, 4) == 0 && s != 0 && a <= 8 && Math.abs(f) <= 8) {
                    if (y > 6) return null;
                    if (y == 1 || y == 6) return TUFF;
                    if (y % 2 == 0) return q < 0.7 ? SHELF : q < 0.74 ? BEAD : null;
                    return Math.floorMod(f, 4) == 0 ? CHAIN : GLASS;
                }
                if (s == 2 && f == 5) return y == 1 ? BOARD : y == 2 ? CANDLES : null;
            }
            case CANTEEN -> {
                if (a >= 4 && a <= 8 && Math.abs(f) <= 8 && Math.floorMod(f, 6) == 2) {
                    boolean gone = noise.hash(room.key + f, s / 3, 219) < 0.2;
                    if (y == 1) return gone ? null : TABLE_LEG;
                    if (y == 2) return gone ? null : TABLE;
                }
                if (a >= 4 && a <= 8 && Math.abs(f) <= 9 && y == 1) {
                    if (Math.floorMod(f, 6) == 1 && q < 0.75) return seat(room, "spruce_stairs", -1);
                    if (Math.floorMod(f, 6) == 3 && q < 0.75) return seat(room, "spruce_stairs", 1);
                }
                // The serving counter at the far end.
                if (f == 9 && a <= 8) return y == 1 ? STONE : y == 2 ? q < 0.12 ? CAULDRON : q < 0.2 ? POT : null : null;
            }
            case QUARTERS -> {
                // Bunks in two tiers along both sides, a locker between each pair.
                if (a >= 7 && a <= 10 && f >= -9 && f <= 9) {
                    int k = Math.floorMod(f, 4);
                    if (k == 0) return y <= 2 && a == 10 ? block("barrel") : y == 3 && a == 10 && q < 0.3 ? CANDLES : null;
                    if (k <= 2) {
                        if (y == 1) return BUNK;
                        if (y == 2) return a == 10 ? PILLOW : bay < 0.6 ? BLANKET : null;
                        if (y == 3) return BUNK_HIGH;
                        if (y == 4) return a == 10 ? PILLOW : bay > 0.45 ? BLANKET : null;
                    } else if (a == 7 && y <= 4) return TABLE_LEG;
                }
                if (Math.abs(f - 3) <= 1 && a <= 1 && s != -1) return y == 1 ? TABLE_LEG : y == 2 ? (f == 3 && s == 0 ? CANDLE_LIT : TABLE) : null;
            }
            case PUMPS -> {
                // Two great mains across the pool, on saddles, with a wheel at each.
                for (int at : new int[]{-1, 6}) {
                    int dy = y - 4, df = f - at;
                    if (a >= 2 && a <= 11 && df * df + dy * dy <= 5) return Math.floorMod(s, 5) == 0 ? CUT : PIPE;
                    if (a == 6 && df == 0 && y >= 1 && y < 4) return PLATE;
                    if (a == 6 && df == 0 && y == 7) return GRIND;
                }
                if (a >= 9 && a <= 10 && f >= -6 && f <= 9 && y == 1 && Math.floorMod(f, 2) == 0) return BARS;
                if (a == 1 && f >= -6 && f <= 9 && y == 1 && noise.hash(room.key + f, s, 220) < 0.8) return BARS;
            }
            case WORKSHOP -> {
                // Cradles the size of the frames that tended this place, empty. One was torn open from inside.
                int k = Math.floorMod(f + 8, 7);
                if (a >= 6 && a <= 9 && f >= -8 && f <= 8 && k <= 3) {
                    int n = Math.floorDiv(f + 8, 7) * 2 + (s > 0 ? 1 : 0);
                    boolean torn = n == (int) (room.key % 6);
                    boolean post = (k == 0 || k == 3) && (a == 6 || a == 9);
                    if (y == 1) return a == 9 || k == 0 || k == 3 ? CUT : GRATE;
                    if (y <= 5 && post) return torn && a == 6 && y > 2 ? null : PIPE;
                    if (y == 5) return torn && a < 8 ? null : CUT;
                    if (a == 9 && y < 5 && (k == 1 || k == 2)) return q < 0.08 ? DIM : BLACK;
                    if (a == 7 && k == 2 && y == 4) return torn ? null : CHAIN;
                    if (torn && y == 2 && q < 0.3) return block("sculk_vein").setValue(BlockStateProperties.DOWN, true);
                }
                if (f == 9 && a <= 4) return y == 1 ? (a == 0 ? ANVIL : a == 2 ? BENCH : STONE) : y == 2 && a == 3 && q < 0.6 ? GRIND : null;
                if (a == 2 && f == -2 && y >= 6) return y == 6 ? ANVIL : CHAIN;
            }
            case CONTROL -> {
                // A wall of readouts, two rows of desks facing it, and chairs as they were pushed back.
                if (f == 10 && a <= 9 && y >= 2 && y <= 8) return y == 2 || y == 8 || a == 9 ? CUT : q < 0.16 ? DIM : q < 0.19 ? LAMP : GLASS;
                if ((f == 5 || f == -1) && a >= 2 && a <= 8) return y == 1 ? BOARD : y == 2 && q < 0.25 ? (q < 0.08 ? DIM : block("lever")) : null;
                if ((f == 3 || f == -3) && a >= 2 && a <= 8 && Math.floorMod(s, 3) == 0 && y == 1) return q < 0.8 ? seat(room, "dark_oak_stairs", -1) : seat(room, "dark_oak_stairs", q < 0.9 ? 2 : -2);
            }
            case TRAM -> {
                // Platform edge, a shelter, and the car that never left.
                if (f == -1 && y == 1 && a > 3 && Math.floorMod(s, 2) == 0) return BARS;
                if (f >= 2 && f <= 6 && s >= -9 && s <= 2) {
                    boolean side = f == 2 || f == 6, end = s == -9 || s == 2;
                    if (y == 1 && (s == -7 || s == 0) && (f == 3 || f == 5)) return BLACK;
                    if (y == 1) return CUT;
                    if (y == 5) return WORN;
                    if (y <= 4 && (side || end)) return side && f == 2 && (s == -4 || s == -3) ? AIR : y >= 3 && Math.floorMod(s, 3) != 0 ? (noise.hash(x, z + y, 221) < 0.3 ? null : PANE) : WORN;
                    if (y == 2 && f == 5 && Math.floorMod(s, 2) == 0) return seat(room, "spruce_stairs", 1);
                }
                if (f == -8 && a >= 4 && a <= 8) return y == 1 ? seat(room, "spruce_stairs", -1) : null;
                // Where the line ran on, the tunnel has closed.
                if (f >= 1 && f <= 7 && a >= 9 && y <= 6 - (a - 9) + 2 * noise.at(x, z, 3, 222)) return RUBBLE;
            }
            case CHECKPOINT -> {
                if (f == 0 && a > 1) return y <= 4 ? BARS : y == 5 ? CUT : null;
                if (f == 0 && a == 1 && y == 2) return CHAIN;
                // Furniture dragged across the way, from the inside.
                if (f == -3 && a <= 4 && s != 2 && y <= 1 + (q < 0.35 ? 1 : 0)) return q < 0.3 ? BOARD : q < 0.55 ? block("barrel") : q < 0.75 ? TABLE_LEG : RUBBLE;
                if (f >= 3 && f <= 6 && s >= 4 && s <= 8) return y == 1 && f == 3 ? STONE : y == 2 && f == 3 && s != 6 ? PANE : y == 4 ? PLATE : y == 1 && f == 5 && s == 6 ? seat(room, "dark_oak_stairs", 1) : null;
            }
            case COMMONS -> {
                // A garden under lamps that have mostly failed, and the candles someone set out in it.
                if (a <= 6 && a >= 3 && Math.abs(f) <= 5) {
                    if (y == 1) return a == 3 || a == 6 || Math.abs(f) == 5 ? STONE : block("rooted_dirt");
                    if (y == 2 && a > 3 && a < 6 && Math.abs(f) < 5) return q < 0.35 ? DEAD_BUSH : q < 0.45 ? CANDLES : null;
                }
                if (a == 8 && Math.abs(f) <= 4 && y == 1) return seat(room, "spruce_stairs", s > 0 ? 2 : -2);
            }
        }
        return null;
    }
}
