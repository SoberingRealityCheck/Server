package dev.elysium.atlas;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a world has already been built from, so that a rebaked or extended atlas can be installed in it.
 *
 * Minecraft never regenerates a saved chunk; the only damage a new atlas can do is a cliff where a new chunk meets an
 * old one. So each chunk is noted as its terrain is filled: at 16 points, its ground (with local hills) and the relief
 * that sets how rough Tectonic makes it, appended to seen.bin in the world's elysium_atlas folder. When the world is next opened, new terrain near a note that disagrees with the installed atlas
 * is bent to meet it, fading back to the atlas over blend_blocks. Where atlas and notes agree nothing changes.
 *
 * Only notes present when the world was opened bend the terrain; a chunk's first note is the one that stands.
 */
final class Explored implements AutoCloseable {
    /** The installed atlas at a column, without any bending: {ground with hills (blocks), relief (metres)}. */
    interface Ground { double[] at(int x, int z); }
    static final int HEIGHT = 0, RELIEF = 1;
    private static final int CHANNELS = 2;

    private static final int MAGIC = 0x45455345 /* "ESEE" */, VERSION = 2, HEADER = 8;
    private static final int SIDE = 4, SPACING = 16 / SIDE, FIRST = SPACING / 2, RECORD = 8 + SIDE * SIDE * CHANNELS * 2;
    private static final double FLAT = 4;          // blocks around a note that take its height exactly
    private static final double[] UNIT = {0.125, 20};   // what one stored step is worth: blocks, metres
    private static final double[] SAME = {0.25, 20};    // smaller differences are rounding
    private static final float[] NO_CHANGE = new float[CHANNELS];
    private static final float[] NONE = new float[0];
    private static final int LATTICE = 4, LATTICE_CAP = 1 << 18;

    private final Map<Long, short[]> notes = new HashMap<>();      // as loaded; never changed afterwards
    private final java.util.Set<Long> noted = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<Long, float[]> differences = new ConcurrentHashMap<>();   // NONE = agrees
    private final ConcurrentHashMap<Long, Boolean> near = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, float[]> lattice = new ConcurrentHashMap<>();
    private final Ground ground;
    private final int reach;
    private final FileChannel out;

