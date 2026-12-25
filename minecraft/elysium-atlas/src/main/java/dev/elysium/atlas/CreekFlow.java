package dev.elysium.atlas;

import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ConcurrentHashMap;

/** Which way creek water runs, column by column, for {@code CreekFlowMixin} and {@code CreekBoatMixin}. */
public final class CreekFlow {
    private static final byte[] DRY = new byte[0];
    private static final Vec3[] HEADING = new Vec3[65];     // [0] stays null: a dry column in a creek chunk
    static {
        for (int i = 1; i <= 64; i++) HEADING[i] = new Vec3(Math.cos((i - 1) * Math.PI / 32), 0, Math.sin((i - 1) * Math.PI / 32));
    }
    private final ConcurrentHashMap<Long, byte[]> headings = new ConcurrentHashMap<>();
    private final Creeks creeks;

    CreekFlow(Creeks creeks) { this.creeks = creeks; }

    /**
     * Downstream unit vector at a column a creek covers, else null. Segments run upstream to downstream, so the
     * direction is simply end minus start. Worked out once per chunk: this is asked for every water surface meshed
     * and every entity in water.
     */
    public Vec3 flow(int x, int z) {
        long k = (long) (x >> 4) << 32 ^ ((z >> 4) & 0xffffffffL);
        byte[] c = headings.get(k);
        if (c == null) {
            if (headings.size() > 8192) headings.clear();
            headings.put(k, c = chunkHeadings(x & ~15, z & ~15));
        }
        return c.length == 0 ? null : HEADING[c[(z & 15) << 4 | (x & 15)]];
    }

    private byte[] chunkHeadings(int x0, int z0) {
        float[] seg = creeks.tile(Math.floorDiv(x0, Creeks.TILE), Math.floorDiv(z0, Creeks.TILE));
        byte[] out = null;
        double[] best = null;
        for (int o = 0; o < seg.length; o += Creeks.SEG) {
            float ax = seg[o], az = seg[o + 1], bx = seg[o + 2], bz = seg[o + 3];
            float reach = Math.max(seg[o + 4], seg[o + 5]);
            if (Math.max(ax, bx) + reach < x0 || Math.min(ax, bx) - reach > x0 + 16
                    || Math.max(az, bz) + reach < z0 || Math.min(az, bz) - reach > z0 + 16) continue;
            double dx = bx - ax, dz = bz - az, len2 = dx * dx + dz * dz;
            if (len2 == 0) continue;
            byte heading = (byte) (1 + Math.floorMod(Math.round(Math.atan2(dz, dx) * 32 / Math.PI), 64L));
            for (int i = 0; i < 256; i++) {
                double x = x0 + (i & 15) + 0.5, z = z0 + (i >> 4) + 0.5;
                double t = Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / len2));
                double d = Math.hypot(x - ax - t * dx, z - az - t * dz);
                if (d > seg[o + 4] + t * (seg[o + 5] - seg[o + 4])) continue;
                if (out == null) {
                    out = new byte[256];
                    best = new double[256];
                    java.util.Arrays.fill(best, Double.MAX_VALUE);
                }
                if (d < best[i]) { best[i] = d; out[i] = heading; }
            }
        }
        return out == null ? DRY : out;
    }
}
