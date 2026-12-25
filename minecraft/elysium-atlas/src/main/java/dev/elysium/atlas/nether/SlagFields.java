package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the slag terraces are. A works dumped its slag into the lava, so a field stands on Nether ground with
 * the shore within reach, at most one per grid cell. Everything here is a pure function of position.
 */
public final class SlagFields {
    private static final int CELL = 576;
    private static final double CHANCE = 0.75;

    /** radius is the mean outline radius; phase turns the outline; sea is the bearing of the nearest lava. */
    public record Field(int x, int z, int radius, double phase, double sea) {
        /** Distance from the centre, 1 at the wavy outline. */
        public double depth(double bx, double bz) {
            double dx = bx - x, dz = bz - z, r = Math.sqrt(dx * dx + dz * dz), a = Math.atan2(dz, dx);
            return r / (radius * (1 + 0.13 * Math.sin(3 * a + phase) + 0.08 * Math.sin(5 * a - 2 * phase) + 0.04 * Math.sin(11 * a + phase)));
        }
    }

    private static final SlagFields INSTANCE = new SlagFields();
    private final ConcurrentHashMap<Long, Optional<Field>> drawn = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Optional<Field>> cells = new ConcurrentHashMap<>();

    public static SlagFields get() { return INSTANCE; }

    /** Forget what was found, when another world (another atlas) is loaded. */
    public void clear() { cells.clear(); drawn.clear(); }

    /** The field whose outline holds this column, or null. */
    public Field at(int bx, int bz) {
        int gx = Math.floorDiv(bx, CELL), gz = Math.floorDiv(bz, CELL);
        for (int j = gz - 1; j <= gz + 1; j++)
            for (int i = gx - 1; i <= gx + 1; i++) {
                Field f = cell(i, j);
                if (f != null && Math.abs(bx - f.x) < f.radius * 1.3 && Math.abs(bz - f.z) < f.radius * 1.3 && f.depth(bx, bz) < 1)
                    return f;
            }
        return null;
    }

    private Field cell(int i, int j) {
        long key = (long) i << 32 ^ (j & 0xffffffffL);
        Optional<Field> f = cells.get(key);
        if (f == null) {
            f = Optional.ofNullable(keep(i, j));
            cells.put(key, f);
        }
        return f.orElse(null);
    }

    /** Two works never share ground: of two outlines that would touch, the one with the lower draw goes. */
    private Field keep(int i, int j) {
        Field f = candidate(i, j);
        if (f == null) return null;
        for (int b = j - 1; b <= j + 1; b++)
            for (int a = i - 1; a <= i + 1; a++) {
                Field o = a == i && b == j ? null : candidate(a, b);
                if (o != null && Math.hypot(f.x - o.x, f.z - o.z) < (f.radius + o.radius) * 1.15 && o.phase > f.phase) return null;
            }
        return f;
    }

    private Field candidate(int i, int j) {
        return drawn.computeIfAbsent((long) i << 32 ^ (j & 0xffffffffL), k -> Optional.ofNullable(find(i, j))).orElse(null);
    }

    private static Field find(int i, int j) {
        long h = StarCaverns.mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0x51A6L);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < 10; attempt++) {
            h = StarCaverns.mix(h + attempt);
            int radius = 140 + (int) ((h >>> 40 & 0xffff) % 70);
            int x = i * CELL + (int) (CELL * (0.2 + 0.6 * (h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * (0.2 + 0.6 * (h >>> 16 & 0xffff) / 65536.0));
            double sea = shore(map, x, z, radius);
            if (Double.isNaN(sea) || StarCaverns.get().at(x, z) != null) continue;
            Field f = new Field(x, z, radius, (h >>> 48) / 65536.0 * 2 * Math.PI, sea);
            org.slf4j.LoggerFactory.getLogger("elysium_atlas").debug("Slag field {}", f);
            return f;
        }
        return null;
    }

    /** Bearing of the lava within the outline, if the centre is ground and only part of the field would be wet; else NaN. */
    private static double shore(NetherMap map, int x, int z, int radius) {
        if (map.ground(x, z) < 0.75) return Double.NaN;
        double sx = 0, sz = 0;
        int wet = 0, all = 0;
        for (int ring = 1; ring <= 3; ring++)
            for (int k = 0; k < 16; k++, all++) {
                double a = 2 * Math.PI * k / 16, r = radius * ring / 3.0;
                double g = map.ground(x + (int) (r * Math.cos(a)), z + (int) (r * Math.sin(a)));
                if (g < 0) return Double.NaN;
                if (g < 0.5) { wet++; sx += Math.cos(a); sz += Math.sin(a); }
            }
        return wet >= 3 && wet <= all * 0.45 && sx * sx + sz * sz > 1 ? Math.atan2(sz, sx) : Double.NaN;
    }
}
