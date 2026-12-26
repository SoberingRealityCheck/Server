package dev.elysium.teton;

import java.util.ArrayList;
import java.util.List;

/**
 * Conifer forest from rules and seeded noise, not from a map of real trees. One candidate tree per
 * jittered grid cell; how likely it is to stand depends on height, slope, aspect, water and clumping.
 */
final class Forest {
    private static final int CELL = 4;
    /** Widest crown, in blocks from the trunk. */
    static final int REACH = 3;
    static final double TREELINE_M = 3050;
    private static final int[] NEAR = {40, 110, 220};

    /** A trunk at (x,z) standing on ground block {@code base}; its top block is base + height. */
    record Tree(int x, int z, int base, int height, int crownBase, double radius, boolean snag) {
        int top() {
            return base + height;
        }

        Material at(int bx, int y, int bz) {
            int up = y - base;
            if (up < 1 || up > height) return null;
            int dx = bx - x, dz = bz - z;
            if (dx == 0 && dz == 0) return up < height - 1 || snag ? Material.LOG : Material.LEAVES;
            if (snag || up < crownBase) return null;
            // A cone, pinched on every other layer so the branches read as tiers.
            double r = radius * (height - up) / (double) Math.max(1, height - crownBase) + 0.7;
            if (((height - up) & 1) == 0) r -= 0.8;
            return dx * dx + dz * dz <= r * r ? Material.LEAVES : null;
        }
    }

    private final Elevation elevation;
    private final long seed;

    Forest(Elevation elevation, long seed) {
        this.elevation = elevation;
        this.seed = seed;
    }

    /** Share of ground under forest around (x,z), 0 to 1. */
    double density(double x, double z) {
        if (elevation.water(x, z)) return 0;
        double h = elevation.height(x, z);
        int s = (int) seed;
        double treeline = TREELINE_M + 90 * TerrainNoise.value(x / 240, z / 240, s + 201)
                + 35 * TerrainNoise.value(x / 40, z / 40, s + 202);
        if (h >= treeline) return 0;
        double dx = (elevation.height(x + 3, z) - elevation.height(x - 3, z)) / 6;
        double dz = (elevation.height(x, z + 3) - elevation.height(x, z - 3)) / 6;
        double slope = Math.sqrt(dx * dx + dz * dz);
        double d = 1 - TerrainNoise.smooth(0.75, 1.15, slope);
        d *= TerrainNoise.smooth(0, 220, treeline - h);
        // Height rising southward (+z) is a north face: cooler, damper, thicker forest.
        d *= 1 + 0.45 * Math.max(-1, Math.min(1, dz / 0.4));
        // The flat valley floor is sagebrush, except near water (riverside woods, lakeshore moraines).
        double flat = (1 - TerrainNoise.smooth(0.1, 0.28, slope)) * (1 - TerrainNoise.smooth(2130, 2220, h));
        if (flat > 0) {
            d *= 1 - 0.97 * flat * (1 - nearWater(x, z));
        }
        // Stands and meadows at two sizes.
        double clump = 0.65 * TerrainNoise.value(x / 190, z / 190, s + 203)
                + 0.35 * TerrainNoise.value(x / 48, z / 48, s + 204);
        d *= TerrainNoise.smooth(-0.35, 0.15, clump);
        return Math.max(0, Math.min(1, d));
    }

    /** 1 beside water, falling to 0 a few hundred blocks away. */
    private double nearWater(double x, double z) {
        for (int k = 0; k < NEAR.length; k++) {
            int r = NEAR[k];
            // Diagonals too, so the edge of the woods is not a cross-shaped stencil of the shore.
            int q = r * 7 / 10;
            if (elevation.water(x + r, z) || elevation.water(x - r, z) || elevation.water(x, z + r)
                    || elevation.water(x, z - r) || elevation.water(x + q, z + q) || elevation.water(x - q, z - q)
                    || elevation.water(x + q, z - q) || elevation.water(x - q, z + q)) {
                return 1 - (double) k / NEAR.length;
            }
        }
        return 0;
    }

    /** Trees whose crowns can reach the 16 by 16 column at (x0,z0); ground gives a column's top block. */
    List<Tree> near(int x0, int z0, Ground ground) {
        List<Tree> trees = new ArrayList<>();
        for (int cz = Math.floorDiv(z0 - REACH, CELL); cz <= Math.floorDiv(z0 + 15 + REACH, CELL); cz++) {
            for (int cx = Math.floorDiv(x0 - REACH, CELL); cx <= Math.floorDiv(x0 + 15 + REACH, CELL); cx++) {
                Tree t = tree(cx, cz, ground);
                if (t != null && t.x >= x0 - REACH && t.x <= x0 + 15 + REACH
                        && t.z >= z0 - REACH && t.z <= z0 + 15 + REACH) {
                    trees.add(t);
                }
            }
        }
        return trees;
    }

    interface Ground {
        int at(int x, int z);
    }

    private Tree tree(int cx, int cz, Ground ground) {
        long bits = mix(seed ^ cx * 0x9E3779B97F4A7C15L ^ cz * 0xC2B2AE3D27D4EB4FL);
        int x = cx * CELL + (int) (bits & 3), z = cz * CELL + (int) (bits >>> 2 & 3);
        double chance = (bits >>> 8 & 0xFFFF) / 65536.0;
        double density = density(x + 0.5, z + 0.5);
        if (chance >= density) return null;
        int base = ground.at(x, z);
        double random = (bits >>> 24 & 0xFFFF) / 65536.0;
        // Whole stands share an age, and everything shrinks to shrubs toward the tree line.
        double stand = 1 + 0.35 * TerrainNoise.value(x / 110.0, z / 110.0, (int) seed + 205);
        double shelter = 0.15 + 0.85 * TerrainNoise.smooth(0, 320, TREELINE_M - base);
        int height = Math.max(2, (int) Math.round((9 + 17 * random * random + 3 * random) * stand * shelter));
        // Lower, older stands are lodgepole pine: a bare trunk under a narrow crown.
        boolean pine = base < 2450 + 150 * TerrainNoise.value(x / 300.0, z / 300.0, (int) seed + 206);
        double bare = pine ? 0.4 + 0.2 * ((bits >>> 40 & 255) / 255.0) : 0.1;
        double radius = Math.min(REACH - 0.7, height * (pine ? 0.09 : 0.14) * (0.8 + 0.4 * ((bits >>> 48 & 255) / 255.0)));
        boolean snag = (bits >>> 56) < 6;
        return new Tree(x, z, base, height, Math.max(1, (int) (height * bare)), radius, snag);
    }

    private static long mix(long v) {
        v = (v ^ (v >>> 30)) * 0xBF58476D1CE4E5B9L;
        v = (v ^ (v >>> 27)) * 0x94D049BB133111EBL;
        return v ^ (v >>> 31);
    }
}
