package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.CubeKey;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Arrays;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Which cubes can be seen from the camera, or reached by the light of a shadow map, past the walls of others. Each cube
 * knows which of its faces its open space joins; a straight line from the camera never turns back along an axis, so a walk
 * outward from the camera's cube through those openings finds every cube one can look into. A cube that isn't known counts
 * as open: nothing is hidden by mistake, only drawn without need.
 */
final class CubeSight {
    static final boolean ON = Boolean.getBoolean("chunks3.cubes.sight"); // off until it has been timed on a Mac
    static final long OPEN = (1L << 36) - 1;
    /** Frames a cube that let more through than it does now may keep doing so, while land loads. */
    private static final int LAZY = 8;
    private static final int MOST = 1 << 20;
    private static final Direction[] SIDES = Direction.values();

    /** By cube, for each face the faces its open space joins it to: bit from * 6 + to. Open cubes aren't listed. */
    private final Long2LongOpenHashMap openings = new Long2LongOpenHashMap();
    private int opened, closed, frame;

    CubeSight() { openings.defaultReturnValue(OPEN); }

    static long openings(VisGraph graph) {
        VisibilitySet set = graph.resolve();
        long all = 0;
        for (Direction from : SIDES) for (Direction to : SIDES) if (set.visibilityBetween(from, to)) all |= 1L << from.ordinal() * 6 + to.ordinal();
        return all;
    }

    void put(long key, long now) {
        long old = now == OPEN ? openings.remove(key) : openings.put(key, now);
        if ((now & ~old) != 0) opened++;
        else if (now != old) closed++;
    }

    long of(int x, int y, int z) { return openings.get(CubeKey.pack(x, y, z)); }

    void frame() { frame++; }

    /** Most cubes looked into for {@link #enclosed}; past that the camera counts as standing in the open. */
    private static final int ROOM = 6000;
    private final Long2LongOpenHashMap room = new Long2LongOpenHashMap();
    private final LongArrayFIFOQueue next = new LongArrayFIFOQueue();

    /**
     * Whether all the camera can see ends at the walls of cubes drawn now, as in a cave or a station: the same walk as
     * {@link Walk#fromCamera}, kept to the view, that stops at the first cube not known, past which anything may show.
     */
    boolean enclosed(Vec3 camera, Frustum frustum, LongSet known) {
        int cx = (int) Math.floor(camera.x) >> 4, cy = (int) Math.floor(camera.y) >> 4, cz = (int) Math.floor(camera.z) >> 4;
        room.clear(); next.clear();
        long first = CubeKey.pack(cx, cy, cz);
        room.put(first, 64);
        next.enqueue(first);
        while (!next.isEmpty()) {
            long key = next.dequeueLong();
            if (!known.contains(key) || room.size() > ROOM) return false;
            int x = CubeKey.x(key), y = CubeKey.y(key), z = CubeKey.z(key);
            int out = Walk.out((int) room.get(key) & 63, openings.get(key), key == first);
            if (x > cx) out &= ~(1 << 4); else if (x < cx) out &= ~(1 << 5);
            if (y > cy) out &= ~(1 << 0); else if (y < cy) out &= ~(1 << 1);
            if (z > cz) out &= ~(1 << 2); else if (z < cz) out &= ~(1 << 3);
            for (Direction side : SIDES) {
                if ((out >> side.ordinal() & 1) == 0) continue;
                int i = x + side.getStepX(), j = y + side.getStepY(), k = z + side.getStepZ();
                long beside = CubeKey.pack(i, j, k), had = room.get(beside);
                if (had == 0) {
                    if (!frustum.isVisible(new AABB(i << 4, j << 4, k << 4, (i << 4) + 16, (j << 4) + 16, (k << 4) + 16))) continue;
                    next.enqueue(beside);
                }
                room.put(beside, had | 64 | 1 << (side.ordinal() ^ 1));
            }
        }
        return true;
    }

    /** The cubes one walk found. */
    final class Walk {
        private int x0, y0, z0, wide, high, deep, seenOpened = -1, seenClosed = -1, at, from = Integer.MIN_VALUE, fromY, fromZ;
        private boolean all = true;
        /** By cube, the faces it is entered by, and 64 once it is found. */
        private byte[] entered = {};
        private int[] queue = {};

        boolean found(int x, int y, int z) {
            if (all) return true;
            x -= x0; y -= y0; z -= z0;
            return x < 0 || y < 0 || z < 0 || x >= wide || y >= high || z >= deep || entered[(y * deep + z) * wide + x] != 0;
        }

        /** Whether what was found still holds; how far it reaches grows only with {@link #opened}. */
        private boolean fresh(int x, int y, int z) {
            return x == from && y == fromY && z == fromZ && seenOpened == opened && (seenClosed == closed || frame - at < LAZY);
        }

        private boolean start(int x, int y, int z, int[] box) {
            from = x; fromY = y; fromZ = z; seenOpened = opened; seenClosed = closed; at = frame;
            x0 = box[0]; y0 = box[1]; z0 = box[2]; wide = box[3] - x0 + 1; high = box[4] - y0 + 1; deep = box[5] - z0 + 1;
            all = !ON || wide <= 0 || (long) wide * high * deep > MOST;
            if (all) return false;
            int size = wide * high * deep;
            if (entered.length < size) { entered = new byte[size]; queue = new int[size]; }
            else Arrays.fill(entered, 0, size, (byte) 0);
            return true;
        }

        void everything() { all = true; from = Integer.MIN_VALUE; }

