package dev.elysium.atlas;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Flat-topped buttes and mesas, raised on open ground where a region's profile asks for them (terrain: {buttes: 1}).
 * One candidate per cell of a coarse grid: a flat cap, a sheer upper face and a talus skirt, with a ragged outline.
 * They are added at run time, so they need a new jar and new chunks but no new bake.
 */
final class Buttes {
    private static final int CELL = 288;
    /** Widest footprint of one butte (cap, face and skirt), less than a cell so only the neighbours need checking. */
    private static final int REACH = 200;
    private final Atlas atlas;
    private record Butte(double x, double z, double radius, double base, double height, double phase) {}
    private static final Butte NONE = new Butte(0, 0, 0, 0, 0, 0);
    private final ConcurrentHashMap<Long, Butte> cells = new ConcurrentHashMap<>();

    Buttes(Atlas atlas) { this.atlas = atlas; }

    /** The ground height h at a column, raised if a butte stands there. */
    double raise(int x, int z, double h) {
        int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
        for (int i = cx - 1; i <= cx + 1; i++)
            for (int j = cz - 1; j <= cz + 1; j++) {
                Butte b = cells.computeIfAbsent((long) i << 32 ^ (j & 0xffffffffL), k -> place((int) (k >> 32), (int) (long) k));
                if (b == NONE) continue;
                double dx = x - b.x, dz = z - b.z, d = Math.hypot(dx, dz);
                if (d > REACH) continue;
                double angle = Math.atan2(dz, dx);
                double edge = b.radius * (1 + 0.22 * Math.sin(3 * angle + b.phase) + 0.13 * Math.sin(7 * angle + 2.7 * b.phase));
                double top;
                if (d <= edge) top = b.base + b.height;
                else if (d <= edge + 4) top = b.base + b.height * (1 - 0.6 * (d - edge) / 4);   // the sheer face
                else top = b.base + 0.4 * b.height - 0.65 * (d - edge - 4);                    // the talus
                if (top >= b.base - 12) h = Math.max(h, top);                                  // the skirt ends at the foot
            }
        return h;
    }

    private Butte place(int i, int j) {
        java.util.Random r = new java.util.Random(i * 341873128712L + j * 132897987541L + 4291);
        double x = (i + r.nextDouble()) * CELL, z = (j + r.nextDouble()) * CELL;
        double chance = r.nextDouble(), size = r.nextDouble(), tall = r.nextDouble(), phase = r.nextDouble() * 2 * Math.PI;
        if (chance >= 0.45 * Terrain.buttes(atlas, (int) x, (int) z)) return NONE;
        double radius = 14 + 46 * size * size, height = 24 + 40 * tall;
        double base = atlas.ground(x, z), far = 1.35 * radius + 45;
        // Only on open, fairly level ground, clear of water.
        for (int k = 0; k < 16; k++) {
            double a = k * Math.PI / 8, d = k % 2 == 0 ? far : 0.6 * far;
            if (Math.abs(atlas.ground(x + d * Math.cos(a), z + d * Math.sin(a)) - base) > 10) return NONE;
        }
        if (atlas.channelEdge((int) x, (int) z) < radius + 80) return NONE;
        return new Butte(x, z, radius, base, height, phase);
    }
}
