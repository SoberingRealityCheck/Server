package dev.elysium.routes;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;

/** The land about a walker, read a few chunks a tick on the server's thread, for {@link Trail} to search on another. */
final class Ground {
    static final short UNKNOWN = Short.MIN_VALUE;
    /** How long a reading stands, in ticks: long enough to cost nothing, short enough to see a wall go up. */
    private static final int STANDS = 400;

    /** For each column of a chunk: what a foot would stand on, trunks and walls included; the same with leaves; and how deep the water is over it. */
    record Plot(long read, short[] top, short[] canopy, byte[] water) { }

    private final Long2ObjectOpenHashMap<Plot> plots = new Long2ObjectOpenHashMap<>();

    /** Reads up to {@code most} chunks of a square that are missing or out of date. True once it is whole. */
    boolean read(ServerLevel level, int x0, int z0, int x1, int z1, int most) {
        long now = level.getGameTime();
        boolean whole = true;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            long key = ChunkPos.pack(cx, cz);
            Plot old = plots.get(key);
            if (old != null && now - old.read < STANDS) continue;
            if (most-- <= 0) { whole = false; continue; }
            plots.put(key, plot(level, cx, cz, now));
        }
        return whole;
    }

    /** Forgets what is far behind. */
    void trim(int x, int z, int far) {
        plots.keySet().removeIf((long k) -> Math.abs((ChunkPos.getX(k) << 4) - x) > far || Math.abs((ChunkPos.getZ(k) << 4) - z) > far);
    }

    /** A view that no other thread changes. */
    Long2ObjectOpenHashMap<Plot> copy() { return plots.clone(); }

    private static Plot plot(ServerLevel level, int cx, int cz, long now) {
        short[] top = new short[256], canopy = new short[256];
        byte[] water = new byte[256];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean here = level.hasChunk(cx, cz);
        for (int i = 0; i < 256; i++) {
            int x = (cx << 4) + (i & 15), z = (cz << 4) + (i >> 4);
            if (!here) { top[i] = canopy[i] = UNKNOWN; continue; }
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            // Not every cube of a loaded chunk is there in the 1:1 world.
            if (!level.isLoaded(at.set(x, y - 1, z)) || level.getBlockState(at).isAir()) { top[i] = canopy[i] = UNKNOWN; continue; }
            canopy[i] = (short) level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            int deep = 0;
            while (deep < 24) {
                FluidState wet = level.getFluidState(at.set(x, y - 1 - deep, z));
                if (wet.isEmpty() || level.getBlockState(at).blocksMotion()) break;
                deep++;
            }
            top[i] = (short) (y - deep);
            water[i] = (byte) deep;
        }
        // Land still on its way is asked for again soon.
        for (short y : top) if (y == UNKNOWN) { now -= STANDS - 40; break; }
        return new Plot(now, top, canopy, water);
    }
}
