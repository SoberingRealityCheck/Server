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
    public static final double REACH = 12.0;
    private static final int BUCKET = 64;
    /** Blocks between fixtures along a line: lamps and gantries take turns, every twentieth is a halt. */
    public static final int FIXTURE_SPACING = 10;

    private static volatile IceLine instance;
    private final Map<Long, float[][]> buckets = new HashMap<>();

    private final Map<Long, List<Fixture>> fixtures = new HashMap<>();

    /** Distance to the nearest centreline, in blocks. */
    public record Hit(double distance) {}

    /** A fixed spot on a line: its position, the line's unit direction there, its number and the river's name. */
    public record Fixture(double x, double z, double dirX, double dirZ, int number, String river) {}

    private IceLine() {
        Map<Long, List<float[]>> build = new HashMap<>();
        NetherMap.Overworld world = NetherMap.overworld();
        double m = world != null ? 1 : NetherMap.SCALE * Atlas.get().metresPerBlock;
        try (InputStream in = world != null ? world.lines() : IceLine.class.getResourceAsStream("/data/elysium_atlas/nether/lines.bin.gz");
             DataInputStream d = new DataInputStream(new GZIPInputStream(in, 1 << 16))) {
            if (d.readInt() != 0x454e544c) throw new IOException("bad nether lines");
            String[] names = new String[d.readInt()];
            for (int i = 0; i < names.length; i++) names[i] = d.readUTF();
            int n = d.readInt();
            for (int i = 0; i < n; i++) {
                float[] s = new float[5];
                for (int k = 0; k < 5; k++) s[k] = (float) (d.readFloat() / m);
                String river = names[d.readInt()];
                int pad = (int) REACH + 2;
                for (int bz = Math.floorDiv((int) Math.floor(Math.min(s[1], s[3])) - pad, BUCKET); bz <= Math.floorDiv((int) Math.ceil(Math.max(s[1], s[3])) + pad, BUCKET); bz++)
                    for (int bx = Math.floorDiv((int) Math.floor(Math.min(s[0], s[2])) - pad, BUCKET); bx <= Math.floorDiv((int) Math.ceil(Math.max(s[0], s[2])) + pad, BUCKET); bx++)
                        build.computeIfAbsent(key(bx, bz), k -> new ArrayList<>()).add(s);
                double dx = s[2] - s[0], dz = s[3] - s[1], len = Math.hypot(dx, dz);
                for (int k = (int) Math.ceil(s[4] / FIXTURE_SPACING); len > 0 && k * FIXTURE_SPACING < s[4] + len; k++) {
                    double t = (k * FIXTURE_SPACING - s[4]) / len;
                    Fixture f = new Fixture(s[0] + t * dx, s[1] + t * dz, dx / len, dz / len, k, river);
                    fixtures.computeIfAbsent(key(Math.floorDiv((int) f.x(), BUCKET), Math.floorDiv((int) f.z(), BUCKET)), q -> new ArrayList<>()).add(f);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        build.forEach((k, v) -> buckets.put(k, v.toArray(float[][]::new)));
    }

    static void clear() { instance = null; }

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
        boolean found = false;
        for (float[] s : segments) {
            double dx = s[2] - s[0], dz = s[3] - s[1], len2 = dx * dx + dz * dz;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - s[0]) * dx + (pz - s[1]) * dz) / len2));
            double ex = px - s[0] - t * dx, ez = pz - s[1] - t * dz, d2 = ex * ex + ez * ez;
            if (d2 <= best) { best = d2; found = true; }
        }
        return found ? new Hit(Math.sqrt(best)) : null;
    }

    /** Fixtures that may reach into the chunk starting at this block. */
    public List<Fixture> fixturesNear(int x0, int z0) {
        List<Fixture> out = new ArrayList<>();
        int pad = 16;
        for (int bz = Math.floorDiv(z0 - pad, BUCKET); bz <= Math.floorDiv(z0 + 15 + pad, BUCKET); bz++)
            for (int bx = Math.floorDiv(x0 - pad, BUCKET); bx <= Math.floorDiv(x0 + 15 + pad, BUCKET); bx++)
                for (Fixture f : fixtures.getOrDefault(key(bx, bz), List.of()))
                    if (f.x() > x0 - pad && f.x() < x0 + 16 + pad && f.z() > z0 - pad && f.z() < z0 + 16 + pad) out.add(f);
        return out;
    }
}
