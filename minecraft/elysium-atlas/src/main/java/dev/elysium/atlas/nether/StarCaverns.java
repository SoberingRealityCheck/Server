package dev.elysium.atlas.nether;

/**
 * The shape of the star caverns: the Nether under the open sea. They have no outline of their own; they lie wherever
 * {@link NetherLand} says, for as far as the sea above goes, and at their edge the false sky comes down to the height of
 * the neighbours' roof and stops, so one can walk out under it on every side. Pure functions of position.
 */
public final class StarCaverns {
    private StarCaverns() {}

    /** Surface of the rivers; their beds are four below. */
    public static final int WATER = 36;
    private static final int TOWERS = 540;
    /** How far in from the edge the sky has risen to its full height. */
    private static final double RISE = 110;

    /** Blocks to the edge, 0 outside. */
    public static double inside(int x, int z) { return NetherLand.get().inside(NetherLand.Kind.STAR, x, z); }

    /** Where the false sky would like to be, given {@link #inside}: high in the middle, sagging to the roof next door. */
    public static int sky(int x, int z, double inside) {
        double t = Math.min(1, inside / RISE), swell = NetherLand.noise(x / 130.0, z / 130.0, 101), bump = NetherLand.noise(x / 19.0, z / 19.0, 102);
        t = t * t * (3 - 2 * t);
        double low = 70 + 16 * NetherLand.noise(x / 34.0, z / 34.0, 103);
        return (int) Math.round(Math.min(121, low * (1 - t) + (103 + 15 * swell) * t + 5 * (bump - 0.5)));
    }

    private static double course(double x, double z) {
        return NetherLand.noise(x / 330.0, z / 330.0, 104) + 0.32 * NetherLand.noise(x / 95.0, z / 95.0, 105) + 0.07 * NetherLand.noise(x / 31.0, z / 31.0, 106) - 0.695;
    }

    /**
     * Distance in blocks from the nearest river's bank, about: negative in the water. The rivers are where a slow noise
     * crosses zero, so they wind through the whole cavern and never repeat; near the edge they thin out and end.
     */
    public static double bank(int x, int z, double inside) {
        double n = course(x, z), gx = course(x + 2, z) - course(x - 2, z), gz = course(x, z + 2) - course(x, z - 2);
        double off = Math.abs(n) / Math.max(0.0011, Math.hypot(gx, gz) / 4);
        double half = 7.5 + 5 * (NetherLand.noise(x / 60.0, z / 60.0, 107) - 0.5);
        double ends = Math.min(1, Math.max(0, (inside - 34) / 40));
        return off - half * ends + (1 - ends) * 6;
    }

    public record Tower(int x, int z) {}

    /** The tower whose foot is within {@code reach} of a column, or null. */
    public static Tower tower(int bx, int bz, double reach) {
        for (int j = Math.floorDiv(bz - 60, TOWERS); j <= Math.floorDiv(bz + 60, TOWERS); j++)
            for (int i = Math.floorDiv(bx - 60, TOWERS); i <= Math.floorDiv(bx + 60, TOWERS); i++) {
                if (NetherLand.hash(i, j, 110) > 0.75) continue;
                int x = i * TOWERS + (int) (TOWERS * (0.1 + 0.8 * NetherLand.hash(i, j, 111))), z = j * TOWERS + (int) (TOWERS * (0.1 + 0.8 * NetherLand.hash(i, j, 112)));
                if (Math.hypot(bx - x, bz - z) > reach) continue;
                double in = inside(x, z);
                if (in > 90 && bank(x, z, in) > 13) return new Tower(x, z);
            }
        return null;
    }

    static long mix(long h) {
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }
}
