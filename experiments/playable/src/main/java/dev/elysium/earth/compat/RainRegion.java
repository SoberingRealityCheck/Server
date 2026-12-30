package dev.elysium.earth.compat;

import io.github.pirut.chunks3.CubeWorld;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * Which ecoregion's rain a place gets. Most biomes name theirs: elysium:eco/REGION/NAME. A plain one, such as a meadow
 * among a region's shrubs, goes with the nearest that does; it used to have every storm to itself, thunder and all.
 */
public final class RainRegion {
    /** No region about, or not loaded yet. */
    public static final int NONE = -1;
    private static final int CELL = 5, REACH = 160, STEP = 32, KEEP = 200, MOST = 4096;
    private static final int[][] AROUND = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, 1}, {-1, -1}, {1, -1}};

    /** What a cell's plain biomes go with. {@code until} is the game time to look again, as land loads. */
    private record Found(int region, long until) {}

    /** The server's and the client's apart, since in single player they load land at different times. */
    private static final Map<Long, Found> SERVER = new ConcurrentHashMap<>(), CLIENT = new ConcurrentHashMap<>();

    private RainRegion() {}

    public static int at(Level level, CubeWorld cubes, BlockPos pos) {
        int own = named(level, pos);
        if (own != NONE) return own;
        Map<Long, Found> known = level.isClientSide() ? CLIENT : SERVER;
        long cell = ChunkPos.pack(pos.getX() >> CELL, pos.getZ() >> CELL), now = level.getGameTime();
        Found found = known.get(cell);
        // A time too far ahead is from another world.
        if (found != null && now < found.until && found.until <= now + KEEP) return found.region;
        if (known.size() >= MOST) known.clear();
        int region = nearest(level, cubes, pos);
        known.put(cell, new Found(region, now + KEEP));
        return region;
    }

    private static int nearest(Level level, CubeWorld cubes, BlockPos pos) {
        for (int far = STEP; far <= REACH; far += STEP) for (int[] way : AROUND) {
            BlockPos near = pos.offset(way[0] * far, 0, way[1] * far);
            if (cubes.cubeAtBlock(near.getX(), near.getY(), near.getZ()) == null) continue;
            int region = named(level, near);
            if (region != NONE) return region;
        }
        return NONE;
    }

    private static int named(Level level, BlockPos pos) {
        String[] path = level.getBiome(pos).unwrapKey().map(key -> key.identifier().getPath()).orElse("").split("/");
        return path.length < 3 || !path[0].equals("eco") ? NONE : Integer.parseInt(path[1]);
    }
}
