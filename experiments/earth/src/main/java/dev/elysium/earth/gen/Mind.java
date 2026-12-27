package dev.elysium.earth.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.SculkShriekerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * A dead computer the size of a cathedral, under a great city: what an ancient city is here. An eight-sided chamber with
 * the core hung in the middle of it from a spine and cables, inside tilted rings, over a coolant pool; wings of rooms
 * ({@link Wing}) where its people came and went; a trunk that climbs toward the city; and sculk eating it like a rot. Every size, which
 * wings and rooms there are, how the rings lie, which lamps still burn, what has fallen and where the rot took hold are the seed's.
 *
 * <p>{@link #at} is a pure function of the place, so any cube can be written alone. Heights are blocks above the chamber
 * floor; x and z are blocks from the chamber's middle.
 */
public final class Mind {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), TILES = Blocks.DEEPSLATE_TILES.defaultBlockState(),
            CRACKED = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState(), PLATE = Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
            BRICKS = Blocks.DEEPSLATE_BRICKS.defaultBlockState(), BLACK = Blocks.POLISHED_BLACKSTONE.defaultBlockState(),
            SMOOTH = Blocks.SMOOTH_BASALT.defaultBlockState(), RUBBLE = Blocks.COBBLED_DEEPSLATE.defaultBlockState(), TUFF = Blocks.POLISHED_TUFF.defaultBlockState(),
            COPPER = named("polished_blackstone_bricks"), COPPER2 = named("tuff_bricks"), PIPE = named("polished_basalt"),
            GRATE = named("chiseled_deepslate"), CHAIN = named("iron_chain"), GLASS = Blocks.TINTED_GLASS.defaultBlockState(),
            WATER = Blocks.WATER.defaultBlockState(), DIM = lamp("waxed_oxidized_copper_bulb"), LIT = DIM,
            BRIGHT = DIM, DEAD = named("chiseled_polished_blackstone"), HEART = Blocks.CRYING_OBSIDIAN.defaultBlockState(),
            SCULK = Blocks.SCULK.defaultBlockState(), SENSOR = Blocks.SCULK_SENSOR.defaultBlockState(),
            SHRIEKER = Blocks.SCULK_SHRIEKER.defaultBlockState().setValue(SculkShriekerBlock.CAN_SUMMON, true), CATALYST = Blocks.SCULK_CATALYST.defaultBlockState(),
            CHEST = Blocks.CHEST.defaultBlockState(), BARREL = Blocks.BARREL.defaultBlockState();

    private static BlockState named(String name) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState(); }
    private static BlockState lamp(String name) { return named(name).setValue(BlockStateProperties.LIT, true); }

    /** Something with contents: {@code machine} holds a thinking machine, the others vanilla's ancient city loot. */
    public record Cache(int x, int y, int z, boolean machine) {}

    /** Something that still throws pictures on the walls, and which way. */
    public record Projector(int x, int y, int z, Direction way) {}

    private record Ring(double radius, double nx, double ny, double nz, double ux, double uz, double gapAt, double gap) {}
    private record Cable(double[] points) {}

    private final long seed;
    private final Noise noise;
    /** Half the chamber's width, its height, half the core's width, the height of the core's middle, the top of the trunk. */
    final int radius, high, core, mid, top;
    private final List<Ring> rings = new ArrayList<>();
    private final List<Wing> wings = new ArrayList<>();
    /** Chains from the ceiling to the rings: x, z, and the height each comes down to. */
    private final List<int[]> stays = new ArrayList<>();
    private final List<Cable> cables = new ArrayList<>();
    private final List<Cache> caches = new ArrayList<>();
    private final List<Projector> projectors = new ArrayList<>();
    private final int reach;
    /** The side the bridge to the core's door comes from. */
    private final Direction door;

    /** @param climb how far above the chamber floor the trunk ends, kept above the ceiling. */
    public Mind(long seed, int climb) {
        this.seed = seed;
        noise = new Noise(seed);
        RandomSource r = RandomSource.create(seed);
        radius = 40 + r.nextInt(13);
        high = 56 + r.nextInt(15);
        core = 7 + r.nextInt(4);
        mid = (int) (high * (0.46 + 0.08 * r.nextDouble()));
        top = Math.max(high + 12, climb);
        door = Direction.from2DDataValue(r.nextInt(4));
        int count = 2 + r.nextInt(2);
        for (int i = 0; i < count; i++) {
            double ring = core * 1.8 + 5 + (radius - 6 - core * 1.8 - 5) * i / (double) count + r.nextDouble() * 3;
            double tilt = Math.toRadians((r.nextBoolean() ? 1 : -1) * (6 + r.nextDouble() * 26)), turn = r.nextDouble() * 2 * Math.PI;
            double nx = Math.sin(tilt) * Math.cos(turn), ny = Math.cos(tilt), nz = Math.sin(tilt) * Math.sin(turn);
            rings.add(new Ring(ring, nx, ny, nz, Math.cos(turn), Math.sin(turn), r.nextDouble() * 2 * Math.PI, r.nextInt(3) == 0 ? 0 : 0.3 + r.nextDouble() * 1.1));
        }
        hang();
        // Three or four wings, each leading somewhere different.
        List<Wing.Kind> goals = new ArrayList<>(List.of(Wing.Kind.TRAM, Wing.Kind.QUARTERS, Wing.Kind.PUMPS, Wing.Kind.WORKSHOP, Wing.Kind.CONTROL));
        int skip = r.nextInt(3) == 0 ? 1 + r.nextInt(3) : -1;
        for (int i = 0; i < 4; i++) {
            if (i == skip) continue;
            // The tram always: it is how anybody got here.
            Wing.Kind goal = goals.remove(wings.isEmpty() ? 0 : r.nextInt(goals.size()));
            wings.add(new Wing(Direction.from2DDataValue(i), goal, radius, r.nextLong(), noise));
        }
        reach = radius + wings.getFirst().length() + 4;
        int strands = 7 + r.nextInt(7);
        for (int i = 0; i < strands; i++) {
            double a = 2 * Math.PI * (i + r.nextDouble() * 0.7) / strands, b = a + r.nextDouble() * 0.6 - 0.3;
            double wall = (radius - 0.5) / octagon(Math.cos(a), Math.sin(a));
            double[] from = {Math.cos(a) * wall, high * (0.62 + 0.36 * r.nextDouble()), Math.sin(a) * wall};
            double[] to = {Math.cos(b) * core * 0.8, mid + core - 1, Math.sin(b) * core * 0.8};
            double sag = 6 + r.nextDouble() * 14;
            // A few have parted and hang from the wall.
            if (r.nextInt(5) == 0) { to = new double[]{from[0] * 0.8, 1, from[2] * 0.8}; sag = 2; }
            double[] points = new double[3 * 13];
            for (int k = 0; k <= 12; k++) {
                double t = k / 12.0;
                for (int d = 0; d < 3; d++) points[3 * k + d] = from[d] * (1 - t) + to[d] * t;
                points[3 * k + 1] -= sag * 4 * t * (1 - t);
            }
            cables.add(new Cable(points));
        }
        // The thinking machines lie in the core; what an ancient city always held lies out among the stacks.
        int machines = 2 + r.nextInt(3), corner = r.nextInt(4), in = core - 3;
        for (int i = 0; i < machines; i++) {
            int c = (corner + i) & 3;
            caches.add(new Cache(c < 2 ? in : -in, mid - core + 2, (c & 1) == 0 ? in : -in, true));
        }
        // Out from under the core's edges: most sides still have one that runs.
        for (Direction d : Direction.Plane.HORIZONTAL) if (d != door && r.nextInt(4) > 0) {
            int up = mid - core + 3 + r.nextInt(core);
            projectors.add(new Projector(d.getStepX() * (core + 1), up, d.getStepZ() * (core + 1), d));
        }
        for (Wing wing : wings) for (int[] c : wing.projectors) projectors.add(new Projector(c[0], c[1], c[2], null));
        for (Wing wing : wings) for (int[] c : wing.chests) caches.add(new Cache(c[0], c[1], c[2], false));
    }

    /** How far from the middle, along x or z, anything of it lies. */
    public int reach() { return reach; }
    public int height() { return high; }
    public int trunkTop() { return top; }
    public List<Cache> caches() { return caches; }
    public List<Projector> projectors() { return projectors; }
    /** The wings' rooms, for tools and tests: what each is, the middle of its floor, and which way one enters it. */
    public List<String> rooms() { return wings.stream().flatMap(w -> w.rooms().stream()).toList(); }

    /** Whether anything of it may stand in a square of columns, bounds included. */
    public boolean touches(int x0, int z0, int x1, int z1) {
        if (x0 <= radius + 3 && x1 >= -radius - 3 && z0 <= radius + 3 && z1 >= -radius - 3) return true;
        for (Wing wing : wings) if (wing.touches(x0, z0, x1, z1)) return true;
        return false;
    }

    /** The block at a place, or null to leave what the land has there. */
    public BlockState at(int x, int y, int z) {
        for (Cache c : caches) if (c.x == x && c.y == y && c.z == z) return c.machine ? BARREL : CHEST;
        BlockState state = whole(x, y, z);
        if (state == null) return null;
        return rot(x, y, z, state);
    }

    // What hangs on nothing ----------------------------------------------------------------------

    private volatile Set<Long> loose;

    /** Every group of blocks that nothing holds, part by part: the chamber, then each wing. For tools and tests too. */
    public List<List<int[]>> floating() { return floating(this::built); }

    /** The same of the finished thing, which should have none. */
    public List<List<int[]>> left() { return floating(this::at); }

    private List<List<int[]>> floating(Loose.Place place) {
        List<List<int[]>> out = new ArrayList<>(Loose.groups(-radius - 4, -6, -radius - 4, radius + 4, high + 3, radius + 4, place));
        for (Wing wing : wings) {
            int[] b = wing.bounds();
            out.addAll(Loose.groups(b[0], -6, b[1], b[2], 21, b[3], place));
        }
        return out;
    }

    /** The block at a place before the sweep and the rot. */
    public BlockState planned(int x, int y, int z) { return built(x, y, z); }

    /** What was built, less the odd scrap that the chances left in mid-air. Found once, the first time anything is asked. */
    private BlockState whole(int x, int y, int z) {
        Set<Long> none = loose;
        if (none == null) synchronized (this) {
            if ((none = loose) == null) loose = none = Loose.keys(floating());
        }
        BlockState state = built(x, y, z);
        return state == null || state.isAir() || !none.contains(Loose.key(x, y, z)) ? state : AIR;
    }

    // The rot ------------------------------------------------------------------------------------

    /** Value noise in three directions, about -1..1. */
    private double blot(int x, int y, int z, double size, int salt) {
        double v = y / size;
        long k = (long) Math.floor(v);
        double t = v - k;
        t = t * t * (3 - 2 * t);
        return noise.at(x + 911 * k, z, size, salt) * (1 - t) + noise.at(x + 911 * (k + 1), z, size, salt) * t;
    }

    /** How far the rot has a place: above 0 it does. Thickest low down and at the far ends of the halls. */
    private double taken(int x, int y, int z) {
        double far = Math.max(Math.abs(x), Math.abs(z));
        return blot(x, y, z, 17, 3) + 0.4 * blot(x, y, z, 5, 4) - 0.36 + (far < radius + 3 ? 0.22 * Math.max(0, 1 - y / 20.0) : 0.3 * Math.clamp((far - radius) / 90, 0, 1) - 0.12)
                - (Math.max(far, Math.abs(y - mid)) < core + 2 ? 0.35 : 0);
    }

    private BlockState rot(int x, int y, int z, BlockState state) {
        if (state == WATER) return state;
        if (state.isAir()) {
            // What grows on a rotted floor.
            if (taken(x, y - 1, z) <= 0.04) return state;
            BlockState under = whole(x, y - 1, z);
            if (under == null || !under.isSolidRender()) return state;
            double q = noise.hash(x + 131L * y, z, 5);
            return q < 0.002 ? SHRIEKER : q < 0.035 ? SENSOR : state;
        }
        // Whole blocks only: a stair of slabs has to stay one.
        if (!state.isSolidRender() || state == DIM || state == LIT || state == BRIGHT || taken(x, y, z) <= 0) return state;
        // Only what shows.
        for (Direction d : Direction.values()) {
            BlockState next = whole(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
            if (next != null && !next.canOcclude()) return noise.hash(x + 131L * y, z, 6) < 0.006 ? CATALYST : SCULK;
        }
        return state;
    }

    // The machine --------------------------------------------------------------------------------

    private BlockState built(int x, int y, int z) {
        // The caches, and room for a chest's lid.
        if (y <= 2 || Math.abs(x) <= core && Math.abs(z) <= core) for (Cache c : caches) if (c.x == x && c.z == z) {
            if (c.y == y) return c.machine ? BARREL : CHEST;
            if (c.y == y - 1 && !c.machine) return AIR;
        }
        BlockState state = plain(x, y, z);
        if (state == null || !(state.getBlock() instanceof IronBarsBlock)) return state;
        // Bars reach for what is beside them, as they do when a player sets them.
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState next = plain(x + d.getStepX(), y, z + d.getStepZ());
            boolean joined = next == null || next.getBlock() instanceof IronBarsBlock || next.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, d.getOpposite());
            state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), joined);
        }
        return state;
    }

    private BlockState plain(int x, int y, int z) {
        // The trunk and the spine run from the core up through the ceiling.
        double axial = Math.hypot(x, z);
        if (y >= mid + core && y <= top) {
            if (Math.abs(x) <= 1 && Math.abs(z) <= 1) return y % 9 == 0 ? COPPER : PIPE;
            // A ladder down the spine's side, and on up the trunk to where it ends.
            if (x == 2 && z == 0) return Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST);
            if (y > high && axial < 6.5) {
                if (y == top) return axial < 4.5 ? GRATE : BLACK;
                return axial < 4.5 ? y % 11 == 0 && x == -4 && z == 0 ? DIM : AIR : y % 7 == 0 ? COPPER : SMOOTH;
            }
        }
        double oct = octagon(x, z);
        if (y >= -5 && y <= high + 2 && oct <= radius + 3) {
            // The way into each wing.
            if (oct > radius - 3) for (Wing wing : wings) {
                Direction w = wing.way;
                int u = x * w.getStepX() + z * w.getStepZ(), v = -x * w.getStepZ() + z * w.getStepX();
                if (u <= 0 || Math.abs(v) > Wing.SIDE || y < 0 || y > Wing.HEAD) continue;
                BlockState way = wing.at(x, y, z);
                return way != null ? way : y == 0 || Math.abs(v) == Wing.SIDE || y == Wing.HEAD || Math.abs(v) + y > Wing.SIDE + Wing.HEAD - 4 ? BLACK : AIR;
            }
            return chamber(x, y, z, oct);
        }
        for (Wing wing : wings) {
            BlockState state = wing.at(x, y, z);
            if (state != null) return state;
        }
        return null;
    }

    private static double octagon(double x, double z) {
        double a = Math.abs(x), b = Math.abs(z);
        return Math.max(Math.max(a, b), (a + b) * 0.7071);
    }

    private BlockState chamber(int x, int y, int z, double oct) {
        if (y < -3) return TILES;
        if (oct > radius || y > high) return noise.hash(x + 7919L * y, z, 7) < 0.2 ? CRACKED : BRICKS;
        // The coolant pool: walkways cross it, and a rim runs round it.
        boolean walk = Math.floorMod(x, 11) <= 1 || Math.floorMod(z, 11) <= 1 || oct > radius - 6 || Math.abs(x) <= 3 || Math.abs(z) <= 3;
        // Solid ground round the foot of the stair.
        int su = x * door.getStepX() + z * door.getStepZ(), sv = -x * door.getStepZ() + z * door.getStepX();
        walk |= su >= radius - 11 && su <= radius - 5 && sv >= 3 && sv <= 9;
        if (y <= 0) {
            // Each wing's painted line runs on across the chamber, to under the core.
            if (walk && y == 0) for (Wing wing : wings) {
                Direction w = wing.way;
                if (x * w.getStepX() + z * w.getStepZ() > core && -x * w.getStepZ() + z * w.getStepX() == 0 && noise.hash(x, z, 39) < 0.9) return wing.paint();
            }
            if (walk) return y == 0 ? (noise.hash(x, z, 8) < 0.12 ? GRATE : PLATE) : y == -3 || Math.floorMod(x, 11) == 0 && Math.floorMod(z, 11) == 0 ? BRICKS : WATER;
            if (y == -3) return noise.hash(x, z, 9) < 0.002 ? LIT : SMOOTH;
            return WATER;
        }
        for (Projector p : projectors) if (p.x == x && p.y == y && p.z == z) return Greeble.projector(p.way);
        BlockState state = core(x, y, z);
        if (state != null) return state;
        state = bridge(x, y, z, oct);
        if (state != null) return state;
        for (Ring ring : rings) {
            state = ring(ring, x, y, z);
            if (state != null) return state;
        }
        if (nearCable(x, y, z)) return BLACK;
        if (stay(x, y, z)) return y % 8 == 0 ? BLACK : CHAIN;
        if (oct > radius - 4) return wall(x, y, z, oct);
        // Fallen plate and pieces of ring on the walkways.
        if (y <= 3 && walk && noise.even(x, z, 8, 10) > 0.93 && noise.hash(x, z, 11) < 1.1 - 0.35 * y) return noise.hash(x, z + 17L * y, 12) < 0.3 ? COPPER : RUBBLE;
        // Thin chains hanging out of the dark.
        double chain = noise.hash(x, z, 13);
        if (chain < 0.012 && y > high - 3 - noise.hash(x, z, 14) * high * 0.4) return CHAIN;
        return AIR;
    }

    /** The inside face of the chamber: great ribs at the eight corners, a gallery ledge, and between them banks of memory. */
    private BlockState wall(int x, int y, int z, double oct) {
        double turn = Math.atan2(z, x), corner = Math.abs(Math.IEEEremainder(turn - Math.PI / 8, Math.PI / 4)) * Math.hypot(x, z);
        double depth = radius - oct, lean = 1.2 + 2.6 * Math.pow(Math.max(0, (y - high * 0.6) / (high * 0.4)), 2);
        if (corner < 2.6) return depth <= lean + 1 ? (corner < 0.9 && y % 6 < 2 && depth > lean ? noise.hash(x, y, 15) < 0.05 ? DIM : DEAD : BLACK) : AIR;
        if (depth > 1) return depth <= 2 && y <= high - 2 ? Greeble.shell(noise, x, y, z) : AIR;
        // Which face of the eight, and how far along it.
        int face = Math.floorMod((int) Math.round(turn / (Math.PI / 4)), 8);
        double fa = face * Math.PI / 4;
        int along = (int) Math.floor(-x * Math.sin(fa) + z * Math.cos(fa) + 1000.5), cell = Math.floorDiv(along, 7), row = Math.floorDiv(y, 6);
        int a = Math.floorMod(along, 7), b = Math.floorMod(y, 6);
        if (a == 0 || b == 0) return b == 0 ? PLATE : BLACK;
        double kind = noise.hash(cell + 64L * face, row, 16), q = noise.hash(x + 131L * y, z, 17);
        if (kind < 0.34) {
            // Memory: rows of small lamps, most of them out.
            if (b % 2 == 0 || a % 2 == 0) return TILES;
            double live = noise.hash(cell + 64L * face, row, 18);
            return q < (live - 0.8) * 0.3 ? DIM : DEAD;
        }
        if (kind < 0.55) return b == 2 || b == 4 && a > 2 || a == 3 && b < 4 ? COPPER2 : TILES;
        if (kind < 0.68) return b % 2 == 0 ? GRATE : SMOOTH;
        if (kind < 0.75) return q < 0.55 ? RUBBLE : CRACKED;
        return a == 1 || a == 6 ? PLATE : TUFF;
    }

    /** The core: a chamfered block hung on the spine, hollow, with one door, lit seams, and the heart inside. */
    private BlockState core(int x, int y, int z) {
        int dy = y - mid, a = Math.abs(x), b = Math.abs(dy), c = Math.abs(z);
        if (a > core || b > core || c > core) return null;
        int edge = a + b + c - Math.min(a, Math.min(b, c));
        if (edge > core * 2 - 3) return null;
        boolean shell = Math.max(a, Math.max(b, c)) >= core - 1 || edge >= core * 2 - 4;
        if (shell) {
            int u = x * door.getStepX() + z * door.getStepZ(), v = -x * door.getStepZ() + z * door.getStepX();
            if (u >= core - 2 && Math.abs(v) <= 1 && dy >= -core + 2 && dy <= -core + 4) return AIR;
            // The hatch the spine's ladder comes down through.
            if (dy >= core - 1 && x >= 2 && x <= 3 && z == 0) return x == 2 ? Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST) : AIR;
            boolean seam = Math.min(a, Math.min(b, c)) == 0 || (a == core - 3 || c == core - 3) && b == core;
            if (seam) return noise.hash(x + 131L * y, z, 19) < 0.1 ? BRIGHT : DEAD;
            if (edge >= core * 2 - 4) return COPPER;
            return noise.hash(x + 131L * y, z, 20) < 0.14 ? PLATE : BLACK;
        }
        if (dy <= -core + 1) return (a + c) % 3 == 0 ? COPPER : PLATE;
        if (x == 2 && z == 0) return Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST);
        double heart = Math.sqrt(x * x + (dy + 1) * (dy + 1) + z * z), size = Math.min(3.4, core * 0.4);
        // What the ladder is fixed to.
        if (x == 1 && z == 0 && heart >= size || a <= 1 && c <= 1 && dy >= core - 3) return PIPE;
        if (x == 0 && z == 0 && dy > 1) return CHAIN;
        if (heart < size - 1) return heart < size - 2 ? DIM : HEART;
        if (heart < size) return GLASS;
        if (a <= 1 && c <= 1 && dy < -1) return BLACK;
        return AIR;
    }

    /** A ledge round the wall at the height of the core's door, a bridge from it to the door, and a ladder up to both. */
    private BlockState bridge(int x, int y, int z, double oct) {
        int floor = mid - core + 1;
        int u = x * door.getStepX() + z * door.getStepZ(), v = -x * door.getStepZ() + z * door.getStepX();
        boolean bridge = u >= core && oct <= radius - 3 && Math.abs(v) <= 2, ledge = oct > radius - 4 && oct <= radius;
        // A stair to walk up, beside the bridge's end.
        BlockState stair = stair(u - (radius - 10), y, v - 4, floor);
        if (stair != null) return stair;
        // The landing from its head to the bridge; and the bridge's way is clear, rings and all.
        if (y == floor && v == 3 && Math.abs(u - (radius - 8)) <= 1) return PLATE;
        if (u >= core && oct <= radius - 3 && Math.abs(v) <= 1 && y > floor && y <= floor + 3) return AIR;
        if (y == floor && (bridge || ledge)) {
            // Holes, none wider than a jump.
            if (bridge && Math.abs(v) < 2 && u > core + 1 && Math.floorMod(u, 9) < 2 && noise.hash(u / 9, v, 21) < 0.55) return AIR;
            return bridge ? (Math.abs(v) == 2 ? BLACK : GRATE) : noise.hash(x, z, 22) < 0.1 ? AIR : PLATE;
        }
        if (bridge && Math.abs(v) == 2 && y == floor + 1 && Math.floorMod(u, 4) == 0) return CHAIN;
        // Piers down into the pool.
        if (bridge && y < floor && Math.floorMod(u, 12) == 5 && Math.abs(v) <= 1) return BRICKS;
        return null;
    }

    /** A square stair round a post, five blocks across, rising half a block a step: p, q from its corner. */
    private BlockState stair(int p, int y, int q, int floor) {
        if (p < 0 || p > 4 || q < 0 || q > 4 || y < 1 || y > floor + 2) return null;
        boolean rim = p == 0 || p == 4 || q == 0 || q == 4;
        // The steps are let into the post they wind round.
        if (!rim) return y > floor ? AIR : p == 1 && q == 2 && y % 10 == 5 ? DIM : PIPE;
        // Where along the rim, 0 to 15 round; each turn climbs eight blocks.
        // Turned so that the top step comes out in the middle of the side that faces the bridge.
        int step = Math.floorMod((q == 0 ? p : p == 4 ? 4 + q : q == 4 ? 12 - p : 16 - q) - (2 - (2 * floor - 2)), 16);
        for (int half = step; half <= 2 * floor - 2; half += 16) {
            if (y == half / 2 + 1) return half == 2 * floor - 2 ? PLATE : Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, half % 2 == 0 ? SlabType.BOTTOM : SlabType.TOP);
        }
        return AIR;
    }

    private BlockState ring(Ring ring, int x, int y, int z) {
        double dy = y - mid, off = x * ring.nx + dy * ring.ny + z * ring.nz;
        if (Math.abs(off) > 1.7) return null;
        double px = x - off * ring.nx, py = dy - off * ring.ny, pz = z - off * ring.nz;
        double out = Math.sqrt(px * px + py * py + pz * pz) - ring.radius;
        if (Math.abs(out) > 1.9) return null;
        double along = (px * -ring.uz + pz * ring.ux), across = px * ring.ux * ring.ny + pz * ring.uz * ring.ny - py * Math.hypot(ring.nx, ring.nz);
        double turn = Math.atan2(along, across);
        if (ring.gap > 0 && Math.abs(Math.IEEEremainder(turn - ring.gapAt, 2 * Math.PI)) < ring.gap / 2) return null;
        int tooth = Math.floorMod((int) Math.floor(turn * ring.radius / 3), 6);
        if (Math.abs(out) < 0.7 && Math.abs(off) > 0.8) return tooth == 0 ? noise.hash(x, z, 23) < 0.08 ? LIT : DEAD : COPPER2;
        return tooth < 2 ? BLACK : COPPER;
    }

    /** Whether one of the chains that hold up the rings from the ceiling passes here. */
    private boolean stay(int x, int y, int z) {
        for (int[] s : stays) if (s[0] == x && s[1] == z && y > s[2] - 2) return true;
        return false;
    }

    /** Three to six chains to each ring, none where the ring has broken away. */
    private void hang() {
        for (int i = 0; i < rings.size(); i++) {
            Ring ring = rings.get(i);
            int count = 3 + (int) (noise.hash(i, 0, 40) * 4);
            for (int k = 0; k < count; k++) {
                double a = 2 * Math.PI * (k + noise.hash(i, k, 41) * 0.6) / count, x = Math.cos(a), z = Math.sin(a), y = -(x * ring.nx + z * ring.nz) / ring.ny;
                double far = ring.radius / Math.sqrt(1 + y * y);
                x *= far; y *= far; z *= far;
                double turn = Math.atan2(x * -ring.uz + z * ring.ux, x * ring.ux * ring.ny + z * ring.uz * ring.ny - y * Math.hypot(ring.nx, ring.nz));
                if (ring.gap > 0 && Math.abs(Math.IEEEremainder(turn - ring.gapAt, 2 * Math.PI)) < ring.gap / 2 + 0.1) continue;
                stays.add(new int[]{(int) Math.round(x), (int) Math.round(z), (int) Math.round(mid + y)});
            }
        }
    }

    private boolean nearCable(int x, int y, int z) {
        for (Cable cable : cables) {
            double[] p = cable.points;
            for (int i = 0; i + 5 < p.length; i += 3) {
                double ax = p[i], ay = p[i + 1], az = p[i + 2], bx = p[i + 3] - ax, by = p[i + 4] - ay, bz = p[i + 5] - az;
                double t = Math.clamp(((x - ax) * bx + (y - ay) * by + (z - az) * bz) / (bx * bx + by * by + bz * bz), 0, 1);
                double ex = x - ax - t * bx, ey = y - ay - t * by, ez = z - az - t * bz;
                if (ex * ex + ey * ey + ez * ez < 0.9) return true;
            }
        }
        return false;
    }
}
