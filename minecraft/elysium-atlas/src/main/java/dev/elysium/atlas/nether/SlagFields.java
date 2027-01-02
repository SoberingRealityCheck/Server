package dev.elysium.atlas.nether;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the slag terraces are. Works stood about the cities above and dumped their slag, so
 * the fields lie in the slag country around them ({@link NetherLand}), heaped up out of the lava, at most one per grid cell. Everything here is a pure function of position.
 */
public final class SlagFields {
    private static final int CELL = 410;
    private static final double CHANCE = 0.9;

    /** radius is the mean outline radius; phase turns the outline; sea is the bearing of the most lava. */
    public record Field(int x, int z, int radius, double phase, double sea) {
        /** Blocks to the farthest the outline gets. */
        int reach() { return (int) (radius * 1.7); }

        /** Distance from the centre, 1 at the ragged outline. */
        public double depth(double bx, double bz) {
            double d = Math.hypot(bx - x, bz - z) / radius;
            if (d > 1.7) return d;
            d = d * (1 + 0.8 * (NetherLand.noise(bx / 58.0, bz / 58.0, 180) - 0.5) + 0.4 * (NetherLand.noise(bx / 21.0, bz / 21.0, 181) - 0.5)) + 0.08 * (NetherLand.noise(bx / 7.0, bz / 7.0, 182) - 0.5);
            // and no further than the slag country itself
            return d >= 1 ? d : Math.max(d, 1.08 - NetherLand.get().inside(NetherLand.Kind.SLAG, (int) Math.floor(bx), (int) Math.floor(bz)) / 38);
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
                if (f != null && Math.abs(bx - f.x) < f.radius * 1.7 && Math.abs(bz - f.z) < f.radius * 1.7 && f.depth(bx, bz) < 1)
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
            Field made = f.orElse(null);
            if (made == null) NetherMap.lay("slag", i, j);
            else NetherMap.lay("slag", i, j, made.x, made.z, made.reach(), made.radius, Double.doubleToLongBits(made.phase), Double.doubleToLongBits(made.sea));
        }
        return f.orElse(null);
    }

    /** Two works never share ground: of two outlines that would touch, the one with the lower draw goes. */
    private Field keep(int i, int j) {
        Field f = candidate(i, j);
        if (f == null || NetherMap.old(f.x, f.z, f.reach())) return f;       // one in old land stays
        for (int b = j - 1; b <= j + 1; b++)
            for (int a = i - 1; a <= i + 1; a++) {
                Field o = a == i && b == j ? null : candidate(a, b);
                if (o != null && Math.hypot(f.x - o.x, f.z - o.z) < (f.radius + o.radius) * 1.05 && (o.phase > f.phase || NetherMap.old(o.x, o.z, o.reach()))) return null;
            }
        return f;
    }

    private Field candidate(int i, int j) {
        return drawn.computeIfAbsent((long) i << 32 ^ (j & 0xffffffffL), k -> Optional.ofNullable(find(i, j))).orElse(null);
    }

    private static Field find(int i, int j) {
        long[] old = NetherMap.settled("slag", i, j);
        if (old != null) return new Field((int) old[0], (int) old[1], (int) old[3], Double.longBitsToDouble(old[4]), Double.longBitsToDouble(old[5]));
        long h = StarCaverns.mix(i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL ^ 0x51A6L);
        if ((h & 0xffff) / 65536.0 >= CHANCE) return null;
        NetherMap map = NetherMap.get();
        for (int attempt = 0; attempt < 10; attempt++) {
            h = StarCaverns.mix(h + attempt);
            int radius = 120 + (int) ((h >>> 40 & 0xffff) % 85);
            int x = i * CELL + (int) (CELL * (0.2 + 0.6 * (h & 0xffff) / 65536.0));
            int z = j * CELL + (int) (CELL * (0.2 + 0.6 * (h >>> 16 & 0xffff) / 65536.0));
            double sea = shore(map, x, z, radius);
            if (Double.isNaN(sea)) continue;
            Field f = new Field(x, z, radius, (h >>> 48) / 65536.0 * 2 * Math.PI, sea);
            if (NetherMap.old(x, z, f.reach())) continue;
            org.slf4j.LoggerFactory.getLogger("elysium_atlas").debug("Slag field {}", f);
            return f;
        }
        return null;
    }

    /** Bearing of the most lava within the outline, or any bearing if it lies all round; NaN outside slag country or off the map. */
    private static double shore(NetherMap map, int x, int z, int radius) {
        if (NetherLand.get().inside(NetherLand.Kind.SLAG, x, z) < 24) return Double.NaN;
        double sx = 0, sz = 0;
        for (int ring = 1; ring <= 3; ring++)
            for (int k = 0; k < 16; k++) {
                double a = 2 * Math.PI * k / 16, r = radius * ring / 3.0;
                int px = x + (int) (r * Math.cos(a)), pz = z + (int) (r * Math.sin(a));
                double g = map.ground(px, pz);
                if (g < 0) return Double.NaN;
                if (g < 0.5) { sx += Math.cos(a); sz += Math.sin(a); }
            }
        return sx * sx + sz * sz > 1 ? Math.atan2(sz, sx) : 2 * Math.PI * NetherLand.hash(x, z, 183);
    }
}
