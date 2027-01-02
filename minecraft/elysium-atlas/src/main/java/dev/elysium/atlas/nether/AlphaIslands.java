package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the fields of alpha islands are: over open lava sea, away from the hanging cities and our other biomes, at most one to a grid
 * cell. A pure function of position. They are an easter egg, so the cells are huge: ten fields in all under
 * the North America of the 1:1 world. The Nether's size follows the overworld's scale, so set CELL against that.
 */
public final class AlphaIslands {
    private static final int CELL = 7200;
    private static final double CHANCE = 0.3;
    /** Farthest a field's outline gets from its centre: the largest radius, 214, times 1.2. */
    private static final int REACH = 257;
    private static final int ATTEMPTS = 80;

    private static final AlphaIslands INSTANCE = new AlphaIslands();
    private final ConcurrentHashMap<Long, Optional<AlphaTerrain>> cells = new ConcurrentHashMap<>();

    public static AlphaIslands get() { return INSTANCE; }

    /** Forget what was found, when another world is loaded. */
    void clear() { cells.clear(); }

    /** The field whose outline holds this column, or null. */
    public AlphaTerrain at(int bx, int bz) {
        // almost always one cell: finding a field reads the map far from here, so a cell out of reach is not asked
        for (int j = Math.floorDiv(bz - REACH, CELL); j <= Math.floorDiv(bz + REACH, CELL); j++)
            for (int i = Math.floorDiv(bx - REACH, CELL); i <= Math.floorDiv(bx + REACH, CELL); i++) {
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
        long[] old = NetherMap.settled("islands", i, j);
        if (old != null) return new AlphaTerrain((int) old[0], (int) old[1], (int) old[3], old[4]);
        long h = StarCaverns.mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0xA1FCL);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            h = StarCaverns.mix(h + attempt);
            int radius = 85 + (int) ((h >>> 40 & 0xffff) % 130);
            int x = i * CELL + (int) (CELL * ((h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * ((h >>> 16 & 0xffff) / 65536.0));
            double middle = map.ground(x, z);
            if (middle >= 0 && middle < 0.5 && !NetherMap.old(x, z, REACH) && atSea(map, x, z, radius)) {
                org.slf4j.LoggerFactory.getLogger("elysium_atlas").debug("Alpha islands at {} {} radius {}", x, z, radius);
                NetherMap.lay("islands", i, j, x, z, REACH, radius, StarCaverns.mix(h));
                return new AlphaTerrain(x, z, radius, StarCaverns.mix(h));
            }
        }
        NetherMap.lay("islands", i, j);
        return null;
    }

    /** Mostly lava: a little coast at the edge is fine, a city overhead anywhere inside is not. */
    private static boolean atSea(NetherMap map, int x, int z, int radius) {
        int sea = 0, all = 0, reach = (int) (radius * 1.12);
        for (int dz = -reach; dz <= reach; dz += 12)
            for (int dx = -reach; dx <= reach; dx += 12) {
                if (dx * dx + dz * dz > reach * reach) continue;
                double g = map.ground(x + dx, z + dz);
                // nor another of our biomes, which would cut it off: it lies whole among the plainer ones or not at all
                if (g < 0 || NetherLand.get().at(x + dx, z + dz) != NetherLand.Kind.PLAIN || HangingCities.get().at(x + dx, z + dz) != null) return false;
                if (g < 0.5) sea++;
                all++;
            }
        return sea >= all * 0.7;
    }
}
