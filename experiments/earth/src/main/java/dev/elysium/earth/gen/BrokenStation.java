package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The warp station the fallen tether tore away from. It is the same building as the working ones, long dead: the shaft is
 * sheared off on a slant, its floors lie open to the sky, and the upper part with its arms fell to one side and lies there
 * in two pieces, half sunk. Nothing in it is lit, moves or holds anything.
 */
final class BrokenStation {
    /** The plan of a working station: a block by its place across, up and along, null for none. */
    interface Plan { BlockState at(int u, int h, int w); }

    private static final BlockState MOSS = Blocks.MOSS_BLOCK.defaultBlockState(), DIRT = Blocks.COARSE_DIRT.defaultBlockState(), RUBBLE = Blocks.COBBLED_DEEPSLATE.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState();
    /** The level ground about the shaft, and over how many blocks it runs out. */
    private static final int PAD = 64, SKIRT = 40;
    /** Half the breadth of the levelled strip under the fallen part. */
    private static final int BED = 44;

    final int x, z, base;
    /** Where the fallen part starts and which way it points, and how high it lies. */
    private final double fallX, fallZ, fall, length;
    private final int bed;
    /** Blocks by cube, each {@code (y * 16 + z) * 16 + x}. */
    private final Map<Long, BlockState[]> cubes = new HashMap<>();
    private final Map<Long, Integer> tops = new HashMap<>();
    private final ConcurrentHashMap<Integer, Map<Long, BlockState>> coarse = new ConcurrentHashMap<>();
    private final long seed;
    final int west, east, north, south;
    private int highest = Integer.MIN_VALUE, lowest = Integer.MAX_VALUE;