        /** @param box the lowest and highest cubes with anything to draw, as {@link CubeRenderer} has them */
        void fromCamera(Vec3 camera, java.util.function.Supplier<int[]> bounds) {
            int cx = (int) Math.floor(camera.x) >> 4, cy = (int) Math.floor(camera.y) >> 4, cz = (int) Math.floor(camera.z) >> 4;
            if (fresh(cx, cy, cz)) return;
            int[] box = bounds.get();
            // One further out, where all is open.
            box[0] = Math.min(box[0], cx) - 1; box[1] = Math.min(box[1], cy) - 1; box[2] = Math.min(box[2], cz) - 1;
            box[3] = Math.max(box[3], cx) + 1; box[4] = Math.max(box[4], cy) + 1; box[5] = Math.max(box[5], cz) + 1;
            if (!start(cx, cy, cz, box)) return;
            int head = 0, tail = 0, first = ((cy - y0) * deep + cz - z0) * wide + cx - x0;
            entered[first] = 64;
            queue[tail++] = first;
            // Each step is one further from the camera's cube, so every way into a cube is known when its turn comes.
            while (head < tail) {
                int cell = queue[head++], x = cell % wide + x0, z = cell / wide % deep + z0, y = cell / wide / deep + y0;
                long through = cell == first ? OPEN : openings.get(CubeKey.pack(x, y, z));
                int out = out(entered[cell] & 63, through, cell == first);
                if (x > cx) out &= ~(1 << 4); else if (x < cx) out &= ~(1 << 5);
                if (y > cy) out &= ~(1 << 0); else if (y < cy) out &= ~(1 << 1);
                if (z > cz) out &= ~(1 << 2); else if (z < cz) out &= ~(1 << 3);
                for (int side = 0; side < 6; side++) {
                    if ((out >> side & 1) == 0) continue;
                    int next = step(cell, x - x0, y - y0, z - z0, side);
                    if (next < 0) continue;
                    if (entered[next] == 0) queue[tail++] = next;
                    entered[next] |= (byte) (64 | 1 << (side ^ 1));
                }
            }
        }

        /** @param lx points towards the light, with its other two */
        void fromLight(float lx, float ly, float lz, java.util.function.Supplier<int[]> bounds) {
            int sx = sign(lx), sy = sign(ly), sz = sign(lz);
            if (fresh(sx, sy, sz)) return;
            int[] box = bounds.get();
            if (!start(sx, sy, sz, box)) return;
            // From the side of the light on, so that every way into a cube is known when its turn comes. Along an axis the light
            // hardly leans to, it may go both ways: then two sweeps are needed, and a third for what the second opened.
            boolean both = sx == 0 || sy == 0 || sz == 0;
            for (int sweep = 0; sweep < (both ? 4 : 1); sweep++) {
                int tx = sx != 0 ? sx : (sweep & 1) == 0 ? 1 : -1, ty = sy != 0 ? sy : (sweep & 1) == 0 ? 1 : -1, tz = sz != 0 ? sz : (sweep & 1) == 0 ? 1 : -1;
                for (int j = 0; j < high; j++) for (int k = 0; k < deep; k++) for (int i = 0; i < wide; i++) {
                    int x = tx > 0 ? wide - 1 - i : i, y = ty > 0 ? high - 1 - j : j, z = tz > 0 ? deep - 1 - k : k, cell = (y * deep + z) * wide + x;
                    // The light comes in from outside on the sides that face it.
                    int in = entered[cell] & 63;
                    if (x == 0 && sx <= 0) in |= 1 << 4;
                    if (x == wide - 1 && sx >= 0) in |= 1 << 5;
                    if (y == 0 && sy <= 0) in |= 1 << 0;
                    if (y == high - 1 && sy >= 0) in |= 1 << 1;
                    if (z == 0 && sz <= 0) in |= 1 << 2;
                    if (z == deep - 1 && sz >= 0) in |= 1 << 3;
                    if (in == 0) continue;
                    entered[cell] = (byte) (64 | in);
                    int out = out(in, openings.get(CubeKey.pack(x + x0, y + y0, z + z0)), false);
                    if (sx > 0) out &= ~(1 << 5); else if (sx < 0) out &= ~(1 << 4);
                    if (sy > 0) out &= ~(1 << 1); else if (sy < 0) out &= ~(1 << 0);
                    if (sz > 0) out &= ~(1 << 3); else if (sz < 0) out &= ~(1 << 2);
                    for (int side = 0; side < 6; side++) {
                        if ((out >> side & 1) == 0) continue;
                        int next = step(cell, x, y, z, side);
                        if (next >= 0) entered[next] |= (byte) (64 | 1 << (side ^ 1));
                    }
                }
            }
        }

        private static int sign(float lean) { return lean > 0.02F ? 1 : lean < -0.02F ? -1 : 0; }

        private static int out(int in, long through, boolean start) {
            if (start) return 63;
            int out = 0;
            for (int side = 0; side < 6; side++) if ((in >> side & 1) != 0) out |= (int) (through >>> side * 6) & 63;
            return out;
        }

        /** The cell next to one, or -1 outside. Sides as {@link Direction} numbers them: down, up, north, south, west, east. */
        private int step(int cell, int x, int y, int z, int side) {
            return switch (side) {
                case 0 -> y == 0 ? -1 : cell - wide * deep;
                case 1 -> y == high - 1 ? -1 : cell + wide * deep;
                case 2 -> z == 0 ? -1 : cell - wide;
                case 3 -> z == deep - 1 ? -1 : cell + wide;
                case 4 -> x == 0 ? -1 : cell - 1;
                default -> x == wide - 1 ? -1 : cell + 1;
            };
        }
    }

    /** The open space of a cube, as {@link CubeMesher} goes over its blocks. */
    static final class Graph {
        private final VisGraph graph = new VisGraph();
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        void solid(int x, int y, int z) { graph.setOpaque(pos.set(x, y, z)); }
        long openings() { return CubeSight.openings(graph); }
    }
}
