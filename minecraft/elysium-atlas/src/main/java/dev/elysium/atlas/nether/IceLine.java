package dev.elysium.atlas.nether;

import dev.elysium.atlas.Atlas;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Where the frozen transit line runs: the centrelines of the overworld's rivers, in Nether blocks.
 * bake/bake_nether_lines.py writes them.
 */
public final class IceLine {
    /** Half width of everything the line builds; also how far its biome reaches. */
    public static final double REACH = 7.0;
    private static final int BUCKET = 64;

    private static volatile IceLine instance;
    private final Map<Long, float[][]> buckets = new HashMap<>();

    /** Distance to the nearest centreline, arc length along it (blocks), its unit direction and which side. */
    public record Hit(double distance, double along, double dirX, double dirZ, double side) {}

    private IceLine() {
        Map<Long, List<float[]>> build = new HashMap<>();
        double m = NetherMap.SCALE * Atlas.get().metresPerBlock;
        try (InputStream in = IceLine.class.getResourceAsStream("/data/elysium_atlas/nether/lines.bin.gz");
             DataInputStream d = new DataInputStream(new GZIPInputStream(in, 1 << 16))) {
            if (d.readInt() != 0x454e544c) throw new IOException("bad nether lines");
            int n = Integer.reverseBytes(d.readInt());
            for (int i = 0; i < n; i++) {
                float[] s = new float[5];
                for (int k = 0; k < 5; k++) s[k] = (float) (Float.intBitsToFloat(Integer.reverseBytes(d.readInt())) / m);
                int pad = (int) REACH + 2;
                for (int bz = Math.floorDiv((int) Math.floor(Math.min(s[1], s[3])) - pad, BUCKET); bz <= Math.floorDiv((int) Math.ceil(Math.max(s[1], s[3])) + pad, BUCKET); bz++)
                    for (int bx = Math.floorDiv((int) Math.floor(Math.min(s[0], s[2])) - pad, BUCKET); bx <= Math.floorDiv((int) Math.ceil(Math.max(s[0], s[2])) + pad, BUCKET); bx++)
                        build.computeIfAbsent(key(bx, bz), k -> new ArrayList<>()).add(s);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        build.forEach((k, v) -> buckets.put(k, v.toArray(float[][]::new)));
    }

    public static IceLine get() {
        IceLine l = instance;
        if (l == null) {
            synchronized (IceLine.class) {
                l = instance;
                if (l == null) instance = l = new IceLine();
            }
        }
        return l;
    }

    private static long key(int bx, int bz) { return (long) bx << 32 ^ (bz & 0xffffffffL); }

    /** The nearest centreline within REACH of a Nether block, or null. */
    public Hit nearest(int x, int z) {
        float[][] segments = buckets.get(key(Math.floorDiv(x, BUCKET), Math.floorDiv(z, BUCKET)));
        if (segments == null) return null;
        double px = x + 0.5, pz = z + 0.5, best = REACH * REACH;
        float[] hit = null;
        double at = 0;
        for (float[] s : segments) {
            double dx = s[2] - s[0], dz = s[3] - s[1], len2 = dx * dx + dz * dz;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - s[0]) * dx + (pz - s[1]) * dz) / len2));
            double ex = px - s[0] - t * dx, ez = pz - s[1] - t * dz, d2 = ex * ex + ez * ez;
            if (d2 <= best) { best = d2; hit = s; at = t; }
        }
        if (hit == null) return null;
        double dx = hit[2] - hit[0], dz = hit[3] - hit[1], len = Math.max(1e-6, Math.hypot(dx, dz));
        double side = Math.signum(dx * (pz - hit[1]) - dz * (px - hit[0]));
        return new Hit(Math.sqrt(best), hit[4] + at * len, dx / len, dz / len, side);
    }
}
