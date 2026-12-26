package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the spore fields (the Nether's mushroom fields) are. A field sits well inland on the Nether's ground,
 * clear of the star caverns, at most one per grid cell. A pure function of position: the biome source, the
 * feature and the offline checks all see the same outline. What grows inside is {@link SporeLayout}'s job.
 */
public final class SporeFields {
    private static final int CELL = 576;
    private static final double CHANCE = 0.85;
    private static final int MIN_RADIUS = 110, RADIUS_SPAN = 90;
    /** Lowest and highest point of the vault's ceiling. */
    private static final int RIM = 58, DOME = 54;

    /** radius is the mean outline radius; phase turns the outline. */
    public record Field(int x, int z, int radius, double phase) {
        /** Distance from the centre, 1 at the wavy outline. */
        public double depth(int bx, int bz) {
            double dx = bx - x, dz = bz - z, r = Math.sqrt(dx * dx + dz * dz), a = Math.atan2(dz, dx);
            return r / (radius * (1 + 0.13 * Math.sin(2 * a + phase) + 0.08 * Math.sin(5 * a - 2 * phase) + 0.04 * Math.sin(11 * a + 3 * phase)));
        }

        /** The first solid block of the vault in a column; only meaningful inside the outline. */
        public int ceiling(int bx, int bz) {
            double d = Math.min(1, depth(bx, bz));
            double bumps = Math.sin(bx / 13.0 + phase) * Math.sin(bz / 19.0) * 3.0 + 1.5 * Math.sin((bx - bz) / 7.0);
            return (int) Math.round(RIM + DOME * Math.sqrt(1 - d * d * d * d) + bumps * (1 - d * d));
        }
    }

    private static final SporeFields INSTANCE = new SporeFields();
    private final ConcurrentHashMap<Long, Optional<Field>> cells = new ConcurrentHashMap<>();

    public static SporeFields get() { return INSTANCE; }

    /** Forget what was found, when another world is loaded. */
    void clear() { cells.clear(); }

    /** The field whose outline holds this column, or null. */
    public Field at(int bx, int bz) {
        int gx = Math.floorDiv(bx, CELL), gz = Math.floorDiv(bz, CELL);
        for (int j = gz - 1; j <= gz + 1; j++)
            for (int i = gx - 1; i <= gx + 1; i++) {
                Field f = cell(i, j);
                if (f != null && Math.abs(bx - f.x) < f.radius * 1.26 && Math.abs(bz - f.z) < f.radius * 1.26 && f.depth(bx, bz) < 1)
                    return f;
            }
        return null;
    }

    private Field cell(int i, int j) {
        long key = (long) i << 32 ^ (j & 0xffffffffL);
        Optional<Field> f = cells.get(key);
        if (f == null) {
            f = Optional.ofNullable(find(i, j));
            cells.put(key, f);
        }
        return f.orElse(null);
    }

    private static Field find(int i, int j) {
        long h = StarCaverns.mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0x5905EL);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < 8; attempt++) {
            h = StarCaverns.mix(h + attempt);
            int radius = MIN_RADIUS + (int) ((h >>> 40 & 0xffff) % RADIUS_SPAN);
            int x = i * CELL + (int) (CELL * (0.25 + 0.5 * (h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * (0.25 + 0.5 * (h >>> 16 & 0xffff) / 65536.0));
            if (suitable(map, x, z, radius)) return new Field(x, z, radius, (h >>> 48) / 65536.0 * 2 * Math.PI);
        }
        return null;
    }

    /** Ground everywhere under the outline (no lava), and no star cavern in the way. */
    private static boolean suitable(NetherMap map, int x, int z, int radius) {
        if (map.ground(x, z) < 0.97 || StarCaverns.get().at(x, z) != null) return false;
        for (int ring = 1; ring <= 4; ring++) {
            double r = radius * 1.26 * ring / 4;
            for (int k = 0; k < 8 * ring; k++) {
                double a = 2 * Math.PI * k / (8 * ring);
                int px = x + (int) (r * Math.cos(a)), pz = z + (int) (r * Math.sin(a));
                if (map.ground(px, pz) < 0.97 || StarCaverns.get().at(px, pz) != null) return false;
            }
        }
        return true;
    }
}
