package dev.elysium.earth;

/**
 * Where a block is on Earth. North America frame: Lambert conformal conic, WGS84, true to scale at 30 and 50 N,
 * block (0, 0) at 40 N 100 W. Block x = east, block z = south, 1 block = 1 projected metre, Y = metres above sea level.
 * Same as PROJ "+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84" with z = -northing.
 * Do not change these numbers: every saved world and tile depends on them.
 */
public final class WorldFrame {
    private WorldFrame() {}

    private static final double A = 6378137, F = 1 / 298.257223563, E = Math.sqrt(F * (2 - F));
    private static final double LON0 = Math.toRadians(-100);
    private static final double N, C, R0;

    static {
        double p1 = Math.toRadians(30), p2 = Math.toRadians(50);
        N = Math.log(m(p1) / m(p2)) / Math.log(t(p1) / t(p2)); // how strongly meridians converge
        C = A * m(p1) / (N * Math.pow(t(p1), N));
        R0 = C * Math.pow(t(Math.toRadians(40)), N);           // cone radius at 40 N
    }

    private static double m(double lat) {
        double s = E * Math.sin(lat);
        return Math.cos(lat) / Math.sqrt(1 - s * s);
    }

    private static double t(double lat) {
        double s = E * Math.sin(lat);
        return Math.tan(Math.PI / 4 - lat / 2) / Math.pow((1 - s) / (1 + s), E / 2);
    }

    /** Degrees to {block x, block z}. */
    public static double[] toBlock(double lon, double lat) {
        double r = C * Math.pow(t(Math.toRadians(lat)), N);
        double a = N * Math.toRadians(Math.IEEEremainder(lon + 100, 360));
        return new double[] {r * Math.sin(a), r * Math.cos(a) - R0};
    }

    /** Block to {longitude, latitude} in degrees. */
    public static double[] toLonLat(double x, double z) {
        double south = R0 + z;
        double t = Math.pow(Math.hypot(x, south) / C, 1 / N);
        double lat = Math.PI / 2 - 2 * Math.atan(t);
        for (int i = 0; i < 6; i++) {
            double s = E * Math.sin(lat);
            lat = Math.PI / 2 - 2 * Math.atan(t * Math.pow((1 - s) / (1 + s), E / 2));
        }
        return new double[] {Math.toDegrees(LON0 + Math.atan2(x, south) / N), Math.toDegrees(lat)};
    }

    /** True metres covered by one block here (0.98 to 1.015 in the lower 48 states). */
    public static double metresPerBlock(double x, double z) {
        double lat = Math.toRadians(toLonLat(x, z)[1]);
        return A * m(lat) / (N * Math.hypot(x, R0 + z));
    }

    /** Degrees clockwise from map north (block -z) to true north. */
    public static double trueNorth(double x, double z) {
        return -Math.toDegrees(Math.atan2(x, R0 + z));
    }
}
