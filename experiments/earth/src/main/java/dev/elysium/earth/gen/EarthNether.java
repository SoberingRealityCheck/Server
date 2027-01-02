package dev.elysium.earth.gen;

import dev.elysium.atlas.nether.HangingRoof;
import dev.elysium.atlas.nether.NetherLand;
import dev.elysium.atlas.nether.NetherMap;
import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.gen.Explored;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

/**
 * The Nether of the 1:1 Earth: North America inverted at 200 blocks to one. Its map has one bit per Nether block, ground
 * under seas, lakes and the larger rivers, lava under land; bake/bake_nether.py writes it and describes the file.
 */
public final class EarthNether implements NetherMap.Overworld {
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

    // ------------------------------------------------------------------ land visited before

    /**
     * What visited land was made from: the weight of the ground in 255ths, its top, the roof and the kind of land, each in a folder of its own.
     * The game keeps a made chunk whole, but makes its neighbours with the map and the mods of the day. They are bent to meet it.
     */
    private record Kept(Explored ground, Explored floor, Explored roof, Explored land, Path laidFile, Map<String, long[]> laidBefore, Map<String, long[]> laid, java.util.concurrent.ConcurrentLinkedQueue<String> unwritten) {}
    private volatile Kept kept;
    private static volatile EarthNether current;

    /** Before the Nether loads: the folder its notes are in, which need not exist, and what makes its land from now on. */
    void remember(Path folder, String edition) throws IOException {
        // A line for each great thing laid out: kind, cell, numbers. The last of a cell counts; one cut short by a crash is left out.
        Path file = folder.resolve("laid.txt");
        Map<String, long[]> before = new java.util.HashMap<>();
        if (Files.exists(file)) {
            String all = Files.readString(file);
            for (String line : all.substring(0, all.lastIndexOf('\n') + 1).split("\n")) {
                String[] p = line.split(" ");
                if (p.length < 3) continue;
                try { before.put(p[0] + " " + p[1] + " " + p[2], java.util.Arrays.stream(p).skip(3).mapToLong(Long::parseLong).toArray()); }
                catch (NumberFormatException damaged) { Cubic.LOGGER.warn("A damaged line in {}: {}", file, line); }
            }
        }
        kept = new Kept(new Explored(folder.resolve("ground"), edition), new Explored(folder.resolve("floor"), edition), new Explored(folder.resolve("roof"), edition), new Explored(folder.resolve("land"), edition),
                file, before, new java.util.concurrent.ConcurrentHashMap<>(before), new java.util.concurrent.ConcurrentLinkedQueue<>());
        current = this;
    }

