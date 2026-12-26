package dev.elysium.teton;

/**
 * Which vegetation belt a place is in, for biomes: dry sagebrush on the valley flats, green montane slopes and
 * lake shores, thin alpine turf above. Borders wander with seeded noise. Thread safe.
 */
public final class Zones {
    public enum Zone { SAGEBRUSH, MONTANE, ALPINE }

    private static final int SHORE = 45;

    private final Elevation elevation;
    private final int seed;

    public Zones(Elevation elevation, long seed) {
        this.elevation = elevation;
        this.seed = (int) seed;
    }

    public Zone at(double x, double z) {
        double broad = TerrainNoise.value(x / 420, z / 420, seed + 301);
        double edge = TerrainNoise.value(x / 55, z / 55, seed + 302);
        double h = elevation.height(x, z);
        if (h > 2780 + 110 * broad + 35 * edge) return Zone.ALPINE;
        if (h > 2190 + 45 * broad + 20 * edge) return Zone.MONTANE;
        double dx = (elevation.height(x + 6, z) - elevation.height(x - 6, z)) / 12;
        double dz = (elevation.height(x, z + 6) - elevation.height(x, z - 6)) / 12;
        if (Math.sqrt(dx * dx + dz * dz) > 0.2 + 0.05 * broad + 0.04 * edge) return Zone.MONTANE;
        double reach = SHORE * (1 + 0.5 * broad + 0.3 * edge);
        return elevation.water(x, z) || elevation.water(x + reach, z) || elevation.water(x - reach, z)
                || elevation.water(x, z + reach) || elevation.water(x, z - reach) ? Zone.MONTANE : Zone.SAGEBRUSH;
    }
}