    /** Reads dir/seen.bin, creating it if absent. With write false (the preview) the file is left alone. */
    Explored(Path dir, Ground ground, int reach, boolean write) throws IOException {
        this.ground = ground;
        this.reach = reach;
        Path file = dir.resolve("seen.bin");
        long good = 0;
        if (Files.exists(file)) {
            ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
            if (b.remaining() >= HEADER) {
                if (b.getInt() != MAGIC || b.getInt() != VERSION) throw new IOException("not an explored-land file: " + file);
                while (b.remaining() >= RECORD) {          // a half-written last record is dropped
                    long k = key(b.getInt(), b.getInt());
                    short[] h = new short[SIDE * SIDE * CHANNELS];
                    for (int i = 0; i < h.length; i++) h[i] = b.getShort();
                    notes.putIfAbsent(k, h);
                }
                good = HEADER + (long) (b.position() - HEADER);
            }
        }
        noted.addAll(notes.keySet());
        if (!write) { out = null; return; }
        Files.createDirectories(dir);
        out = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        out.truncate(good);
        out.position(good);
        if (good == 0) write(ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN).putInt(MAGIC).putInt(VERSION));
    }

    int size() { return noted.size(); }

    private static long key(int cx, int cz) { return (long) cx << 32 ^ (cz & 0xffffffffL); }

    private synchronized void write(ByteBuffer b) throws IOException {
        b.flip();
        while (b.hasRemaining()) out.write(b);
    }

    /** Notes a chunk as it is being generated. */
    void note(int cx, int cz) {
        if (out == null || !noted.add(key(cx, cz))) return;
        ByteBuffer b = ByteBuffer.allocate(RECORD).order(ByteOrder.LITTLE_ENDIAN).putInt(cx).putInt(cz);
        for (int s = 0; s < SIDE * SIDE; s++) {
            int x = sampleX(cx, s), z = sampleZ(cz, s);
            double[] now = ground.at(x, z);
            float[] bent = correction(x, z);
            for (int c = 0; c < CHANNELS; c++)
                b.putShort((short) Math.clamp(Math.round((now[c] + bent[c]) / UNIT[c]), Short.MIN_VALUE, Short.MAX_VALUE));
        }
        try { write(b); } catch (IOException e) { Atlas.LOG.error("Could not note explored chunk {} {}", cx, cz, e); }
    }

    private static int sampleX(int cx, int s) { return cx * 16 + FIRST + s % SIDE * SPACING; }
    private static int sampleZ(int cz, int s) { return cz * 16 + FIRST + s / SIDE * SPACING; }

    /** Noted minus installed at a chunk's samples, or NONE. */
    private float[] difference(long k) {
        float[] d = differences.get(k);
        if (d != null) return d;
        short[] h = notes.get(k);
        d = NONE;
        if (h != null) {
            int cx = (int) (k >> 32), cz = (int) k;
            float[] f = new float[h.length];
            boolean any = false;
            for (int s = 0; s < SIDE * SIDE; s++) {
                double[] now = ground.at(sampleX(cx, s), sampleZ(cz, s));
                for (int c = 0; c < CHANNELS; c++) {
                    double diff = h[s * CHANNELS + c] * UNIT[c] - now[c];
                    if (Math.abs(diff) > SAME[c]) { f[s * CHANNELS + c] = (float) diff; any = true; }
                }
            }
            if (any) d = f;
        }
        differences.put(k, d);
        return d;
    }

    private int chunkReach() { return (reach >> 4) + 2; }

    /** Whether any note that disagrees with the atlas is close enough to matter in this chunk. */
    private boolean nearChange(int cx, int cz) {
        Boolean v = near.get(key(cx, cz));
        if (v != null) return v;
        int r = chunkReach();
        boolean found = false;
        for (int i = -r; i <= r && !found; i++)
            for (int j = -r; j <= r && !found; j++) {
                long k = key(cx + i, cz + j);
                found = notes.containsKey(k) && difference(k) != NONE;
            }
        near.put(key(cx, cz), found);
        return found;
    }

    /** What to add to the installed atlas at a column: {blocks of height, metres of relief}. Not to be modified. */
    float[] correction(int x, int z) {
        if (notes.isEmpty() || !nearChange(x >> 4, z >> 4)) return NO_CHANGE;
        int x0 = Math.floorDiv(x, LATTICE) * LATTICE, z0 = Math.floorDiv(z, LATTICE) * LATTICE;
        float fx = (x - x0) / (float) LATTICE, fz = (z - z0) / (float) LATTICE;
        float[] a = corner(x0, z0), b = corner(x0 + LATTICE, z0), c = corner(x0, z0 + LATTICE), d = corner(x0 + LATTICE, z0 + LATTICE);
        float[] out = new float[CHANNELS];
        for (int i = 0; i < CHANNELS; i++) out[i] = (1 - fz) * ((1 - fx) * a[i] + fx * b[i]) + fz * ((1 - fx) * c[i] + fx * d[i]);
        return out;
    }

    private float[] corner(int x, int z) {
        long k = key(x, z);
        float[] v = lattice.get(k);
        if (v != null) return v;
        v = solve(x, z);
        if (lattice.size() > LATTICE_CAP) lattice.clear();
        lattice.put(k, v);
        return v;
    }

    /**
     * The difference carried by the nearest notes (those that agree count too, pulling it toward zero), faded out with
     * the distance to the nearest of them.
     */
    private float[] solve(int x, int z) {
        int cx = x >> 4, cz = z >> 4, r = chunkReach();
        double best = Double.POSITIVE_INFINITY;
        java.util.ArrayList<long[]> found = new java.util.ArrayList<>();
        for (int ring = 0; ring <= r && (ring - 1) * 16 <= best + 16; ring++)
            for (int i = -ring; i <= ring; i++)
                for (int j = -ring; j <= ring; j++) {
                    if (Math.max(Math.abs(i), Math.abs(j)) != ring || !notes.containsKey(key(cx + i, cz + j))) continue;
                    for (int s = 0; s < SIDE * SIDE; s++) {
                        double dx = (cx + i) * 16 + FIRST + s % SIDE * SPACING - x, dz = (cz + j) * 16 + FIRST + s / SIDE * SPACING - z;
                        double d = Math.sqrt(dx * dx + dz * dz);
                        best = Math.min(best, d);
                    }
                    found.add(new long[]{cx + i, cz + j});
                }
        if (best >= reach) return NO_CHANGE;
        double[] sum = new double[CHANNELS];
        double weights = 0;
        for (long[] c : found) {
            float[] diff = difference(key((int) c[0], (int) c[1]));
            for (int s = 0; s < SIDE * SIDE; s++) {
                double dx = c[0] * 16 + FIRST + s % SIDE * SPACING - x, dz = c[1] * 16 + FIRST + s / SIDE * SPACING - z;
                double d = Math.sqrt(dx * dx + dz * dz), taper = 1 - (d - best) / 16;
                if (taper <= 0) continue;
                double w = taper * taper / (d * d * d * d + 0.25);
                weights += w;
                if (diff != NONE) for (int i = 0; i < CHANNELS; i++) sum[i] += w * diff[s * CHANNELS + i];
            }
        }
        double t = Math.clamp((reach - best) / Math.max(1, reach - FLAT), 0, 1);
        float[] out = new float[CHANNELS];
        if (weights > 0) for (int i = 0; i < CHANNELS; i++) out[i] = (float) (sum[i] / weights * t * t * (3 - 2 * t));
        return out;
    }

    /** {chunks noted before this session, those whose ground differs from the installed atlas}. */
    int[] changes() {
        int changed = 0;
        for (long k : notes.keySet()) if (difference(k) != NONE) changed++;
        return new int[]{notes.size(), changed};
    }

    @Override
    public void close() {
        if (out == null) return;
        try { out.close(); } catch (IOException e) { Atlas.LOG.error("Could not close the explored-land file", e); }
    }
}
