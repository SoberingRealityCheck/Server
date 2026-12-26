package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the great roots are: where an old forest's coast shows through. They hang from the roof over the
 * overworld's shorelines, part over dry ground and part over lava, at most one to a grid cell. Clear of the
 * star caverns, hanging cities and the frozen line. A pure function of position.
 */
public final class GreatRoots {
    private static final int CELL = 768;
    private static final double CHANCE = 0.7;

    private static final GreatRoots INSTANCE = new GreatRoots();
    private final ConcurrentHashMap<Long, Optional<RootSystem>> cells = new ConcurrentHashMap<>();

    public static GreatRoots get() { return INSTANCE; }

    /** The root whose cavern covers this column, or null. */
    public RootSystem at(int bx, int bz) {
        int gx = Math.floorDiv(bx, CELL), gz = Math.floorDiv(bz, CELL);
        for (int j = gz - 1; j <= gz + 1; j++)
            for (int i = gx - 1; i <= gx + 1; i++) {
                RootSystem s = cell(i, j);
                if (s != null && Math.abs(bx - s.x) < s.radius * 1.3 && Math.abs(bz - s.z) < s.radius * 1.3 && s.open(bx, bz) > 0)
                    return s;
            }
        return null;
    }

    /** Forget the last world's roots: the map and the seed may differ. */
    public void clear() { cells.clear(); }

    private RootSystem cell(int i, int j) {
        long key = (long) i << 32 ^ (j & 0xffffffffL);
        Optional<RootSystem> c = cells.get(key);
        if (c == null) c = cells.computeIfAbsent(key, k -> Optional.ofNullable(find(i, j)));
        return c.orElse(null);
    }

    private static RootSystem find(int i, int j) {
        long h = StarCaverns.mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0x2007L);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < 12; attempt++) {
            h = StarCaverns.mix(h + attempt);
            int radius = 170 + (int) ((h >>> 40 & 0xffff) % 70);
            int x = i * CELL + (int) (CELL * (0.25 + 0.5 * (h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * (0.25 + 0.5 * (h >>> 16 & 0xffff) / 65536.0));
            if (!fits(map, x, z, radius)) continue;
            RootSystem s = new RootSystem(x, z, radius, h, new RootSystem.Land() {
                @Override public double ground(int bx, int bz) { return map.ground(bx, bz); }
                @Override public double floor(int bx, int bz) { return map.floor(bx, bz, Math.max(0, map.ground(bx, bz))); }
            });
            org.slf4j.LoggerFactory.getLogger("elysium_atlas").info("Great root ({}) at {} {} radius {} heart {} {} {} feet {}", s.plan, x, z, radius, s.heartX, s.heartY, s.heartZ,
                    s.feet.stream().map(java.util.Arrays::toString).toList());
            return s;
        }
        return null;
    }

    private static boolean fits(NetherMap map, int x, int z, int radius) {
        int dry = 0, all = 0;
        for (int dz = -radius; dz <= radius; dz += 16)
            for (int dx = -radius; dx <= radius; dx += 16) {
                if (dx * dx + dz * dz > radius * radius) continue;
                double g = map.ground(x + dx, z + dz);
                if (g < 0) return false;
                all++;
                if (g > 0.6) dry++;
            }
        double share = dry / (double) all;
        if (share < 0.12 || share > 0.85) return false;
        // a margin, so nothing built by another biome reaches into the cavern
        int reach = radius + 48;
        for (int dz = -reach; dz <= reach; dz += 12)
            for (int dx = -reach; dx <= reach; dx += 12) {
                if (dx * dx + dz * dz > reach * reach) continue;
                if (StarCaverns.get().at(x + dx, z + dz) != null || HangingCities.get().at(x + dx, z + dz) != null
                        || IceLine.get().nearest(x + dx, z + dz) != null) return false;
            }
        return true;
    }
}
