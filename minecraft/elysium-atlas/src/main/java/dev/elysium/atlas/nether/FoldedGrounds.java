package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the patches of Folded Ground are: in the thick of {@link NetherLand}'s patches of it, each filling its patch as far as
 * it reaches: an island that rises from the lava with a ragged shore. Beyond them the roof carries on as the same meadow ({@link HangingLand}).
 */
public final class FoldedGrounds {
    private static final int CELL = 440;
    private static final double CHANCE = 0.95;

    private static final FoldedGrounds INSTANCE = new FoldedGrounds();
    private final ConcurrentHashMap<Long, Optional<FoldShape>> cells = new ConcurrentHashMap<>();

    public static FoldedGrounds get() { return INSTANCE; }

    /** Forget what was found, when another world is loaded. */
    void clear() { cells.clear(); }

    /** The patch whose outline holds this column, or null. */
    public FoldShape at(int bx, int bz) {
        int gx = Math.floorDiv(bx, CELL), gz = Math.floorDiv(bz, CELL);
        for (int j = gz - 1; j <= gz + 1; j++)
            for (int i = gx - 1; i <= gx + 1; i++) {
                FoldShape s = cell(i, j);
                if (s != null && Math.abs(bx - s.cx) < s.radius * FoldShape.SPREAD && Math.abs(bz - s.cz) < s.radius * FoldShape.SPREAD && s.depth(bx, bz) < 1)
                    return s;
            }
        return null;
    }

    private FoldShape cell(int i, int j) {
        long key = (long) i << 32 ^ (j & 0xffffffffL);
        Optional<FoldShape> s = cells.get(key);
        // computeIfAbsent would hold a lock while the patch is laid out; a doubled layout is identical
        if (s == null) {
            cells.putIfAbsent(key, Optional.ofNullable(find(i, j)));
            s = cells.get(key);
        }
        return s.orElse(null);
    }

    private static FoldShape find(int i, int j) {
        long[] old = NetherMap.settled("fold", i, j);
        if (old != null) return fold((int) old[0], (int) old[1], (int) old[3], old[4]);
        long h = StarCaverns.mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0xF01DL);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < 8; attempt++) {
            h = StarCaverns.mix(h + attempt);
            int radius = 135 + (int) ((h >>> 40 & 0xffff) % 100);
            int x = i * CELL + (int) (CELL * (0.1 + 0.8 * (h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * (0.1 + 0.8 * (h >>> 16 & 0xffff) / 65536.0));
            int reach = (int) (radius * FoldShape.SPREAD);
            if (NetherMap.old(x, z, reach) || !clear(map, x, z, radius)) continue;
            NetherMap.lay("fold", i, j, x, z, reach, radius, h);
            return fold(x, z, radius, h);
        }
        NetherMap.lay("fold", i, j);
        return null;
    }

    private static FoldShape fold(int x, int z, int radius, long seed) {
        NetherMap map = NetherMap.get();
        FoldShape s = new FoldShape(x, z, radius, seed, (bx, bz) -> (int) Math.ceil(map.floor(bx, bz, Math.max(0, map.ground(bx, bz)))), HangingRoof::at,
                (bx, bz) -> 1.08 - NetherLand.get().inside(NetherLand.Kind.FOLD, bx, bz) / 42);
        org.slf4j.LoggerFactory.getLogger("elysium_atlas").debug("Folded ground at {}, {} radius {} seed {}", x, z, radius, seed);
        return s;
    }

    /** Under grassland, and nothing of the frozen line, a city or a neighbour's patch in reach. */
    private static boolean clear(NetherMap map, int x, int z, int radius) {
        if (NetherLand.get().inside(NetherLand.Kind.FOLD, x, z) < 40) return false;
        int reach = (int) (radius * FoldShape.SPREAD), out = 0, all = 0;
        for (int dz = -reach; dz <= reach; dz += 20)
            for (int dx = -reach; dx <= reach; dx += 20) {
                if (dx * dx + dz * dz > reach * reach) continue;
                int px = x + dx, pz = z + dz;
                if (map.ground(px, pz) < 0 || IceLine.get().nearest(px, pz) != null || HangingCities.get().at(px, pz) != null) return false;
                all++;
                if (NetherLand.get().at(px, pz) != NetherLand.Kind.FOLD) out++;
            }
        return out < all * 0.72;
    }
}
