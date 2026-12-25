package dev.elysium.atlas;

import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/**
 * Badland relief (profile key terrain.gullies): a network of narrow gullies between sharp-topped ridges and buttes,
 * in soft 2-block steps so that steep faces show the region's rock strata. Heights are in blocks above and below the
 * atlas ground, so it works on ground too flat for the roughness factor to shape.
 */
final class Gullies {
    private Gullies() {}

    private static final SimplexNoise WIDE, FINE;
    static {
        LegacyRandomSource r = new LegacyRandomSource(0x6261_646CL);
        WIDE = new SimplexNoise(r);
        FINE = new SimplexNoise(r);
    }

    static double blocks(int x, int z, double height) {
        double a = 1 - Math.abs(WIDE.getValue(x / 70.0, z / 70.0));       // 1 on a ridge line
        double b = 1 - Math.abs(FINE.getValue(x / 22.0, z / 22.0));       // side gullies
        double h = height * (a * a * (0.7 + 0.3 * b * b) - 0.35);
        double q = Math.floor(h / 2.0), t = Math.max(0, (h / 2.0 - q - 0.5) / 0.5);
        return (q + t * t * (3 - 2 * t)) * 2.0;
    }
}
