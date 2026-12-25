package dev.elysium.teton;

import static dev.elysium.teton.TerrainNoise.*;

/**
 * Invented Teton-like range used until real tiles arrive.
 * Viewpoint: block x=0, z=0 (a low bench near 2080 m in the flat eastern valley).
 * Main summit: block x=-8000, z=0, 4199 m (due west of the viewpoint).
 * Lake: surface 2060 m, centred near x=-3000, z=600.
 */
public final class PlaceholderElevation implements Elevation {
    public static final int VIEW_X = 0, VIEW_Z = 0;
    public static final int SUMMIT_X = -8000, SUMMIT_Z = 0;
    public static final double SUMMIT_M = 4199, LAKE_M = 2060;
    private static final double LAKE_X = -3000, LAKE_Z = 600, LAKE_RX = 800, LAKE_RZ = 1700;

    @Override
    public double height(double x, double z) {
        double q = lakeRadius(x, z);
        if (q < 1) return LAKE_M;
        double h = land(x, z);
        if (q < 1.8) {
            // Blend to a bank just above the lake, so water never hangs above the ground next to it.
            double shore = LAKE_M + 0.6;
            h = shore + (h - shore) * smooth(1.0, 1.8, q);
        }
        return h;
    }

    @Override
    public boolean water(double x, double z) {
        return lakeRadius(x, z) < 1;
    }

    private static double lakeRadius(double x, double z) {
        double dx = (x - LAKE_X) / LAKE_RX, dz = (z - LAKE_Z) / LAKE_RZ;
        double q = Math.sqrt(dx * dx + dz * dz);
        return q > 2 ? q : q + 0.12 * value(x / 350, z / 350, 71);
    }

    private static double land(double x, double z) {
        double valley = 2050 + 16 * smooth(-1000, -4000, x) + 3 * value(x / 600, z / 600, 1)
                + 28 * Math.exp(-(x * x + z * z) / (350.0 * 350.0));

        // Range: N-S crest near x = -8000, east foot near x = -4000.
        double sx = x - SUMMIT_X, sz = z - SUMMIT_Z;
        double away = smooth(200, 1500, Math.abs(sz));
        double crest = SUMMIT_X + away * (700 * value(z / 2600, 0.5, 2) - 300);
        double d = x - crest;
        double reach = d > 0 ? 4400 : 5500;
        double env = Math.max(0, 1 - Math.abs(d) / reach);
        double mountain = 0;
        if (env > 0) {
            double wx = x + 220 * value(x / 500, z / 500, 3), wz = z + 220 * value(x / 500, z / 500, 4);
            double teeth = ridged(wz / 1100, wx / 2600, 10, 3);      // peaks and E-W canyons
            double crags = ridged(wx / 420, wz / 420, 20, 4);
            double ends = 1 - smooth(7000, 14000, Math.abs(z));
            double peak = 700 + 900 * teeth;
            mountain = ends * Math.pow(env, 1.45) * (peak + 420 * (crags - 0.55) * Math.min(1, env * 2));
        }
        double h = valley + Math.max(0, mountain);

        // Main summit (exactly SUMMIT_M at its apex) and its neighbouring towers.
        double r = Math.sqrt(sx * sx + sz * sz);
        h = Math.max(h, horn(x, z, sx, sz, SUMMIT_M, 1.35, 0.4));
        h = Math.max(h, horn(x, z, sx + 250, sz - 750, 3940, 1.6, 1.1));  // north tower
        h = Math.max(h, horn(x, z, sx + 500, sz + 650, 3900, 1.5, 0.0));  // south tower
        h = Math.max(h, horn(x, z, sx - 1300, sz + 150, 3750, 1.3, 0.8)); // eastern buttress
        // Soft ceiling keeps every other peak below the main summit.
        double cap = SUMMIT_M - 250 + 250 * smooth(0, 900, 900 - r);
        if (h > cap - 200) h = cap - 200 * Math.exp(-(h - cap + 200) / 200);
        return r < 1 ? SUMMIT_M : h;
    }

    /** A four-ridged pyramid peak that fades into its surroundings; dx/dz are from its apex. */
    private static double horn(double x, double z, double dx, double dz, double top, double steep, double turn) {
        double r = Math.sqrt(dx * dx + dz * dz);
        if (r >= 2600) return 0;
        double a = Math.atan2(dz, dx) + 0.5 * value(x / 420, z / 420, 31);
        double arete = Math.pow(Math.abs(Math.cos(2 * a + turn)), 3);
        double rough = smooth(0, 160, r) * 200 * (ridged(x / 260, z / 260, 30, 4) - 0.6);
        return top - r * (steep - 0.65 * arete) * (1 - 0.00012 * r) + rough - 2000 * smooth(1300, 2600, r);
    }
}
