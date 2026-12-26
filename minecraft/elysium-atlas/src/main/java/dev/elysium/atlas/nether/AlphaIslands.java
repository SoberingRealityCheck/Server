package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the fields of alpha islands are: over open lava sea, away from the hanging cities, at most one to a grid
 * cell. A pure function of position.
 */
public final class AlphaIslands {
    private static final int CELL = 480;
    private static final double CHANCE = 0.7;

    private static final AlphaIslands INSTANCE = new AlphaIslands();
    private final ConcurrentHashMap<Long, Optional<AlphaTerrain>> cells = new ConcurrentHashMap<>();

    public static AlphaIslands get() { return INSTANCE; }

    /** Forget what was found, when another world is loaded. */
    void clear() { cells.clear(); }

    /** The field whose outline holds this column, or null. */
    public AlphaTerrain at(int bx, int bz) {
        int gx = Math.floorDiv(bx, CELL), gz = Math.floorDiv(bz, CELL);
        for (int j = gz - 1; j <= gz + 1; j++)
            for (int i = gx - 1; i <= gx + 1; i++) {
                AlphaTerrain t = cell(i, j);
                if (t != null && Math.abs(bx - t.x) < t.radius * 1.2 && Math.abs(bz - t.z) < t.radius * 1.2 && t.depth(bx, bz) < 1)
                    return t;
            }
        return null;
    }

    private AlphaTerrain cell(int i, int j) {
        long key = (long) i << 32 ^ (j & 0xffffffffL);
        Optional<AlphaTerrain> t = cells.get(key);
        if (t == null) {
            t = Optional.ofNullable(find(i, j));
            cells.put(key, t);
        }
        return t.orElse(null);
    }

    private static AlphaTerrain find(int i, int j) {
        long h = StarCaverns.mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0xA1FAL);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < 24; attempt++) {
            h = StarCaverns.mix(h + attempt);
            // crowded country between cities only has room for a small one, so later tries ask for less
            int radius = 85 + (int) ((h >>> 40 & 0xffff) % Math.max(20, 130 - attempt * 5));
            int x = i * CELL + (int) (CELL * (0.15 + 0.7 * (h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * (0.15 + 0.7 * (h >>> 16 & 0xffff) / 65536.0));
            if (atSea(map, x, z, radius)) {
                org.slf4j.LoggerFactory.getLogger("elysium_atlas").debug("Alpha islands at {} {} radius {}", x, z, radius);
                return new AlphaTerrain(x, z, radius, StarCaverns.mix(h));
            }
        }
        return null;
    }

    /** Mostly lava: a little coast at the edge is fine, a city overhead anywhere inside is not. */
    private static boolean atSea(NetherMap map, int x, int z, int radius) {
        int sea = 0, all = 0, reach = (int) (radius * 1.12);
        for (int dz = -reach; dz <= reach; dz += 12)
            for (int dx = -reach; dx <= reach; dx += 12) {
                if (dx * dx + dz * dz > reach * reach) continue;
                double g = map.ground(x + dx, z + dz);
                if (g < 0 || HangingCities.get().at(x + dx, z + dz) != null) return false;
                if (g < 0.5) sea++;
                all++;
            }
        return sea >= all * 0.7;
    }
}
