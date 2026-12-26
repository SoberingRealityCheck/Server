package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the patches of Folded Ground are. Like the star caverns they sit on the Nether's big landmasses, well
 * away from the lava, at most one per grid cell; a cell that already holds a star cavern's outline gives way.
 */
public final class FoldedGrounds {
    private static final int CELL = 900;
    private static final double CHANCE = 0.8;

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
                if (s != null && Math.abs(bx - s.cx) < s.radius * 1.25 && Math.abs(bz - s.cz) < s.radius * 1.25 && s.depth(bx, bz) < 1)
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
        long h = StarCaverns.mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0xF01DL);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < 8; attempt++) {
            h = StarCaverns.mix(h + attempt);
            int radius = 170 + (int) ((h >>> 40 & 0xffff) % 90);
            int x = i * CELL + (int) (CELL * (0.3 + 0.4 * (h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * (0.3 + 0.4 * (h >>> 16 & 0xffff) / 65536.0));
            if (!clear(map, x, z, radius)) continue;
            FoldShape s = new FoldShape(x, z, radius, h, (bx, bz) -> (int) Math.ceil(map.floor(bx, bz, map.ground(bx, bz))));
            org.slf4j.LoggerFactory.getLogger("elysium_atlas").info("Folded ground at {}, {} radius {} seed {}", x, z, radius, h);
            return s;
        }
        return null;
    }

    /** Inland all round, and no star cavern inside. */
    private static boolean clear(NetherMap map, int x, int z, int radius) {
        if (map.ground(x, z) < 0.99) return false;
        for (int ring = 1; ring <= 4; ring++) {
            double r = (radius * 1.22 + 8) * ring / 4;
            for (int k = 0; k < 8 * ring; k++) {
                double a = 2 * Math.PI * k / (8 * ring);
                int px = x + (int) (r * Math.cos(a)), pz = z + (int) (r * Math.sin(a));
                if (map.ground(px, pz) < 0.99 || StarCaverns.get().at(px, pz) != null) return false;
            }
        }
        return true;
    }
}
