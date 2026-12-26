package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the star caverns are, and their shape. A cavern sits only deep inside one of the Nether's big landmasses
 * (under open ocean on the overworld), as far from the lava as the map gets, at most one per grid cell.
 * Everything here is a pure function of position.
 */
public final class StarCaverns {
    private static final int CELL = 640;
    private static final double CHANCE = 0.8;
    /** Lowest and highest point of the false sky. */
    private static final int RIM = 60, DOME = 54;
    /** Surface of the river; its bed is four below. */
    public static final int WATER = 36;

    /** radius is the mean outline radius; phase turns the outline and the river. */
    public record Cavern(int x, int z, int radius, double phase) {
        /** Distance from the centre, 1 at the wavy outline. */
        public double depth(int bx, int bz) {
            double dx = bx - x, dz = bz - z, r = Math.sqrt(dx * dx + dz * dz), a = Math.atan2(dz, dx);
            return r / (radius * (1 + 0.11 * Math.sin(3 * a + phase) + 0.07 * Math.sin(7 * a - 2 * phase)));
        }

        /** The first block of the false sky in a column; only meaningful inside the outline. */
        public int ceiling(int bx, int bz) {
            double d = Math.min(1, depth(bx, bz));
            double bumps = Math.sin(bx / 17.0 + phase) * Math.sin(bz / 23.0) * 2.5 + Math.sin((bx + bz) / 9.0);
            return (int) Math.round(RIM + DOME * Math.sqrt(1 - d * d * d * d) + bumps * (1 - d));
        }

        /** Signed distance in blocks from the river's banks: negative in the water. The river runs north to south. */
        public double bank(int bx, int bz) {
            double v = bz - z;
            double mid = x + 42 * Math.sin(v / 70.0 + phase) + 16 * Math.sin(v / 27.0 + 2 * phase);
            double half = 7 + 2.5 * Math.sin(v / 31.0 + 3 * phase);
            return Math.abs(bx - mid) - half;
        }

        /** The one tall tower, on the side of the river with more room. */
        public int towerX() { return x + (Math.sin(phase * 5) > 0 ? 1 : -1) * (int) (radius * 0.5); }
        public int towerZ() { return z - (int) (radius * 0.18); }
    }

    private static final StarCaverns INSTANCE = new StarCaverns();
    private final ConcurrentHashMap<Long, Optional<Cavern>> cells = new ConcurrentHashMap<>();

    public static StarCaverns get() { return INSTANCE; }

    /** Forget what was found, when another world is loaded. */
    void clear() { cells.clear(); }

    /** The cavern whose outline holds this column, or null. */
    public Cavern at(int bx, int bz) {
        int gx = Math.floorDiv(bx, CELL), gz = Math.floorDiv(bz, CELL);
        for (int j = gz - 1; j <= gz + 1; j++)
            for (int i = gx - 1; i <= gx + 1; i++) {
                Cavern c = cell(i, j);
                if (c != null && Math.abs(bx - c.x) < c.radius * 1.2 && Math.abs(bz - c.z) < c.radius * 1.2 && c.depth(bx, bz) < 1)
                    return c;
            }
        return null;
    }

    private Cavern cell(int i, int j) {
        long key = (long) i << 32 ^ (j & 0xffffffffL);
        Optional<Cavern> c = cells.get(key);
        if (c == null) {
            c = Optional.ofNullable(find(i, j));
            cells.put(key, c);
        }
        return c.orElse(null);
    }

    private static Cavern find(int i, int j) {
        long h = mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0x57A2L);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < 6; attempt++) {
            h = mix(h + attempt);
            int radius = 150 + (int) ((h >>> 40 & 0xffff) % 70);
            int x = i * CELL + (int) (CELL * (0.3 + 0.4 * (h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * (0.3 + 0.4 * (h >>> 16 & 0xffff) / 65536.0));
            if (inland(map, x, z, radius)) {
                Cavern c = new Cavern(x, z, radius, (h >>> 48) / 65536.0 * 2 * Math.PI);
                org.slf4j.LoggerFactory.getLogger("elysium_atlas").debug("Star cavern {} (tower {}, {})", c, c.towerX(), c.towerZ());
                return c;
            }
        }
        return null;
    }

    private static boolean inland(NetherMap map, int x, int z, int radius) {
        if (map.ground(x, z) < 0.99) return false;
        for (int ring = 1; ring <= 3; ring++) {
            double r = (radius * 1.18 + 16) * ring / 3;
            for (int k = 0; k < 8 * ring; k++) {
                double a = 2 * Math.PI * k / (8 * ring);
                if (map.ground(x + (int) (r * Math.cos(a)), z + (int) (r * Math.sin(a))) < 0.99) return false;
            }
        }
        return true;
    }

    static long mix(long h) {
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }
}
