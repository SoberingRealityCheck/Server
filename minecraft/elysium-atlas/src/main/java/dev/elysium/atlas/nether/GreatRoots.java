package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the great roots are: under the overworld's forests. They hang from the roof, over lava for the most part and
 * wherever a causeway passes over that, at most one to a grid cell; between them the roof is the same hanging forest
 * ({@link HangingLand}). Clear of the hanging cities and the frozen line. A pure function of position.
 */
public final class GreatRoots {
    private static final int CELL = 640;
    private static final double CHANCE = 0.8;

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

    /** The roots that may reach this column, whether their cavern does or not: they grow on through whatever lies next door. */
    java.util.List<RootSystem> reaching(int bx, int bz) {
        java.util.List<RootSystem> out = new java.util.ArrayList<>(2);
        int gx = Math.floorDiv(bx, CELL), gz = Math.floorDiv(bz, CELL);
        for (int j = gz - 1; j <= gz + 1; j++)
            for (int i = gx - 1; i <= gx + 1; i++) {
                RootSystem s = cell(i, j);
                if (s != null && Math.abs(bx - s.x) < s.radius * 1.5 && Math.abs(bz - s.z) < s.radius * 1.5) out.add(s);
            }
        return out;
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
        long[] old = NetherMap.settled("root", i, j);
        if (old != null) return root((int) old[0], (int) old[1], (int) old[3], old[4]);
        long h = StarCaverns.mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0x2007L);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < 12; attempt++) {
            h = StarCaverns.mix(h + attempt);
            int radius = 165 + (int) ((h >>> 40 & 0xffff) % 75);
            int x = i * CELL + (int) (CELL * (0.1 + 0.8 * (h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * (0.1 + 0.8 * (h >>> 16 & 0xffff) / 65536.0));
            int reach = (int) (radius * 1.5);
            if (NetherMap.old(x, z, reach) || !fits(map, x, z, radius)) continue;
            NetherMap.lay("root", i, j, x, z, reach, radius, h);
            return root(x, z, radius, h);
        }
        NetherMap.lay("root", i, j);
        return null;
    }

    private static RootSystem root(int x, int z, int radius, long seed) {
        NetherMap map = NetherMap.get();
        RootSystem s = new RootSystem(x, z, radius, seed, new RootSystem.Land() {
            @Override public double ground(int bx, int bz) { return map.ground(bx, bz); }
            @Override public double floor(int bx, int bz) { return map.floor(bx, bz, Math.max(0, map.ground(bx, bz))); }
            @Override public int roof(int bx, int bz) { return HangingRoof.at(bx, bz); }
        });
        org.slf4j.LoggerFactory.getLogger("elysium_atlas").debug("Great root ({}) at {} {} radius {} heart {} {} {} feet {}", s.plan, x, z, radius, s.heartX, s.heartY, s.heartZ,
                s.feet.stream().map(java.util.Arrays::toString).toList());
        return s;
    }

    private static boolean fits(NetherMap map, int x, int z, int radius) {
        if (NetherLand.get().inside(NetherLand.Kind.ROOTS, x, z) < 50) return false;
        // a margin, so nothing built by another biome reaches into the cavern
        int reach = radius, out = 0, all = 0;
        double hidden = 0;
        for (int dz = -reach; dz <= reach; dz += 16)
            for (int dx = -reach; dx <= reach; dx += 16) {
                if (dx * dx + dz * dz > reach * reach) continue;
                int px = x + dx, pz = z + dz;
                if (map.ground(px, pz) < 0 || HangingCities.get().at(px, pz) != null || IceLine.get().nearest(px, pz) != null) return false;
                all++;
                hidden += HangingRoof.bare(px, pz);
                NetherLand.Kind kind = NetherLand.get().at(px, pz);
                if (kind != NetherLand.Kind.ROOTS) out++;
            }
        // they stand before whatever is behind them, so not where the land itself is worth seeing
        return out < all * 0.8 && hidden < all * 0.16;
    }
}
