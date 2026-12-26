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
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SculkShriekerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * A dead computer the size of a cathedral, under a great city: what an ancient city is here. An eight-sided chamber with
 * the core hung in the middle of it from a spine and cables, inside tilted rings, over a coolant pool; halls of tall
 * logic stacks running off it; a trunk that climbs toward the city; and sculk eating it like a rot. Every size, which
 * halls there are, how the rings lie, which lamps still burn, what has fallen and where the rot took hold are the seed's.
 *
 * <p>{@link #at} is a pure function of the place, so any cube can be written alone. Heights are blocks above the chamber
 * floor; x and z are blocks from the chamber's middle.
 */
public final class Mind {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), TILES = Blocks.DEEPSLATE_TILES.defaultBlockState(),
            CRACKED = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState(), PLATE = Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
            BRICKS = Blocks.DEEPSLATE_BRICKS.defaultBlockState(), BLACK = Blocks.POLISHED_BLACKSTONE.defaultBlockState(),
            SMOOTH = Blocks.SMOOTH_BASALT.defaultBlockState(), RUBBLE = Blocks.COBBLED_DEEPSLATE.defaultBlockState(), TUFF = Blocks.POLISHED_TUFF.defaultBlockState(),
            COPPER = named("waxed_oxidized_cut_copper"), COPPER2 = named("waxed_weathered_cut_copper"), PIPE = named("waxed_oxidized_copper"),
            GRATE = named("waxed_oxidized_copper_grate"), CHAIN = named("iron_chain"), GLASS = Blocks.TINTED_GLASS.defaultBlockState(),
            WATER = Blocks.WATER.defaultBlockState(), DIM = lamp("waxed_oxidized_copper_bulb"), LIT = lamp("waxed_weathered_copper_bulb"),
            BRIGHT = lamp("waxed_exposed_copper_bulb"), DEAD = named("waxed_oxidized_copper_bulb"), HEART = Blocks.CRYING_OBSIDIAN.defaultBlockState(),
            BEAD = Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState(), SCULK = Blocks.SCULK.defaultBlockState(), SENSOR = Blocks.SCULK_SENSOR.defaultBlockState(),
            SHRIEKER = Blocks.SCULK_SHRIEKER.defaultBlockState().setValue(SculkShriekerBlock.CAN_SUMMON, true), CATALYST = Blocks.SCULK_CATALYST.defaultBlockState(),
            CHEST = Blocks.CHEST.defaultBlockState(), BARREL = Blocks.BARREL.defaultBlockState();

    private static BlockState named(String name) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState(); }
    private static BlockState lamp(String name) { return named(name).setValue(BlockStateProperties.LIT, true); }

    /** Something with contents: {@code machine} holds a thinking machine, the others vanilla's ancient city loot. */
    public record Cache(int x, int y, int z, boolean machine) {}

    private record Ring(double radius, double nx, double ny, double nz, double ux, double uz, double gapAt, double gap) {}
    /** A hall off the chamber: which way it runs, how long, half its width, its height. */
    private record Hall(Direction way, int length, int wide, int high) {}
    private record Cable(double[] points) {}

    private final long seed;
    private final Noise noise;
    /** Half the chamber's width, its height, half the core's width, the height of the core's middle, the top of the trunk. */
    final int radius, high, core, mid, top;
    private final List<Ring> rings = new ArrayList<>();
    private final List<Hall> halls = new ArrayList<>();
    private final List<Cable> cables = new ArrayList<>();
    private final List<Cache> caches = new ArrayList<>();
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
        int skip = r.nextInt(3) == 0 ? r.nextInt(4) : -1, far = 0;
        for (int i = 0; i < 4; i++) {
            if (i == skip) continue;
            Hall hall = new Hall(Direction.from2DDataValue(i), 45 + r.nextInt(65), 9 + r.nextInt(5), 16 + r.nextInt(10));
            halls.add(hall);
            far = Math.max(far, hall.length);
        }
        reach = radius + far + 4;
        int strands = 7 + r.nextInt(7);
        for (int i = 0; i < strands; i++) {
            double a = 2 * Math.PI * (i + r.nextDouble() * 0.7) / strands, b = a + r.nextDouble() * 0.6 - 0.3;
            double[] from = {Math.cos(a) * (radius - 2), high * (0.62 + 0.36 * r.nextDouble()), Math.sin(a) * (radius - 2)};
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
        for (Hall hall : halls) {
            int chests = 1 + r.nextInt(3);
            for (int i = 0; i < chests; i++) {
                int u = radius + 9 + 6 * r.nextInt(Math.max(1, (hall.length - 16) / 6)), v = (r.nextBoolean() ? 1 : -1) * (hall.wide - 2);
                Direction w = hall.way;
                // Between two rows of stacks, against the wall.
                u = u - Math.floorMod(u, 6) + 3;
                caches.add(new Cache(w.getStepX() * u - w.getStepZ() * v, 1, w.getStepZ() * u + w.getStepX() * v, false));
            }
        }
    }

    /** How far from the middle, along x or z, anything of it lies. */
    public int reach() { return reach; }
    public int height() { return high; }
    public int trunkTop() { return top; }
    public List<Cache> caches() { return caches; }

    /** Whether anything of it may stand in a square of columns, bounds included. */
    public boolean touches(int x0, int z0, int x1, int z1) {
        if (x0 <= radius + 3 && x1 >= -radius - 3 && z0 <= radius + 3 && z1 >= -radius - 3) return true;
        for (Hall hall : halls) {
            int ex = hall.way.getStepX() * (radius + hall.length + 4), ez = hall.way.getStepZ() * (radius + hall.length + 4), w = hall.wide + 3;
            if (x0 <= Math.max(0, ex) + w && x1 >= Math.min(0, ex) - w && z0 <= Math.max(0, ez) + w && z1 >= Math.min(0, ez) - w) return true;
        }
        return false;
    }

    /** The block at a place, or null to leave what the land has there. */
    public BlockState at(int x, int y, int z) {
        for (Cache c : caches) if (c.x == x && c.y == y && c.z == z) return c.machine ? BARREL : CHEST;
        BlockState state = built(x, y, z);
        if (state == null) return null;
        return rot(x, y, z, state);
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
        return blot(x, y, z, 17, 3) + 0.4 * blot(x, y, z, 5, 4) - 0.36 + 0.22 * Math.max(0, 1 - y / 20.0) + 0.3 * Math.clamp((far - radius) / 60, 0, 1)
                - (Math.max(far, Math.abs(y - mid)) < core + 2 ? 0.35 : 0);
    }

    private BlockState rot(int x, int y, int z, BlockState state) {
        if (state == WATER) return state;
        if (state.isAir()) {
            // What grows on a rotted floor.
            if (taken(x, y - 1, z) <= 0.04) return state;
            BlockState under = built(x, y - 1, z);
            if (under == null || !under.canOcclude()) return state;
            double q = noise.hash(x + 131L * y, z, 5);
            return q < 0.002 ? SHRIEKER : q < 0.035 ? SENSOR : state;
        }
        if (!state.canOcclude() || state == DIM || state == LIT || state == BRIGHT || taken(x, y, z) <= 0) return state;
        // Only what shows.
        for (Direction d : Direction.values()) {
            BlockState next = built(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
            if (next != null && !next.canOcclude()) return noise.hash(x + 131L * y, z, 6) < 0.006 ? CATALYST : SCULK;
        }
        return state;
    }

    // The machine --------------------------------------------------------------------------------

    private BlockState built(int x, int y, int z) {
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
            BlockState hall = y >= 1 && oct > radius - 1 ? mouth(x, y, z) : null;
            if (hall != null) return hall;
            return chamber(x, y, z, oct);
        }
        for (Hall hall : halls) {
            BlockState state = hall(hall, x, y, z);
            if (state != null) return state;
        }
        return null;
    }

    private static double octagon(double x, double z) {
        double a = Math.abs(x), b = Math.abs(z);
        return Math.max(Math.max(a, b), (a + b) * 0.7071);
    }

    /** Whether a place in the chamber's wall is the way into a hall: its block if so. */
    private BlockState mouth(int x, int y, int z) {
        for (Hall hall : halls) {
            Direction w = hall.way;
            int u = x * w.getStepX() + z * w.getStepZ(), v = -x * w.getStepZ() + z * w.getStepX();
            if (u <= 0) continue;
            int wide = hall.wide - 3, tall = hall.high - 5;
            if (Math.abs(v) <= wide && y <= tall) return AIR;
            if (Math.abs(v) <= wide + 2 && y <= tall + 2) return y > tall && Math.floorMod(v, 4) == 0 ? LIT : BLACK;
        }
        return null;
    }

    private BlockState chamber(int x, int y, int z, double oct) {
        if (y < -3) return TILES;
        if (oct > radius || y > high) return noise.hash(x + 7919L * y, z, 7) < 0.2 ? CRACKED : BRICKS;
        // The coolant pool: walkways cross it, and a rim runs round it.
        boolean walk = Math.floorMod(x, 11) <= 1 || Math.floorMod(z, 11) <= 1 || oct > radius - 6 || Math.abs(x) <= 3 || Math.abs(z) <= 3;
        if (y <= 0) {
            if (walk) return y == 0 ? (noise.hash(x, z, 8) < 0.12 ? GRATE : PLATE) : y == -3 || Math.floorMod(x, 11) == 0 && Math.floorMod(z, 11) == 0 ? BRICKS : WATER;
            if (y == -3) return noise.hash(x, z, 9) < 0.007 ? LIT : SMOOTH;
            return WATER;
        }
        BlockState state = core(x, y, z);
        if (state != null) return state;
        state = bridge(x, y, z, oct);
        if (state != null) return state;
        for (Ring ring : rings) {
            state = ring(ring, x, y, z);
            if (state != null) return state;
        }
        if (nearCable(x, y, z)) return BLACK;
        if (oct > radius - 4) return wall(x, y, z, oct);
        // Fallen plate and pieces of ring on the walkways.
        if (y <= 3 && walk && noise.even(x, z, 8, 10) > 0.93 && noise.hash(x + 31L * y, z, 11) < 1.1 - 0.35 * y) return noise.hash(x, z + 17L * y, 12) < 0.3 ? COPPER : RUBBLE;
        // Thin chains hanging out of the dark.
        double chain = noise.hash(x, z, 13);
        if (chain < 0.012 && y > high - 3 - noise.hash(x, z, 14) * high * 0.4) return CHAIN;
        return AIR;
    }

    /** The inside face of the chamber: great ribs at the eight corners, a gallery ledge, and between them banks of memory. */
    private BlockState wall(int x, int y, int z, double oct) {
        double turn = Math.atan2(z, x), corner = Math.abs(Math.IEEEremainder(turn - Math.PI / 8, Math.PI / 4)) * Math.hypot(x, z);
        double depth = radius - oct, lean = 1.2 + 2.6 * Math.pow(Math.max(0, (y - high * 0.6) / (high * 0.4)), 2);
        if (corner < 2.6) return depth <= lean + 1 ? (corner < 0.9 && y % 6 < 2 && depth > lean ? noise.hash(x, y, 15) < 0.45 ? DIM : DEAD : BLACK) : AIR;
        if (depth > 1) return AIR;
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
            return q < live * live * 0.7 ? (q < 0.04 ? LIT : DIM) : DEAD;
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
            if (u >= core - 1 && Math.abs(v) <= 1 && dy >= -core + 2 && dy <= -core + 4) return AIR;
            // The hatch the spine's ladder comes down through.
            if (dy >= core - 1 && x >= 2 && x <= 3 && z == 0) return x == 2 ? Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST) : AIR;
            boolean seam = Math.min(a, Math.min(b, c)) == 0 || (a == core - 3 || c == core - 3) && b == core;
            if (seam) return noise.hash(x + 131L * y, z, 19) < 0.62 ? BRIGHT : DEAD;
            if (edge >= core * 2 - 4) return COPPER;
            return noise.hash(x + 131L * y, z, 20) < 0.14 ? PLATE : BLACK;
        }
        if (dy <= -core + 1) return (a + c) % 3 == 0 ? COPPER : PLATE;
        if (x == 2 && z == 0) return Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST);
        if (a <= 1 && c <= 1 && dy >= core - 3) return PIPE;
        if (x == 0 && z == 0 && dy > 1) return CHAIN;
        double heart = Math.sqrt(x * x + (dy + 1) * (dy + 1) + z * z), size = Math.min(3.4, core * 0.4);
        if (heart < size - 1) return heart < size - 2 ? BEAD : HEART;
        if (heart < size) return GLASS;
        if (a <= 1 && c <= 1 && dy < -1) return BLACK;
        return AIR;
    }

    /** A ledge round the wall at the height of the core's door, a bridge from it to the door, and a ladder up to both. */
    private BlockState bridge(int x, int y, int z, double oct) {
        int floor = mid - core + 1;
        int u = x * door.getStepX() + z * door.getStepZ(), v = -x * door.getStepZ() + z * door.getStepX();
        boolean bridge = u >= core && oct <= radius - 3 && Math.abs(v) <= 2, ledge = oct > radius - 4 && oct <= radius;
        // The way up stands beside the bridge's end.
        if (v == 4 && y <= floor + 1 && y >= 1) {
            if (u == radius - 4) return Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, door.getOpposite());
            if (u == radius - 3) return PIPE;
        }
        if (y == floor && (bridge || ledge)) {
            if (u == radius - 4 && v == 4) return null;
            // Holes, none wider than a jump.
            if (bridge && u > core + 1 && Math.floorMod(u, 9) < 2 && noise.hash(u / 9, v, 21) < 0.55) return AIR;
            return bridge ? (Math.abs(v) == 2 ? BLACK : GRATE) : noise.hash(x, z, 22) < 0.1 ? AIR : PLATE;
        }
        if (bridge && Math.abs(v) == 2 && y == floor + 1 && Math.floorMod(u, 4) == 0) return CHAIN;
        // Piers down into the pool.
        if (bridge && y < floor && Math.floorMod(u, 12) == 5 && Math.abs(v) <= 1) return BRICKS;
        return null;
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
        if (Math.abs(out) < 0.7 && Math.abs(off) > 0.8) return tooth == 0 ? noise.hash(x, z, 23) < 0.6 ? LIT : DEAD : COPPER2;
        return tooth < 2 ? BLACK : COPPER;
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

    /** A hall of stacks: tall slabs of logic in two banks with an aisle between, some fallen, the far end come down. */
    private BlockState hall(Hall hall, int x, int y, int z) {
        Direction w = hall.way;
        int u = x * w.getStepX() + z * w.getStepZ(), v = -x * w.getStepZ() + z * w.getStepX(), a = Math.abs(v);
        int end = radius + hall.length;
        if (u < radius - 3 || u > end + 3 || a > hall.wide + 2 || y < -2 || y > hall.high + 2) return null;
        // A vault: the walls lean together over the top third.
        double roof = hall.high - Math.max(0, a - hall.wide * 0.4) * 0.55;
        if (y <= 0) return y < 0 ? TILES : a <= 2 ? (noise.hash(x, z, 24) < 0.25 ? GRATE : PLATE) : noise.hash(x, z, 25) < 0.15 ? CRACKED : TILES;
        if (a > hall.wide || y > roof || u > end) {
            if (Math.floorMod(u, 12) == 0 && a == hall.wide + 1 && y % 3 == 0) return noise.hash(u, y, 26) < 0.3 ? DIM : BLACK;
            return noise.hash(x + 131L * y, z, 27) < 0.2 ? CRACKED : BRICKS;
        }
        // The roof has come down at the far end.
        double fall = (u - (end - 20)) / 20.0;
        if (fall > 0 && y < fall * fall * hall.high * 1.1 + 2.5 * noise.at(x + y, z, 5, 28)) return noise.hash(x + 31L * y, z, 29) < 0.15 ? TILES : RUBBLE;
        // Ribs and the cable tray.
        if (Math.floorMod(u, 12) == 0 && (a == hall.wide || y > roof - 1.5)) return BLACK;
        if (a <= 1 && y == (int) roof - 3) return a == 0 ? PIPE : GRATE;
        if (a == 1 && y > (int) roof - 3 && Math.floorMod(u, 6) == 0) return CHAIN;
        int row = Math.floorDiv(u, 6), deep = Math.floorMod(u, 6);
        if (u > radius + 3 && a >= 3 && a <= hall.wide - 1) {
            int side = v < 0 ? 0 : 1;
            double fate = noise.hash(row, side + 2 * w.get2DDataValue(), 30);
            int tall = (int) (hall.high * (0.45 + 0.35 * noise.hash(row, side + 2 * w.get2DDataValue(), 31)));
            if (fate < 0.14) {
                // Toppled: a stump, and the rest lying across the gap to the next row.
                if (deep <= 1 && y <= 2 + noise.hash(x, z, 32) * 2) return PLATE;
                if (deep >= 2 && y <= 1 + (noise.hash(x, z, 33) < 0.4 ? 1 : 0)) return noise.hash(x, z, 34) < 0.3 ? RUBBLE : BLACK;
                return AIR;
            }
            if (deep <= 1 && y <= tall) {
                if (y == tall || a == 3 || a == hall.wide - 1) return PLATE;
                if (y % 3 == 0) return COPPER2;
                double q = noise.hash(x + 131L * y, z, 35), live = noise.hash(row, side + 2 * w.get2DDataValue(), 36);
                if (q < live * live * live * 0.5) return q < 0.02 ? LIT : DIM;
                return q > 0.93 ? DEAD : BLACK;
            }
        }
        if (noise.hash(x, z, 37) < 0.006 && y > roof - 2 - noise.hash(x, z, 38) * 8) return CHAIN;
        return AIR;
    }
}
