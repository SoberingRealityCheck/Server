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
import net.minecraft.world.level.block.state.properties.AttachFace;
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
    /** The passage through that shell: how far each side of its middle it reaches, and how high, walls included. */
    static final int SIDE = 4, HEAD = 8;

    enum Kind {
        // Where a wing leads.
        TRAM("polished_andesite", 14), QUARTERS("brown_terracotta", 11), PUMPS("cyan_terracotta", 17), WORKSHOP("gray_concrete", 14), CONTROL("red_nether_bricks", 14),
        // What lies on the way.
        STACKS(null, 19), ARCHIVE(null, 13), CANTEEN(null, 11), CHECKPOINT(null, 11), COMMONS(null, 18);

        final String paint;
        /** How high its ceiling rises at the highest. */
        final int high;
        Kind(String paint, int high) { this.paint = paint; this.high = high; }
    }

    private static BlockState block(String name) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState(); }
    private static BlockState lit(String name) { return block(name).setValue(BlockStateProperties.LIT, true); }
    private static BlockState top(String slab) { return block(slab).setValue(SlabBlock.TYPE, SlabType.TOP); }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), TILES = block("deepslate_tiles"), CRACKED = block("cracked_deepslate_tiles"),
            BRICKS = block("deepslate_bricks"), PLATE = block("polished_deepslate"), BLACK = block("polished_blackstone"), RUBBLE = block("cobbled_deepslate"),
            TUFF = block("polished_tuff"), SMOOTH = block("smooth_basalt"), STONE = block("smooth_stone"),
            PIPE = block("polished_basalt"), CUT = block("polished_blackstone_bricks"), WORN = block("tuff_bricks"), GRATE = block("chiseled_deepslate"),
            BARS = block("iron_bars"), CHAIN = block("iron_chain"), GLASS = block("tinted_glass"), PANE = block("glass"),
            WATER = Blocks.WATER.defaultBlockState(), WEB = block("cobweb"), DIM = lit("waxed_oxidized_copper_bulb"), LAMP = DIM,
            DEAD = block("chiseled_polished_blackstone"), RAIL = block("rail"), TABLE_LEG = block("dark_oak_fence"), TABLE = block("dark_oak_pressure_plate"),
            BOARD = top("dark_oak_slab"), BUNK = block("dark_oak_slab"), BUNK_HIGH = top("dark_oak_slab"), PLANKS = block("dark_oak_planks"), BLANKET = block("gray_carpet"), PILLOW = block("light_gray_carpet"),
            POT = block("potted_dead_bush"), DEAD_BUSH = block("dead_bush"), CAULDRON = block("cauldron"), ANVIL = block("chipped_anvil"), WHEEL = block("grindstone").setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR),
            BENCH = block("crafting_table"), SHELF = block("chiseled_deepslate"),
            CANDLES = block("candle").setValue(CandleBlock.CANDLES, 3), CANDLE_LIT = block("candle").setValue(CandleBlock.CANDLES, 2).setValue(BlockStateProperties.LIT, true);

    private static final BlockState IRON = Works.part("industrial_iron_block", WORN), GIRDER = Works.part("metal_girder", BARS), DEPOT = Works.part("depot", STONE),
            WINDOW = Works.part("framed_glass", PANE), EAVE = block("polished_blackstone_slab"), BASIN = Works.part("basin", CAULDRON), TANK = Works.part("fluid_tank", CUT);

    /** One room: its place on the grid, what it is, which sides open, and the side it is entered from (grid directions). */
    private static final class Room {
        /** Whether a chest was left here; whether a projector still runs here. */
        boolean stocked, shows;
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
    final List<int[]> chests = new ArrayList<>(), projectors = new ArrayList<>();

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
        for (Room room : all) room.shows = room.kind == Kind.CONTROL || room.kind != Kind.TRAM && room.kind != Kind.PUMPS && r.nextInt(5) < 2;
        for (Room room : all) if (room.shows) projectors.add(place(room, -5, 0, hung(room)));
        // Whoever was last here left their things in some rooms and not others.
        for (Room room : all) {
            int want = room.kind == goal ? 2 : r.nextInt(3) == 0 ? 1 : 0;
            for (int i = 0; i < want; i++) {
                room.stocked = true;
                int f = chestRow(room), s = (i & 1) == 0 ? -9 : 8;
                chests.add(place(room, f, s, 1));
            }
        }
    }

    /** How far into a room its chests stand: on solid floor, short of the tram's trench and the pumps' pool. */
    private static int chestRow(Room room) { return room.kind == Kind.TRAM ? -3 : room.kind == Kind.PUMPS ? -8 : 1; }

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

    // The rooms' shapes ---------------------------------------------------------------------------
    // No room is a box: each kind has its own section or plan, cut out of the rock, with ribs along it. Here p and q are
    // a place's distances from the room's middle, on from the way in and to the right, from -11.5 to 11.5.

    private static double arch(double t) { return Math.sqrt(Math.max(0, 1 - t * t)); }

    /** The highest open block over a place. */
    private static double ceiling(Room room, double p, double q) {
        double a = Math.abs(p), b = Math.abs(q), r = Math.hypot(p, q);
        return switch (room.kind) {
            // A tall slot, corbelled in towards the top.
            case STACKS -> 19 - 1.1 * Math.max(0, b - 3.5);
            // Barrel vaults: along the shelves, and across, over the mains and the rails.
            case ARCHIVE -> 5 + 8.4 * arch(b / 11.3);
            case PUMPS -> 6 + 11.4 * arch(a / 11.3);
            case TRAM -> 5 + 9.4 * arch(a / 11.3);
            // A shallow dome.
            case CANTEEN -> 5.5 + 6 * arch(r / 12.5);
            // A hexagonal throat.
            case CHECKPOINT -> 11 - Math.max(0, b - 5.5);
            // Ribs like an upturned hull.
            case QUARTERS -> 5 + 6.4 * (1 - Math.pow(b / 11, 1.5));
            // Two vaults that cross.
            case WORKSHOP -> 6 + 8.4 * Math.max(arch(a / 11.3), arch(b / 11.3));
            // It rises towards the screen.
            case CONTROL -> 8 + (p + 11) * 0.3 - 3 * (b / 11) * (b / 11);
            // A rotunda, with a shaft up from the middle of its dome.
            case COMMONS -> r < 4.3 ? 18 : 6 + 7 * arch(r / 11.5);
        };
    }

    /** How far inside the walls a place is, at a height; 0 and less is rock. */
    private static double inside(Room room, double p, double q, int y) {
        double a = Math.abs(p), b = Math.abs(q), square = 11 - Math.max(a, b);
        return switch (room.kind) {
            case STACKS -> Math.min(square, 18 - a - b);
            case ARCHIVE, WORKSHOP -> Math.min(square, 18.5 - a - b);
            case CANTEEN -> 11 - Math.pow(Math.pow(a, 3.5) + Math.pow(b, 3.5), 1 / 3.5);
            case CHECKPOINT -> Math.min(square, 8.8 + 0.55 * y - b);
            case QUARTERS, PUMPS, TRAM -> square;
            case CONTROL -> p > 0 ? 11 - Math.hypot(p, q) : Math.min(square, 18.5 - a - b);
            case COMMONS -> 11 - Math.hypot(p, q);
        };
    }

    /** Whether a rib stands here: every sixth block along a vault, or every thirty degrees round a dome. */
    private static boolean rib(Room room, double p, double q) {
        if (room.kind == Kind.COMMONS || room.kind == Kind.CANTEEN || room.kind == Kind.CONTROL && p > 0)
            return Math.abs(Math.IEEEremainder(Math.atan2(q, p) - Math.PI / 12, Math.PI / 6)) * Math.hypot(p, q) < 0.75;
        return Math.floorMod((int) Math.floor(room.kind == Kind.PUMPS || room.kind == Kind.TRAM ? q : p), 6) == 3;
    }

    /** Whether a place is within a doorway, by how far it is from the door's middle: wide, with its head cut to a point. */
    private static boolean doorway(int cross, int y, int more) { return Math.abs(cross) <= 2 + more && y <= 6 + more && Math.abs(cross) + y <= 7 + 2 * more; }

    /** Whether a place in a room's cell is open, in the cell's own coordinates. */
    private boolean open(Room room, int du, int dv, int y) {
        if (du < 0 && entered(room) && doorway(dv, y, 0) || du >= 0 && room.out && doorway(dv, y, 0) || dv < 0 && room.left && doorway(du, y, 0) || dv >= 0 && room.right && doorway(du, y, 0)) return true;
        if (du == -12 || du == 11 || dv == -12 || dv == 11) return false;
        double u = du + 0.5, v = dv + 0.5, p = room.from == 0 ? u : room.from == 1 ? v : -v, q = room.from == 0 ? v : room.from == 1 ? -u : u;
        // The ribs stand out further overhead, where nobody has to pass them.
        double out = rib(room, p, q) ? y > 4 ? 2 : 1 : 0;
        return inside(room, p, q, y) > out && y <= ceiling(room, p, q) - out;
    }

    /** Whether it opens towards the chamber. */
    private static boolean entered(Room room) { return room.back || room.a == 0 && room.b == 1; }

    /** The highest open block of a column. */
    private int over(Room room, int du, int dv) {
        int y = room.kind.high;
        while (y > 1 && !open(room, du, dv, y)) y--;
        return y;
    }

    /** The height a room's projector hangs at. */
    private int hung(Room room) { return over(room, room.from == 0 ? -5 : 0, room.from == 0 ? 0 : room.from == 1 ? -5 : 5) - 2; }

    /** The columns all of it lies within: least x and z, greatest x and z. */
    int[] bounds() {
        int far = start + DEEP * CELL, half = ACROSS * CELL / 2 + 1, ax = way.getStepX(), az = way.getStepZ(), near = start;
        int x0 = ax == 0 ? -half : Math.min(ax * near, ax * far), x1 = ax == 0 ? half : Math.max(ax * near, ax * far);
        int z0 = az == 0 ? -half : Math.min(az * near, az * far), z1 = az == 0 ? half : Math.max(az * near, az * far);
        return new int[]{x0 - 1, z0 - 1, x1 + 1, z1 + 1};
    }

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
        if (u < 0) {
            if (Math.abs(v) > SIDE || y < 0 || y > HEAD) return null;
            if (y == 0) return v == 0 ? paint : PLATE;
            // Every other block a rib.
            return Math.abs(v) <= SIDE - 1 && y <= HEAD - 1 && Math.abs(v) + y <= SIDE + HEAD - 4 - (u & 1) ? AIR : (u & 1) == 0 ? BLACK : CUT;
        }
        int a = u / CELL, b = Math.floorDiv(v + CELL * ACROSS / 2, CELL);
        if (a >= DEEP || b < 0 || b >= ACROSS) return null;
        Room room = rooms[a][b];
        if (room == null) return null;
        int du = u - a * CELL - CELL / 2, dv = v - (b - 1) * CELL;
        int f = room.from == 0 ? du : room.from == 1 ? dv : -dv, s = room.from == 0 ? dv : room.from == 1 ? -du : du;
        int high = room.kind.high;
        if (y > high + 1) return null;
        boolean edge = du == -12 || du == 11 || dv == -12 || dv == 11;
        int cross = du == -12 || du == 11 ? dv : du;
        int ax = x + 1291 * y;
        if (y <= 0) {
            BlockState sunk = sunken(room, f, s, y);
            if (sunk != null) return sunk;
            if (y < 0) return TILES;
        }
        if (y == 0 && edge) return PLATE;
        if (y > 0) {
            if (!open(room, du, dv, y)) return skin(room, du, dv, y, f, s, x, z);
            // What is left of a door.
            if (edge) return Math.abs(cross) + y >= 6 && noise.hash(room.key + (du == -12 ? 1 : du == 11 ? 2 : dv == -12 ? 3 : 4), 0, 201) < 0.25 ? BARS : AIR;
        }
        if (y == 0) {
            // The painted line from the core: down the middle of each passage, one block left of centre.
            if (line(room, du, dv) && noise.at(x, z, 6, 205) < 0.62 && noise.hash(x, z, 205) < 0.8) return paint;
            double q = noise.hash(x, z, 206);
            return q < 0.06 ? CRACKED : q < 0.09 ? GRATE : (Math.floorMod(f, 6) == 0 || Math.floorMod(s, 6) == 0) ? PLATE : TILES;
        }
        // A way through to whatever was left behind.
        if (room.stocked && f == chestRow(room) - 1 && Math.abs(s) <= 9 && y <= 2) return AIR;
        // What has come down.
        if (room.fallen > 0) {
            double heap = (noise.at(x, z, 9, 207) - (0.75 - room.fallen)) * 14;
            if (heap > 0 && y <= heap && Math.abs(f) > 2 && Math.abs(s) > 2) return noise.hash(ax, z, 208) < 0.2 ? CRACKED : noise.hash(ax, z, 209) < 0.1 ? PIPE : RUBBLE;
        }
        // Services run along the ceiling of every room: a duct, cables, hangers.
        int over = over(room, du, dv);
        boolean across = room.kind == Kind.PUMPS || room.kind == Kind.TRAM || room.kind == Kind.COMMONS || room.kind == Kind.CANTEEN;
        if (y == over && y > 5) {
            if (!across && Math.abs(s - 7) <= 1) return s == 7 && Math.floorMod(f, 5) == 0 ? GRATE : PIPE;
            if (!across && (s == -7 || s == -5) && noise.hash(ax, z, 210) < 0.92) return BLACK;
            if (s == 0 && Math.floorMod(f, 8) == 4) return noise.hash(room.key, f, 211) < 0.08 ? DIM : DEAD;
        }
        if (y > over - 4 && y > 4 && noise.hash(x, z, 212) < 0.006) return CHAIN;
        // The projector, where one was hung: high up at the near end, throwing down the room.
        if (room.shows && f == -5 && s == 0 && y >= over - 2) return y == over - 2 ? Greeble.projector(forward(room)) : CHAIN;
        BlockState thing = furnish(room, f, s, y, x, z);
        if (thing != null) return thing;
        // Fittings all along the walls, clear of the doors; more of them overhead, and a few underfoot.
        // Overhead the vault is left bare, so that its shape shows.
        if (y <= 6) for (Direction side : Direction.Plane.HORIZONTAL) {
            int su = side.getStepX() * way.getStepX() + side.getStepZ() * way.getStepZ(), sv = -side.getStepX() * way.getStepZ() + side.getStepZ() * way.getStepX();
            if (open(room, du + su, dv + sv, y)) continue;
            // Clear of the ways through.
            boolean clear = !(du < 0 && entered(room) && doorway(dv, y, 1) || du >= 0 && room.out && doorway(dv, y, 1) || dv < 0 && room.left && doorway(du, y, 1) || dv >= 0 && room.right && doorway(du, y, 1));
            if (!clear) break;
            BlockState fitted = Greeble.wall(noise, room.key + side.get2DDataValue() * 7919L, side, (su != 0 ? dv : du) + 12, y, over);
            if (fitted != null) return fitted;
            break;
        }
        if (y >= over - 2 && y >= 5 && over >= room.kind.high - 3) {
            BlockState hung = Greeble.ceiling(noise, room.key, f, s, over - y, forward(room));
            if (hung != null) return hung;
        }
        if (y == 1 && Math.abs(f) > 1 && Math.abs(s) > 1 && sunken(room, f, s, 0) == null) {
            BlockState laid = Greeble.floor(noise, room.key, f, s);
            if (laid != null) return laid;
        }
        if (y == over && noise.hash(x, z, 213) < 0.01) return WEB;
        return AIR;
    }

    /** The rock's face round a room, and all that lies behind it: ribs, plates, and what is left of a band of paint. */
    private BlockState skin(Room room, int du, int dv, int y, int f, int s, int x, int z) {
        int ax = x + 1291 * y;
        boolean frame = (du == -12 && entered(room) || du == 11 && room.out) && doorway(dv, y, 1) || (dv == -12 && room.left || dv == 11 && room.right) && doorway(du, y, 1);
        if (frame) return y == 7 ? DEAD : CUT;
        double u = du + 0.5, v = dv + 0.5, p = room.from == 0 ? u : room.from == 1 ? v : -v, q = room.from == 0 ? v : room.from == 1 ? -u : u;
        if (rib(room, p, q)) return y % 5 == 4 ? noise.hash(ax, z, 203) < 0.03 ? DIM : DEAD : noise.hash(ax, z, 204) < 0.1 ? WORN : TUFF;
        // The screens: they cover the whole curve of the wall ahead.
        if (room.kind == Kind.CONTROL && p > 3 && y >= 2 && y <= ceiling(room, p, q) - 1) {
            double lit = noise.hash(ax, z, 216);
            return y == 2 ? CUT : lit < 0.03 ? DIM : lit < 0.2 ? DEAD : GLASS;
        }
        if (y == 3 && noise.at(x, z, 5, 202) < 0.42 && noise.hash(ax, z, 202) < 0.8) return paintBand(room, Math.abs(q) > Math.abs(p) ? f : s);
        if (y > ceiling(room, p, q) - 1) return noise.hash(ax, z, 204) < 0.16 ? CRACKED : Math.floorMod(f + s, 5) == 0 ? GRATE : PLATE;
        return noise.hash(ax, z, 204) < 0.16 ? CRACKED : y < 3 ? TILES : BRICKS;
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
            if (y == -4) return noise.hash(f + room.key, s, 214) < 0.012 ? DIM : SMOOTH;
            return y == 0 && (f == -6 || f == 9 || Math.abs(s) == 9 || Math.abs(s) == 2) ? CUT : y == 0 && Math.floorMod(f, 7) == 0 ? GRATE : y < 0 ? WATER : AIR;
        }
        if (room.kind == Kind.TRAM && f >= 1 && f <= 7) {
            if (y == -3) return RUBBLE;
            // The car stands on its wheels.
            if (Works.there()) {
                if (y == 0 && f == 4 && (s == -7 || s == 0)) return Works.part("small_bogey", BLACK, "axis", forward(room).getClockWise().getAxis().getSerializedName());
            } else if (y >= -1 && (f == 3 || f == 5) && (s == -7 || s == 0)) return BLACK;
            if (y == -2) return f == 4 || Math.floorMod(s, 3) == 0 ? PLATE : RUBBLE;
            BlockState track = f == 4 && y == -1 ? Works.part("track", AIR, "shape", forward(room).getAxis() == Direction.Axis.X ? "zo" : "xo") : AIR;
            if (track != AIR) return noise.hash(f, Math.floorDiv(s, 3) + room.key, 215) < 0.93 ? track : AIR;
            if (y == -1 && Works.part("track", AIR) == AIR) {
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
                // Racks, with the middle ones left out where people pass from side to side.
                boolean cross = room.left || room.right;
                if (Math.floorMod(f, 5) <= 1 && a >= 3 && a <= 9 && f > -9 && f < 9 && !(cross && (f == 0 || f == 1))) {
                    int tall = 7 + (int) (noise.hash(room.key + Math.floorDiv(f, 5), Integer.signum(s), 218) * 7);
                    if (y > tall) return null;
                    if (y == tall || a == 3 || a == 9) return PLATE;
                    if (y % 4 == 0) return WORN;
                    // Racks of unlike units, each a couple of blocks across, their faces outwards.
                    double unit = noise.hash(room.key + Math.floorDiv(f, 5) * 97L + s / 2, y / 2, 224);
                    if (q < 0.006) return DIM;
                    return unit < 0.22 ? GLASS : unit < 0.25 ? Works.part("item_vault", TUFF, "axis", forward(room).getAxis().getSerializedName()) : unit < 0.42 ? Greeble.facing(Greeble.OBSERVER, forward(room), Math.floorMod(f, 5) == 1)
                            : unit < 0.55 ? GRATE : unit < 0.68 ? DEAD : unit < 0.8 ? SMOOTH : BLACK;
                }
                // Switches and catches on the racks' faces.
                int gap = Math.floorMod(f, 5);
                if ((gap == 2 || gap == 4) && a >= 4 && a <= 8 && f > -8 && f < 9 && y <= 6 && q < 0.3 && !(cross && f >= -1 && f <= 2))
                    return Greeble.fitting(gap == 2 ? forward(room) : forward(room).getOpposite(), q / 0.3);
                // A service ladder frame left against one stack.
                if (a == 2 && f == -4 && y <= 7) return BARS;
            }
            case ARCHIVE -> {
                if (Math.floorMod(s, 4) == 0 && s != 0 && a <= 8 && Math.abs(f) <= 8 && Math.abs(f) >= 2) {
                    if (y > 6) return null;
                    if (y == 1 || y == 6) return TUFF;
                    if (Math.floorMod(f, 4) == 0) return PIPE;
                    if (y % 2 == 0) return q < 0.45 ? SHELF : q < 0.75 ? Greeble.facing(Greeble.OBSERVER, forward(room).getClockWise(), q < 0.6) : null;
                    return GLASS;
                }
                if (s == 2 && f == 5) return y == 1 ? PLANKS : y == 2 ? CANDLES : null;
            }
            case CANTEEN -> {
                if (a >= 4 && a <= 8 && Math.abs(f) <= 8 && Math.floorMod(f, 6) == 2) {
                    boolean gone = noise.hash(room.key + f, s / 3, 219) < 0.2;
                    if (y == 1) return gone ? null : TABLE_LEG;
                    if (y == 2) return gone ? null : TABLE;
                }
                if (a >= 4 && a <= 8 && Math.abs(f) <= 9 && y == 1) {
                    if (Math.floorMod(f, 6) == 1 && q < 0.75) return seat(room, "dark_oak_stairs", -1);
                    if (Math.floorMod(f, 6) == 3 && q < 0.75) return seat(room, "dark_oak_stairs", 1);
                }
                // The serving counter at the far end.
                if (f == 9 && a <= 8) return y == 1 ? STONE : y == 2 ? q < 0.12 ? BASIN : q < 0.2 ? POT : null : null;
            }
            case QUARTERS -> {
                // Bunks in two tiers along both sides, a locker between each pair.
                if (a >= 7 && a <= 10 && f >= -9 && f <= 9) {
                    int k = Math.floorMod(f, 4);
                    if (k == 0) return y <= 2 && a == 10 ? block("barrel") : y == 3 && a == 10 && q < 0.3 ? CANDLES : null;
                    if (k <= 2) {
                        if (y == 1) return PLANKS;
                        if (y == 2) return a == 10 ? PILLOW : bay < 0.6 ? BLANKET : null;
                        if (y == 3) return BUNK_HIGH;
                        if (y == 4) return a == 10 ? PILLOW : bay > 0.45 ? BLANKET : null;
                    } else if (a == 7 && y <= 4) return PIPE;
                }
                if (Math.abs(f - 3) <= 1 && a <= 1 && s != -1) return y == 1 ? TABLE_LEG : y == 2 ? (f == 3 && s == 0 ? CANDLE_LIT : TABLE) : null;
            }
            case PUMPS -> {
                // Tanks at the far end, beside the way on.
                if ((f == 9 || f == 10) && (s == 5 || s == 6 || s == -5 || s == -6) && y <= 5 + (int) (3 * noise.hash(room.key, Integer.signum(s), 225))) return TANK;
                // Two great mains across the pool, on saddles, with a wheel at each.
                for (int at : new int[]{-1, 6}) {
                    int dy = y - 4, df = f - at;
                    if (a >= 2 && a <= 11 && df * df + dy * dy <= 5) return Math.floorMod(s, 5) == 0 ? CUT : PIPE;
                    if (a == 6 && df == 0 && y >= 1 && y < 4) return PLATE;
                    if (a == 6 && df == 0 && y == 7) return WHEEL;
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
                    if (a == 9 && y < 5 && (k == 1 || k == 2)) return q < 0.02 ? DIM : q < 0.4 ? DEAD : BLACK;
                    if (a == 7 && k == 2 && y == 4) return torn ? null : CHAIN;
                    if (torn && y == 2 && q < 0.3) return block("sculk_vein").setValue(BlockStateProperties.DOWN, true);
                }
                // The shaft that drove the hoists, from wall to wall, and what it turned.
                if (f == -1 && y == 6) return Works.part(a == 5 ? "large_cogwheel" : "shaft", CHAIN.setValue(BlockStateProperties.AXIS, forward(room).getClockWise().getAxis()), "axis", forward(room).getClockWise().getAxis().getSerializedName());
                // A press over its table, on an arm from the wall.
                if (a == 5 && f == 10 && y <= 3) return IRON;
                if (a == 5 && f == 9 && y <= 3) return y == 1 ? DEPOT : y == 3 ? Works.part("mechanical_press", CUT, "facing", forward(room).getClockWise().getSerializedName()) : null;
                if (f == 9 && a <= 4) return y == 1 ? (a == 0 ? ANVIL : a == 2 ? BENCH : STONE) : y == 2 && a == 3 && q < 0.6 ? WHEEL : null;
                if (a == 2 && f == -2 && y >= 6) return y == 6 ? ANVIL : CHAIN;
            }
            case CONTROL -> {
                // Two rows of desks facing the screens, and chairs as they were pushed back.
                if ((f == 5 || f == -1) && a >= 2 && a <= 8) return y == 1 ? a % 3 == 2 ? PLANKS : BOARD : y == 2 && q < 0.25 ? block("lever").setValue(BlockStateProperties.ATTACH_FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR) : null;
                if ((f == 3 || f == -3) && a >= 2 && a <= 8 && Math.floorMod(s, 3) == 0 && y == 1) return q < 0.8 ? seat(room, "dark_oak_stairs", -1) : seat(room, "dark_oak_stairs", q < 0.9 ? 2 : -2);
            }
            case TRAM -> {
                // Platform edge, a shelter, and the car that never left.
                if (f == -1 && y == 1 && s == 4) return Works.part("track_station", GIRDER);
                if (f == -1 && y == 1 && a > 3 && Math.floorMod(s, 2) == 0) return GIRDER;
                if (f >= 2 && f <= 6 && s >= -9 && s <= 2 && y <= 6) {
                    boolean side = f == 2 || f == 6, end = s == -9 || s == 2;
                    // Built of what Create makes trains of, for whoever comes to take it apart: casings at the wheels,
                    // one door of the two, one set of controls. The rest is plate and glass.
                    String on = forward(room).getClockWise().getSerializedName(), out = forward(room).getOpposite().getSerializedName();
                    if (y == 1) return (s == -7 || s == 0) && f >= 3 && f <= 5 ? Works.part("railway_casing", BLACK) : side || end ? IRON : CUT;
                    // A roof that curves down to the sides and the ends.
                    if (y == 5) return side || end ? EAVE : IRON;
                    if (y == 6) return f >= 3 && f <= 5 && s > -8 && s < 1 ? EAVE : null;
                    if (f == 2 && (s == -4 || s == -3) && y <= 4) {
                        if (y == 4) return IRON;
                        return s == -4 ? Works.part("train_door", AIR, "facing", out, "half", y == 2 ? "lower" : "upper", "hinge", "left") : AIR;
                    }
                    if (side || end) return y >= 3 && y <= 4 && Math.floorMod(s, 3) != 0 ? (noise.hash(x, z + y, 221) < 0.3 ? null : WINDOW) : IRON;
                    if (y == 2 && f == 4 && s == 1) return Works.part("controls", TABLE_LEG, "facing", on);
                    if (y == 2 && f == 4 && s == 0) return Works.part("black_seat", seat(room, "dark_oak_stairs", -2));
                    if (y == 2 && f == 5 && s < 0 && Math.floorMod(s, 2) == 0) return Works.part("gray_seat", seat(room, "dark_oak_stairs", 1));
                }
                if (f == -8 && a >= 4 && a <= 8) return y == 1 ? seat(room, "dark_oak_stairs", -1) : null;
                // Where the line ran on, the tunnel has closed.
                if (f >= 1 && f <= 7 && a >= 9 && y <= 6 - (a - 9) + 2 * noise.at(x, z, 3, 222)) return RUBBLE;
            }
            case CHECKPOINT -> {
                if (f == -4 && a > 1) return a == 2 && y <= 4 ? CUT : y <= 4 ? BARS : y == 5 ? CUT : null;
                if (f == -4 && a == 1 && y == 2) return CHAIN.setValue(BlockStateProperties.AXIS, forward(room).getClockWise().getAxis());
                // Furniture dragged across the way, from the inside.
                if (f == -6 && a <= 4 && s != 2 && y <= 1 + (q < 0.35 ? 1 : 0)) return y == 2 && q < 0.2 ? BUNK : q < 0.55 ? block("barrel") : q < 0.75 ? TABLE_LEG : RUBBLE;
                if (f >= 3 && f <= 6 && s >= 4 && s <= 8) return (f == 3 || f == 6) && (s == 4 || s == 8) && y <= 3 ? PIPE : y == 1 && f == 3 ? STONE : y == 2 && f == 3 && s != 6 ? PANE : y == 4 ? PLATE : y == 1 && f == 5 && s == 6 ? seat(room, "dark_oak_stairs", 1) : null;
            }
            case COMMONS -> {
                // A garden under lamps that have mostly failed, and the candles someone set out in it.
                double ring = Math.hypot(f, s);
                if (ring >= 2.8 && ring < 6.9 && a > 1 && Math.abs(f) > 1) {
                    boolean rim = ring < 3.7 || ring >= 5.9 || a == 2 || Math.abs(f) == 2;
                    if (y == 1) return rim ? TUFF : block("rooted_dirt");
                    if (y == 2 && !rim) return q < 0.35 ? DEAD_BUSH : q < 0.45 ? CANDLES : null;
                }
                if (a == 8 && Math.abs(f) <= 4 && y == 1) return seat(room, "dark_oak_stairs", s > 0 ? 2 : -2);
            }
        }
        return null;
    }
}
