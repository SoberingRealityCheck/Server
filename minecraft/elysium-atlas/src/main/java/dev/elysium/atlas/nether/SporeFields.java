package dev.elysium.atlas.nether;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The spore fields (the Nether's mushroom fields) lie wherever {@link NetherLand} says, mostly under shallow sea. The land is
 * shared out among groves, whose circles overlap: a grove is only where {@link SporeLayout} starts drawing from, and it
 * owns what stands nearer to its middle than to any other's, so none of them has an edge that shows.
 */
public final class SporeFields {
    private static final int CELL = 270, MIN_RADIUS = 150, RADIUS_SPAN = 50;

    /** radius is how far from its middle a grove draws. */
    public record Field(int x, int z, int radius) {
        /** Distance from the middle, 1 at the radius. */
        public double depth(int bx, int bz) { return Math.hypot(bx - x, bz - z) / radius; }

        /** About where the roof is over a column. */
        public int ceiling(int bx, int bz) { return SporeFields.sky(bx, bz, inside(bx, bz)); }
    }

    private static final SporeFields INSTANCE = new SporeFields();
    private final ConcurrentHashMap<Long, Optional<Field>> cells = new ConcurrentHashMap<>();

    public static SporeFields get() { return INSTANCE; }

    /** Forget what was found, when another world is loaded. */
    void clear() { cells.clear(); }

    /** Blocks to the edge of the land, 0 outside. */
    public static double inside(int x, int z) { return NetherLand.get().inside(NetherLand.Kind.SPORE, x, z); }

    /** Height the roof is dug out to: high and uneven, down to the neighbours' roof at the edge. */
    static int sky(int x, int z, double inside) {
        double t = Math.min(1, inside / 80);
        t = t * t * (3 - 2 * t);
        double low = 68 + 16 * NetherLand.noise(x / 31.0, z / 31.0, 130), high = 92 + 26 * NetherLand.noise(x / 88.0, z / 88.0, 131);
        return (int) Math.round(low * (1 - t) + high * t + 6 * (NetherLand.noise(x / 12.0, z / 12.0, 132) - 0.5));
    }

    /** The groves that could draw on any column within {@code margin} blocks. */
    public List<Field> near(int bx, int bz, double margin) {
        List<Field> out = new ArrayList<>(4);
        int reach = (int) (MIN_RADIUS + RADIUS_SPAN + margin);
        for (int j = Math.floorDiv(bz - reach, CELL); j <= Math.floorDiv(bz + reach, CELL); j++)
            for (int i = Math.floorDiv(bx - reach, CELL); i <= Math.floorDiv(bx + reach, CELL); i++) {
                Field f = cell(i, j);
                if (f != null && Math.hypot(bx - f.x, bz - f.z) < f.radius + margin) out.add(f);
            }
        return out;
    }

    /** Whether no other grove's middle is nearer. */
    public boolean owns(Field f, int x, int z) {
        double mine = Math.hypot(x - f.x, z - f.z);
        for (Field o : near(x, z, 0)) if (!o.equals(f) && Math.hypot(x - o.x, z - o.z) < mine) return false;
        return true;
    }

    private Field cell(int i, int j) {
        return cells.computeIfAbsent((long) i << 32 ^ (j & 0xffffffffL), k -> Optional.ofNullable(find(i, j))).orElse(null);
    }

    private static Field find(int i, int j) {
        int x = i * CELL + (int) (CELL * (0.1 + 0.8 * NetherLand.hash(i, j, 133))), z = j * CELL + (int) (CELL * (0.1 + 0.8 * NetherLand.hash(i, j, 134)));
        int radius = MIN_RADIUS + (int) (RADIUS_SPAN * NetherLand.hash(i, j, 135));
        // any land of ours within reach
        for (int ring = 0; ring <= 3; ring++)
            for (int k = 0; k < Math.max(1, 6 * ring); k++) {
                double a = Math.PI * k / (3 * Math.max(1, ring)), r = radius * ring / 3.0;
                if (inside(x + (int) (r * Math.cos(a)), z + (int) (r * Math.sin(a))) > 0) return new Field(x, z, radius);
            }
        return null;
    }
}