    /** Once, as the game starts (fabric.mod.json). */
    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> { if (server.getTickCount() % 100 == 0) flush(); });
        ServerLifecycleEvents.AFTER_SAVE.register((server, flush, force) -> flush());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { flush(); current = null; });
    }

    private static synchronized void flush() {
        EarthNether nether = current;
        if (nether == null) return;
        try {
            // First, so that no noted land is without them. A new line first: the last may have been cut short.
            StringBuilder lines = new StringBuilder();
            for (String line; (line = nether.kept.unwritten.poll()) != null; ) lines.append('\n').append(line);
            if (!lines.isEmpty()) {
                Files.createDirectories(nether.kept.laidFile.getParent());
                Files.writeString(nether.kept.laidFile, lines.append('\n'), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            }
            nether.kept.ground.flush();
            nether.kept.floor.flush();
            nether.kept.roof.flush();
            nether.kept.land.flush();
        } catch (IOException failure) { Cubic.LOGGER.error("Could not write the notes on explored land in the Nether", failure); }
    }

    @Override public void filling(int cx, int cz) {
        Kept k = kept;
        if (k == null || k.ground.noted(cx, cz)) return;
        int[] ground = new int[256], floor = new int[256], roof = new int[256], land = new int[256];
        NetherMap map = NetherMap.get();
        for (int i = 0; i < 256; i++) {
            int x = (cx << 4) + (i & 15), z = (cz << 4) + (i >> 4);
            double g = map.ground(x, z);
            ground[i] = g < 0 ? -1 : (int) Math.round(g * 255);
            floor[i] = (int) Math.ceil(map.floor(x, z, Math.max(0, g)));
            roof[i] = HangingRoof.at(x, z);
            land[i] = NetherLand.get().noted(x, z);
        }
        k.floor.add(cx, cz, floor);
        k.roof.add(cx, cz, roof);
        k.land.add(cx, cz, land);
        k.ground.add(cx, cz, ground);
    }

    /** What a thread last asked about each of 64 by 64 columns: {@code x, z, ground, floor shift}. */
    private final ThreadLocal<int[][]> bent = ThreadLocal.withInitial(() -> new int[4096][]);

    private int[] bent(Kept k, int x, int z) {
        int[][] known = bent.get();
        int slot = (z & 63) << 6 | x & 63;
        int[] b = known[slot];
        if (b != null && b[0] == x && b[1] == z) return b;
        int made = weight(x, z), ground = k.ground.noted(x >> 4, z >> 4) ? k.ground.keep(this::weight, x, z) : made < 0 ? -1 : bentWeight(k, x, z);
        int top = top(x, z, ground);
        // The floor's own rule may have changed as well: compared with what it says of the ground as it is here.
        int shift = k.floor.keep((fx, fz) -> fx == x && fz == z ? top : top(fx, fz, k.ground.keep(this::weight, fx, fz)), x, z) - top;
        return known[slot] = new int[]{x, z, ground, shift};
    }

    /** Bent past either end it stays sea or land: less than nothing would be off the map, which is solid rock. */
    private int bentWeight(Kept k, int x, int z) { return Math.clamp(k.ground.keep(this::weight, x, z), 0, 255); }

    private static int top(int x, int z, int ground) { return (int) Math.ceil(NetherMap.get().made(x, z, Math.max(0, ground) / 255.0)); }

    @Override public double ground(int x, int z) {
        Kept k = kept;
        int ground = k == null || !k.ground.mixed() ? weight(x, z) : bent(k, x, z)[2];
        return ground < 0 ? -1 : ground / 255.0;
    }

    @Override public int floorShift(int x, int z) {
        Kept k = kept;
        return k == null || !k.floor.mixed() ? 0 : bent(k, x, z)[3];
    }

    @Override public int roof(int x, int z, int made) {
        Kept k = kept;
        return k == null || !k.roof.mixed() ? made : k.roof.keep((rx, rz) -> rx == x && rz == z ? made : HangingRoof.made(rx, rz), x, z);
    }

    @Override public int oldRoof(int x, int z) {
        Kept k = kept;
        return k == null ? -1 : k.roof.old(x, z, -1);
    }

    @Override public int oldLand(int x, int z) {
        Kept k = kept;
        return k == null ? -1 : k.land.old(x, z, -1);
    }

    /** Along the edges of old land about a chunk: x, z, what is noted there and whether that would be of another kind now, one after the other. Empty if none would. */
    private final Map<Long, int[]> edges = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int EDGE_STEP = 5;

    private int[] edges(Explored land, int cx, int cz, int far) {
        long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
        int[] known = edges.get(key);
        if (known != null) return known;
        boolean changed = false;
        var found = new it.unimi.dsi.fastutil.ints.IntArrayList();
        if (land.oldWithin((cx << 4) + 8, (cz << 4) + 8, far + 12)) {
            int reach = (far >> 4) + 1;
            for (int j = cz - reach; j <= cz + reach; j++) for (int i = cx - reach; i <= cx + reach; i++) {
                if (!land.foreign(i, j)) continue;
                for (int side = 0; side < 4; side++) {
                    if (land.foreign(i + (side == 0 ? -1 : side == 1 ? 1 : 0), j + (side == 2 ? -1 : side == 3 ? 1 : 0))) continue;
                    for (int n = 0; n < 16; n += EDGE_STEP) {
                        int x = (i << 4) + (side == 0 ? 0 : side == 1 ? 15 : n), z = (j << 4) + (side == 2 ? 0 : side == 3 ? 15 : n);
                        int old = land.old(x, z, 0);
                        boolean other = NetherLand.get().made(x, z) >> 10 != old >> 10;
                        changed |= other;
                        found.add(x); found.add(z); found.add(old); found.add(other ? 1 : 0);
                    }
                }
            }
        }
        if (edges.size() > 4096) edges.clear();
        edges.put(key, known = changed ? found.toIntArray() : new int[0]);
        return known;
    }

    @Override public double nearOld(int x, int z, int far, double[] share, double[] inside) {
        Kept k = kept;
        if (k == null || !k.land.mixed()) return 0;
        int[] edge = edges(k.land, x >> 4, z >> 4, far);
        double least = (double) far * far, sum = 0;
        for (int i = 0; i < edge.length; i += 4) {
            double dx = edge[i] - x, dz = edge[i + 1] - z, d = dx * dx + dz * dz, w = 1 / (d * d);
            int kind = edge[i + 2] >> 10;
            if (kind >= share.length) continue;
            if (edge[i + 3] == 1) least = Math.min(least, d);
            sum += w;
            share[kind] += w;
            inside[kind] += w * (edge[i + 2] & 1023);
        }
        if (sum == 0) return 0;
        for (int i = 0; i < share.length; i++) if (share[i] > 0) { inside[i] /= share[i]; share[i] /= sum; }
        return 1 - Math.sqrt(least) / far;
    }

    @Override public boolean old(int x, int z, int reach) {
        Kept k = kept;
        return k != null && k.ground.oldWithin(x, z, reach);
    }

    @Override public long[] laid(String kind, int i, int j) {
        Kept k = kept;
        return k == null ? null : k.laidBefore.get(kind + " " + i + " " + j);
    }

    @Override public void lay(String kind, int i, int j, long[] numbers) {
        Kept k = kept;
        if (k == null) return;
        String cell = kind + " " + i + " " + j;
        long[] last = k.laid.put(cell, numbers);
        if (last == null ? numbers.length == 0 : java.util.Arrays.equals(last, numbers)) return;
        StringBuilder line = new StringBuilder(cell);
        for (long n : numbers) line.append(' ').append(n);
        k.unwritten.add(line.toString());
    }

    // ------------------------------------------------------------------ the map

    /** Ground weight in 255ths as the map has it, or -1 off it. */
    private int weight(int x, int z) {
        int i = Math.floorDiv(x, SIZE) - tx0, j = Math.floorDiv(z, SIZE) - tz0;
        if (i < 0 || j < 0 || i >= across || j >= down) return -1;
        int tile = j * across + i;
        Last l = last.get();
        if (l == null || l.tile != tile) last.set(l = new Last(tile, weights(tile)));
        return l.weights[Math.floorMod(z, SIZE) * SIZE + Math.floorMod(x, SIZE)] & 255;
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