    /**
     * @param side blocks along each side of the plan, {@code tall} its height and {@code sunk} how much of that is underground
     * @param away direction the tether left in, in radians: the top did not fall that way
     */
    BrokenStation(int x, int z, long seed, Plan plan, int side, int tall, int sunk, double away, DoubleBinaryOperator land, Decay decay) {
        this.x = x; this.z = z; this.seed = seed;
        RandomSource r = RandomSource.create(seed);
        base = middle(land, x, z, PAD);
        double cut = 84 + 50 * r.nextDouble(), lean = r.nextDouble() * 2 * Math.PI, slope = 0.35 + 0.45 * r.nextDouble();
        length = tall - sunk - cut;
        // The most level of some ways to fall, none of them along the tether.
        double best = 1e18, way = 0;
        for (int n = 0; n < 14; n++) {
            double turn = away + Math.PI / 3 + r.nextDouble() * 4 * Math.PI / 3, rough = 0;
            for (int k = 1; k <= 6; k++) rough += Math.abs(land.applyAsDouble(x + Math.cos(turn) * (70 + length * k / 6), z + Math.sin(turn) * (70 + length * k / 6)) - base);
            if (rough < best) { best = rough; way = turn; }
        }
        fall = way;
        fallX = x + Math.cos(fall) * 78; fallZ = z + Math.sin(fall) * 78;
        bed = middle(land, fallX + Math.cos(fall) * length / 2, fallZ + Math.sin(fall) * length / 2, 60);
        double half = side / 2.0;
        // What still stands.
        for (int h = 0; h < tall; h++) for (int u = 0; u < side; u++) for (int w = 0; w < side; w++) {
            double du = u - half, dw = w - half, up = h - sunk;
            if (up > cut + 60) continue;
            // The break slants, and is ragged on two scales.
            double at = cut + slope * (du * Math.cos(lean) + dw * Math.sin(lean)) + 16 * (noise(u, h, w, 19) - 0.5) + 7 * (noise(u, h, w, 5) - 0.5);
            if (up > at) continue;
            // Bites out of the walls, more and larger towards the break.
            if (up > 6 && noise(u + 500, h, w, 23) > 0.80 - 0.16 * Math.max(0, up / cut)) continue;
            BlockState s = dead(plan.at(u, h, w));
            // The working station's own yard ends in straight edges; this one has gone back to the land.
            if (s != null && Math.abs(up) < 4 && Math.hypot(du, dw) > 34 && (s.is(BlockTags.DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.PACKED_MUD) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.COBBLESTONE) || s.is(Blocks.PODZOL) || s.is(Blocks.GRASS_BLOCK))) continue;
            if (s != null) set(x + u - side / 2, base + (int) up, z + w - side / 2, s);
        }
        // The fallen part, in two pieces that parted as they hit.
        double broke = length * (0.36 + 0.2 * r.nextDouble()), roll = r.nextDouble() * Math.PI / 2, sunkIn = 0.22 + 0.14 * r.nextDouble(), bent = (r.nextBoolean() ? 1 : -1) * (0.10 + 0.16 * r.nextDouble());
        lay(plan, side, tall, sunk + cut, sunk + cut + broke, fallX, fallZ, fall, roll, sunkIn);
        double gap = 9 + 9 * r.nextDouble();
        lay(plan, side, tall, sunk + cut + broke, tall, fallX + Math.cos(fall) * (broke + gap), fallZ + Math.sin(fall) * (broke + gap), fall + bent, roll + 0.3 * (r.nextDouble() - 0.5), sunkIn + 0.05);
        heaps(r);
        clean();
        grow(decay);
        int w = Integer.MAX_VALUE, e = Integer.MIN_VALUE, n = w, so = e;
        for (long key : cubes.keySet()) {
            int cx = BlockPos.getX(key) << 4, cz = BlockPos.getZ(key) << 4;
            w = Math.min(w, cx); e = Math.max(e, cx + 15); n = Math.min(n, cz); so = Math.max(so, cz + 15);
        }
        west = w; east = e; north = n; south = so;
        cubes.forEach((key, cube) -> {
            for (int i = 0; i < 4096; i++) if (cube[i] != null) {
                int y = (BlockPos.getY(key) << 4) + (i >> 8);
                highest = Math.max(highest, y); lowest = Math.min(lowest, y);
                if (cube[i].canOcclude()) tops.merge(BlockPos.asLong((BlockPos.getX(key) << 4) + (i & 15), 0, (BlockPos.getZ(key) << 4) + (i >> 4 & 15)), y, Math::max);
            }
        });
    }

    private static int middle(DoubleBinaryOperator land, double x, double z, double reach) {
        double[] h = new double[49];
        for (int k = 0; k < 49; k++) h[k] = land.applyAsDouble(x + (k % 7 - 3) * reach / 3, z + (k / 7 - 3) * reach / 3);
        java.util.Arrays.sort(h);
        return (int) Math.round(h[24]);
    }

    /** What a block of the working station has come to: air, lights, doors and stores are gone, and what is left is dull. */
    private static BlockState dead(BlockState s) {
        if (s == null || s.isAir() || !s.getFluidState().isEmpty() || s.getLightEmission() > 0 || s.is(Blocks.END_PORTAL_FRAME) || s.is(Blocks.BEACON) || s.is(Blocks.CHEST) || s.is(Blocks.BARREL) || s.is(Blocks.LANTERN)
                || s.is(Blocks.LEVER) || s.is(Blocks.LADDER) || s.is(Blocks.IRON_BLOCK) || s.is(Blocks.IRON_DOOR)) return null;
        // Chains, panes, signs, plants and other thin things have not lasted.
        return s.isSolidRender() || s.canOcclude() && s.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(net.minecraft.core.Direction.Axis.Y) > 0.4 ? s : null;
    }

    /** Lays the plan's floors from {@code from} to {@code to} on their side, their lower end at a place and their top pointing along {@code turn}. */
    private void lay(Plan plan, int side, int tall, double from, double to, double ox, double oz, double turn, double roll, double sunk) {
        double c = Math.cos(turn), s = Math.sin(turn), cr = Math.cos(roll), sr = Math.sin(roll), half = side / 2.0, reach = to - from + 8;
        // How wide it is where it rests: its middle lies that far over the ground, less what sank in.
        double wide = 0;
        for (int h = (int) from; h < Math.min(tall, to); h += 3) for (int u = 0; u < side; u += 2) for (int w = 0; w < side; w += 2)
            if (dead(plan.at(u, h, w)) != null) wide = Math.max(wide, Math.min(34, Math.abs((u - half) * sr + (w - half) * cr)));
        double middle = bed + wide * (1 - 2 * sunk);
        int box = (int) (reach + side);
        for (int px = (int) ox - box; px <= ox + box; px++) for (int pz = (int) oz - box; pz <= oz + box; pz++) {
            double along = (px + 0.5 - ox) * c + (pz + 0.5 - oz) * s, across = (pz + 0.5 - oz) * c - (px + 0.5 - ox) * s;
            if (along < -8 || along > reach || Math.abs(across) > side * 0.71) continue;
            for (int py = bed - 30; py <= middle + side * 0.71; py++) {
                double up = py + 0.5 - middle, h = from + along;
                double u = across * cr + up * sr + half, w = up * cr - across * sr + half;
                // Both ends are torn.
                double torn = 13 * noise(u, h, w, 9);
                if (h < from + torn || h > to - (to < tall ? torn : 0) || h >= tall || noise(u + 900, h, w, 21) > 0.79) continue;
                BlockState state = dead(plan.at((int) Math.floor(u), (int) Math.floor(h), (int) Math.floor(w)));
                // On its side a stair or slab would face wrong; only whole blocks are kept.
                if (state != null && state.isSolidRender()) set(px, py, pz, state.getBlock().defaultBlockState());
            }
        }
    }

    /** Rubble about the foot of the shaft and where the top came down. */
    private void heaps(RandomSource r) {
        int count = 16 + r.nextInt(12);
        for (int k = 0; k < count; k++) {
            boolean there = r.nextInt(3) == 0;
            double turn = r.nextDouble() * 2 * Math.PI, far = there ? r.nextDouble() * 30 : 24 + 34 * r.nextDouble(), size = 4 + 8 * r.nextDouble() * r.nextDouble() + 2, tall = size * (0.3 + 0.3 * r.nextDouble());
            double hx = (there ? fallX : x) + Math.cos(turn) * far, hz = (there ? fallZ : z) + Math.sin(turn) * far;
            int floor = there ? bed : base;
            for (int px = (int) (hx - size); px <= hx + size; px++) for (int pz = (int) (hz - size); pz <= hz + size; pz++) {
                double d = Math.hypot(px - hx, pz - hz) / size * (0.75 + 0.6 * noise(px, k, pz, 4));
                int top = (int) Math.round(tall * (1 - d));
                for (int py = floor - 3; d < 1 && py <= floor + top; py++) if (get(px, py, pz) == null) set(px, py, pz, noise(px, py, pz, 3) > 0.6 ? GRAVEL : RUBBLE);
            }
        }
    }

    /** Takes away whatever no chain of touching faces holds to the ground. A packed place has only 12 bits for its height, so heights count from the base. */
    private void clean() {
        LongOpenHashSet held = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        cubes.forEach((key, cube) -> {
            for (int i = 0; i < 4096; i++) if (cube[i] != null) {
                int px = (BlockPos.getX(key) << 4) + (i & 15), py = (BlockPos.getY(key) << 4) + (i >> 8), pz = (BlockPos.getZ(key) << 4) + (i >> 4 & 15);
                if (py < Math.round(level(px, pz, Double.NEGATIVE_INFINITY)) && held.add(BlockPos.asLong(px, py - base, pz))) queue.enqueue(BlockPos.asLong(px, py - base, pz));
            }
        });
        while (!queue.isEmpty()) {
            long at = queue.dequeueLong();
            int px = BlockPos.getX(at), py = BlockPos.getY(at) + base, pz = BlockPos.getZ(at);
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                int qx = px + d.getStepX(), qy = py + d.getStepY(), qz = pz + d.getStepZ();
                BlockState s = get(qx, qy, qz);
                if (s == null) continue;
                // A slab or stair is held from the side or below only by something whole.
                if (!s.isSolidRender() && !get(px, py, pz).isSolidRender()) continue;
                long next = BlockPos.asLong(qx, qy - base, qz);
                if (held.add(next)) queue.enqueue(next);
            }
        }
        for (var e : cubes.entrySet()) for (int i = 0; i < 4096; i++) if (e.getValue()[i] != null
                && !held.contains(BlockPos.asLong((BlockPos.getX(e.getKey()) << 4) + (i & 15), (BlockPos.getY(e.getKey()) << 4) + (i >> 8) - base, (BlockPos.getZ(e.getKey()) << 4) + (i >> 4 & 15)))) e.getValue()[i] = null;
    }

    /** Soil on what lies open to the sky, thicker where it is damp. */
    private void grow(Decay decay) {
        Map<Long, Integer> open = new HashMap<>();
        cubes.forEach((key, cube) -> { for (int i = 0; i < 4096; i++) if (cube[i] != null)
            open.merge(BlockPos.asLong((BlockPos.getX(key) << 4) + (i & 15), 0, (BlockPos.getZ(key) << 4) + (i >> 4 & 15)), (BlockPos.getY(key) << 4) + (i >> 8), Math::max); });
        double share = 0.18 + 0.4 * decay.green();
        BlockState soil = Math.max(decay.moss(), decay.roots()) > 0.3 ? MOSS : DIRT;
        open.forEach((column, y) -> {
            int px = BlockPos.getX(column), pz = BlockPos.getZ(column);
            BlockState s = get(px, y, pz), under = get(px, y - 1, pz);
            if (s != null && under != null && s.isSolidRender() && 0.65 * noise(px, y, pz, 14) + 0.35 * noise(px, y, pz, 4) < share) set(px, y, pz, soil);
        });
    }

    // Blocks --------------------------------------------------------------------------------------

    private void set(int px, int py, int pz, BlockState s) {
        cubes.computeIfAbsent(BlockPos.asLong(px >> 4, py >> 4, pz >> 4), k -> new BlockState[4096])[((py & 15) << 4 | pz & 15) << 4 | px & 15] = s;
    }

    private BlockState get(int px, int py, int pz) {
        BlockState[] cube = cubes.get(BlockPos.asLong(px >> 4, py >> 4, pz >> 4));
        return cube == null ? null : cube[((py & 15) << 4 | pz & 15) << 4 | px & 15];
    }

    BlockState[] cube(int cx, int cy, int cz) { return cubes.get(BlockPos.asLong(cx, cy, cz)); }

    boolean near(int x0, int z0, int x1, int z1, int margin) { return west - margin <= x1 && east + margin >= x0 && north - margin <= z1 && south + margin >= z0; }
    int roof(int px, int pz) { return tops.getOrDefault(BlockPos.asLong(px, 0, pz), Built.NOTHING); }
    int top() { return highest; }

    // Its ground ----------------------------------------------------------------------------------

    /** 1 on the levelled ground about the shaft, falling to 0 over the skirt. */
    private double pad(double px, double pz) { return ease(1 - (Math.hypot(px - x, pz - z) - PAD) / SKIRT); }
    /** The same for the bed of the fallen part. */
    private double strip(double px, double pz) {
        double c = Math.cos(fall), s = Math.sin(fall), dx = px - fallX, dz = pz - fallZ, along = dx * c + dz * s, over = Math.max(0, Math.max(-along, along - length - 24));
        return ease(1 - (Math.hypot(over, dz * c - dx * s) - BED) / SKIRT);
    }
    private static double ease(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }

    double level(int px, int pz, double height) {
        double p = pad(px, pz), q = strip(px, pz);
        if (p == 0 && q == 0) return height;
        double both = Math.max(p, q), own = (base * p * p + bed * q * q) / (p * p + q * q);
        return both == 1 || height == Double.NEGATIVE_INFINITY ? both < 1 ? height : own : height + (own - height) * both;
    }

    /** How thick the woods stand, 1 as elsewhere. Its fall broke them, and little has come back on the packed ground: it can be seen whole from the edge. */
    double trees(int px, int pz) {
        double c = Math.cos(fall), t = Math.sin(fall), dx = px - fallX, dz = pz - fallZ, along = dx * c + dz * t, over = Math.max(0, Math.max(-along, along - length - 24));
        double out = Math.min(Math.hypot(px - x, pz - z) - 58, Math.hypot(over, dz * c - dx * t) - 50) + 34 * (noise(px, 0, pz, 26) - 0.5);
        return tops.containsKey(BlockPos.asLong(px, 0, pz)) || out < 0 ? 0 : out < 55 ? 0.08 + 0.5 * out / 55 : 1;
    }

    // Far off -------------------------------------------------------------------------------------

    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) {
        int v = 1 << level;
        Map<Long, BlockState> all = coarse.computeIfAbsent(level, l -> {
            Map<Long, int[]> full = new HashMap<>();
            Map<Long, BlockState> seen = new HashMap<>();
            cubes.forEach((key, cube) -> {
                for (int i = 0; i < 4096; i++) if (cube[i] != null && cube[i].canOcclude()) {
                    long at = BlockPos.asLong((BlockPos.getX(key) << 4) + (i & 15) >> l, (BlockPos.getY(key) << 4) + (i >> 8) - (base & -64) >> l, (BlockPos.getZ(key) << 4) + (i >> 4 & 15) >> l);
                    full.computeIfAbsent(at, k -> new int[1])[0]++;
                    seen.put(at, cube[i]);
                }
            });
            int need = Math.max(1, (1 << 3 * l) / 16);
            full.forEach((at, n) -> { if (n[0] < need) seen.remove(at); });
            return seen;
        });
        for (int vy = Math.max(0, Math.floorDiv(lowest - y0, v)); vy < height && y0 + vy * v <= highest; vy++) for (int vz = 0; vz < 16; vz++) for (int vx = 0; vx < 16; vx++) {
            BlockState s = all.get(BlockPos.asLong((x0 >> level) + vx, Math.floorDiv(y0 - (base & -64), v) + vy, (z0 >> level) + vz));
            if (s != null) out.set(vx, vy, vz, s);
        }
    }

    /** For checks: blocks that touch nothing whole. {@link #clean} leaves none. */
    int blocks() { int n = 0; for (BlockState[] cube : cubes.values()) for (BlockState s : cube) if (s != null) n++; return n; }

    private double hash(int a, int b, int c) {
        long h = seed + a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL + c * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
    }

    /** Smooth noise in space, 0..1. */
    private double noise(double px, double py, double pz, double size) {
        px /= size; py /= size; pz /= size;
        int i = (int) Math.floor(px), j = (int) Math.floor(py), k = (int) Math.floor(pz);
        double f = ease(px - i), g = ease(py - j), h = ease(pz - k), sum = 0;
        for (int n = 0; n < 8; n++) sum += hash(i + (n & 1), j + (n >> 1 & 1), k + (n >> 2)) * ((n & 1) == 1 ? f : 1 - f) * ((n >> 1 & 1) == 1 ? g : 1 - g) * (n >> 2 == 1 ? h : 1 - h);
        return sum;
    }
}
