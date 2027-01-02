package dev.elysium.earth.gen;

import dev.elysium.atlas.nether.HangingRoof;
import dev.elysium.atlas.nether.NetherMap;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * The Nether of the 1:1 Earth: North America inverted at 200 blocks to one. Its map has one bit per Nether block, ground
 * under seas, lakes and the larger rivers, lava under land; bake/bake_nether.py writes it and describes the file.
 */
final class EarthNether implements NetherMap.Overworld {
    private static final String DATA = "/elysium_earth/nether/";
    private static final int SIZE = 512, KEPT = 96;
    /** Shores slope over about this many blocks to each side. */
    private static final int REACH = 4;
    private static final int[] WEIGHTS = {1, 8, 28, 56, 70, 56, 28, 8, 1};      // binomial, sum 256

    private final int tx0, tz0, across, down;
    private final int[] length, offset;
    private final byte[] file;
    private final Map<Integer, byte[]> smooth = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, byte[]> e) { return size() > KEPT; }
    };
    /** The tile a thread asked last: terrain asks for neighbouring columns in turn. */
    private record Last(int tile, byte[] weights) {}
    private final ThreadLocal<Last> last = new ThreadLocal<>();

    EarthNether() {
        try (InputStream in = open("ground.bin")) {
            file = in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ByteBuffer b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt() != 0x52474E45) throw new IllegalStateException("bad nether ground");
        tx0 = b.getInt(); tz0 = b.getInt(); across = b.getInt(); down = b.getInt();
        length = new int[across * down]; offset = new int[length.length];
        int at = 20 + 4 * length.length;
        for (int i = 0; i < length.length; i++) {
            length[i] = b.getInt();
            offset[i] = at;
            at += Math.max(0, length[i]);
        }
        try (InputStream in = open("relief.bin")) {
            relief = in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ByteBuffer r = ByteBuffer.wrap(relief).order(ByteOrder.LITTLE_ENDIAN);
        if (r.getInt() != 0x4C524E45 || r.getInt() != tx0 || r.getInt() != tz0 || r.getInt() != across || r.getInt() != down || r.getInt() != HangingRoof.CELL)
            throw new IllegalStateException("bad nether relief");
        reliefAt = new int[across * down + 1];
        reliefAt[0] = 24 + 4 * across * down;
        for (int i = 0; i < across * down; i++) reliefAt[i + 1] = reliefAt[i] + r.getInt();
        reliefTiles = new java.util.concurrent.atomic.AtomicReferenceArray<>(across * down);
    }

    private static InputStream open(String name) throws IOException {
        InputStream in = EarthNether.class.getResourceAsStream(DATA + name);
        if (in == null) throw new IOException("missing " + DATA + name);
        return in;
    }

    @Override public InputStream lines() throws IOException { return open("lines.bin.gz"); }
    @Override public InputStream cities() throws IOException { return open("cities.tsv.gz"); }
    @Override public InputStream land() throws IOException { return open("land.gz"); }

    @Override public double ground(int x, int z) {
        int i = Math.floorDiv(x, SIZE) - tx0, j = Math.floorDiv(z, SIZE) - tz0;
        if (i < 0 || j < 0 || i >= across || j >= down) return -1;
        int tile = j * across + i;
        Last l = last.get();
        if (l == null || l.tile != tile) last.set(l = new Last(tile, weights(tile)));
        return (l.weights[Math.floorMod(z, SIZE) * SIZE + Math.floorMod(x, SIZE)] & 255) / 255.0;
    }

    private byte[] weights(int tile) {
        synchronized (smooth) {
            byte[] known = smooth.get(tile);
            if (known != null) return known;
        }
        byte[] made = blur(tile % across, tile / across);
        synchronized (smooth) { smooth.put(tile, made); }
        return made;
    }

    /** One tile's bits, or null where it is all one thing. */
    private byte[] bits(int i, int j) {
        int tile = j * across + i;
        if (length[tile] <= 0) return null;
        byte[] out = new byte[SIZE * SIZE / 8];
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(file, offset[tile], length[tile]);
            for (int got = 0; got < out.length; ) {
                int n = inflater.inflate(out, got, out.length - got);
                if (n == 0) throw new IllegalStateException("nether ground is cut short");
                got += n;
            }
        } catch (DataFormatException e) {
            throw new IllegalStateException(e);
        } finally {
            inflater.end();
        }
        return out;
    }

    private byte[] blur(int i, int j) {
        int wide = SIZE + 2 * REACH;
        int[] in = new int[wide * wide];
        for (int b = -1; b <= 1; b++) for (int a = -1; a <= 1; a++) {
            int ti = i + a, tj = j + b;
            boolean off = ti < 0 || tj < 0 || ti >= across || tj >= down;          // past the map's edge: as the open sea
            byte[] bits = off ? null : bits(ti, tj);
            boolean all = off || length[tj * across + ti] < 0;
            int x0 = Math.max(0, a * SIZE + REACH), x1 = Math.min(wide, (a + 1) * SIZE + REACH);
            int z0 = Math.max(0, b * SIZE + REACH), z1 = Math.min(wide, (b + 1) * SIZE + REACH);
            for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) {
                int k = (z - b * SIZE - REACH) * SIZE + x - a * SIZE - REACH;
                in[z * wide + x] = bits == null ? all ? 1 : 0 : bits[k >> 3] >> (k & 7) & 1;
            }
        }
        int[] rows = new int[wide * SIZE];
        for (int z = 0; z < wide; z++) for (int x = 0; x < SIZE; x++) {
            int sum = 0;
            for (int w = 0; w < WEIGHTS.length; w++) sum += WEIGHTS[w] * in[z * wide + x + w];
            rows[z * SIZE + x] = sum;
        }
        byte[] out = new byte[SIZE * SIZE];
        for (int z = 0; z < SIZE; z++) for (int x = 0; x < SIZE; x++) {
            int sum = 0;
            for (int w = 0; w < WEIGHTS.length; w++) sum += WEIGHTS[w] * rows[(z + w) * SIZE + x];
            out[z * SIZE + x] = (byte) (sum * 255L / 65536);
        }
        return out;
    }

    // ------------------------------------------------------------------ the land above

    /** One tile of relief.bin: {@link HangingRoof#CELL} blocks to a byte. */
    private static final int CELLS = SIZE / HangingRoof.CELL;
    private final byte[] relief;
    private final int[] reliefAt;
    private final java.util.concurrent.atomic.AtomicReferenceArray<java.lang.ref.SoftReference<byte[]>> reliefTiles;

    @Override public int relief(int cellX, int cellZ) {
        int i = Math.floorDiv(cellX, CELLS) - tx0, j = Math.floorDiv(cellZ, CELLS) - tz0;
        if (i < 0 || j < 0 || i >= across || j >= down) return 0;
        int tile = j * across + i;
        java.lang.ref.SoftReference<byte[]> kept = reliefTiles.get(tile);
        byte[] cells = kept == null ? null : kept.get();
        if (cells == null) reliefTiles.set(tile, new java.lang.ref.SoftReference<>(cells = reliefTile(tile)));
        return cells[Math.floorMod(cellZ, CELLS) * CELLS + Math.floorMod(cellX, CELLS)] & 255;
    }

    private byte[] reliefTile(int tile) {
        byte[] out = new byte[CELLS * CELLS];
        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(relief, reliefAt[tile], reliefAt[tile + 1] - reliefAt[tile]);
            for (int got = 0; got < out.length; ) {
                int n = inflater.inflate(out, got, out.length - got);
                if (n == 0) throw new IllegalStateException("nether relief is cut short");
                got += n;
            }
        } catch (DataFormatException e) {
            throw new IllegalStateException(e);
        } finally {
            inflater.end();
        }
        for (int k = 0; k < out.length; k++) if (k % CELLS != 0) out[k] += out[k - 1];
        return out;
    }
}
