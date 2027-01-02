package io.github.pirut.chunks3.gen;

import io.github.pirut.chunks3.CubeKey;
import io.github.pirut.chunks3.Cubic;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import javax.annotation.Nullable;

/**
 * The shape of the land players have been to, so that a world outlives changes to its generator and its map. Only the cubes
 * about the ground are saved; the rock under them, the air over them and the far view are made again when needed. Made
 * from a map that has changed since, they would bury the saved ground or leave it hanging in the air.
 *
 * <p>So each visited cube column is noted: the ground, water and sky top of its 256 block columns, and the <em>edition</em>
 * (mods, datapacks and map) that made it. The first note of a column stands for good, and the generator keeps to it. Land not
 * yet visited is made by the edition of the day, bent near columns of another edition so that it meets them.
 *
 * <p>Which columns are of another edition does not change while the world runs, so neither does the land made from them.
 */
public final class Explored {
    /** The generator's own land, without regard to what was explored: ground and water, as {@link SurfaceGenerator#ground}. */
    interface Land {
        void at(int level, int x, int z, int[] out);
        /** Top water block of the sea, which is level everywhere and so never leans. */
        int sea();
    }

    /** Any other height players have seen, one number to a block column, for {@link #keep}. */
    public interface Plain { int at(int x, int z); }

    /** What is known of a cube column: ground, water and sky top by {@code z * 16 + x}. */
    record Note(int edition, int[] ground, int[] water, int[] sky) {}

    private static final int DRY = SurfaceGenerator.DRY;
    /** Cube columns along a side of a file. */
    private static final int SHIFT = 5, SIDE = 1 << SHIFT;
    private static final int KEPT_REGIONS = 256, KEPT_NOTES = 4096, KEPT_EDGES = 8192;
    /** Blocks over which new land leans towards old: this many for each block they differ by, within these bounds. */
    private static final int LEAN = 8, LEAST = 48, MOST = 192;
    private static final int REACH = MOST / 16 + 1;
    /** Blocks between the places along the edge of old land where it is compared with the new. */
    private static final int STEP = 3;
    /** Blocks from old land within which a bank keeps water from standing over a drop. */
    private static final int BANK = 2;
    /** Far levels up to this one lean too; the voxels of coarser ones are wider than most of the lean. */
    private static final int LEANING_LEVELS = 4;

    private final Path directory;
    private final int edition;
    /** Whether any other edition made part of this world. Until then nothing here changes anything. */
    private final boolean others;
    private final Set<Long> known = ConcurrentHashMap.newKeySet();
    private final Map<Long, Region> regions = new ConcurrentHashMap<>();
    private final Map<Long, Note> notes = new ConcurrentHashMap<>();
    private final Map<Long, Edge> edges = new ConcurrentHashMap<>();
    private final Map<Long, float[]> leans = new ConcurrentHashMap<>();

    /** Reads what is in {@code directory}, which need not exist. {@code edition} names what makes the land from now on. */
    public Explored(Path directory, String edition) throws IOException {
        this.directory = directory;
        Path list = directory.resolve("editions.txt");
        List<String> editions = Files.exists(list) ? new ArrayList<>(Files.readAllLines(list)) : new ArrayList<>();
        int at = editions.indexOf(edition);
        if (at < 0) {
            at = editions.size();
            editions.add(edition);
            Files.createDirectories(directory);
            Path fresh = directory.resolve("editions.txt.tmp");
            Files.write(fresh, editions);
            Files.move(fresh, list, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
        if (at > Short.MAX_VALUE) throw new IOException("Too many editions in " + list);
        this.edition = at;
        try (Stream<Path> files = Files.list(directory)) {
            files.forEach(file -> {
                String[] parts = file.getFileName().toString().split("\\.");
                if (parts.length != 4 || !parts[0].equals("e") || !parts[3].equals("bin")) return;
                try { known.add(key(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]))); }
                catch (NumberFormatException ignored) {}
            });
        }
        this.others = editions.size() > 1 && !known.isEmpty();
        if (others) Cubic.LOGGER.info("Cubic world: explored land was made by up to {} editions of the generator and map; this one is number {}", editions.size(), at + 1);
    }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
    /** Mixed, as neighbours' plain keys share buckets. */
    private static long mixed(int x, int z) { return it.unimi.dsi.fastutil.HashCommon.mix(key(x, z)); }

    /** Whether a cube column was visited, under any edition. */
    public boolean noted(int cx, int cz) {
        return known.contains(key(cx >> SHIFT, cz >> SHIFT)) && region(cx, cz).edition(cx, cz) >= 0;
    }

    /** Whether a cube column was visited under another edition than this one. */
    public boolean foreign(int cx, int cz) {
        if (!others || !known.contains(key(cx >> SHIFT, cz >> SHIFT))) return false;
        int made = region(cx, cz).edition(cx, cz);
        return made >= 0 && made != edition;
    }

    private final Map<String, Integer> since = new ConcurrentHashMap<>();

    /**
     * Whether a cube column was visited before this world's generator had a kind of thing, so that a new kind keeps out of
     * places people know. The edition that first asks about a kind is written down (since.txt) and stands for good: what
     * is built then stays through later editions.
     */
    public boolean older(String kind, int cx, int cz) {
        if (!others || !known.contains(key(cx >> SHIFT, cz >> SHIFT))) { since(kind); return false; }
        int made = region(cx, cz).edition(cx, cz);
        return made >= 0 && made < since(kind);
    }

    private int since(String kind) {
        Integer first = since.get(kind);
        if (first != null) return first;
        synchronized (since) {
            Path file = directory.resolve("since.txt");
            try {
                List<String> lines = Files.exists(file) ? new ArrayList<>(Files.readAllLines(file)) : new ArrayList<>();
                for (String line : lines) { int gap = line.lastIndexOf(' '); if (gap > 0) since.putIfAbsent(line.substring(0, gap), Integer.parseInt(line.substring(gap + 1))); }
                if (since.containsKey(kind)) return since.get(kind);
                lines.add(kind + " " + edition);
                Files.createDirectories(directory);
                Path fresh = directory.resolve("since.txt.tmp");
                Files.write(fresh, lines);
                Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException failure) { throw new UncheckedIOException("Could not keep " + file, failure); }
            since.put(kind, edition);
            return edition;
        }
    }

    /** What the generator must keep to in a cube column, or null where it is free to make what it likes. */
    @Nullable Note note(int cx, int cz) {
        if (!others || !known.contains(key(cx >> SHIFT, cz >> SHIFT))) return null;
        long key = mixed(cx, cz);
        Note note = notes.get(key);
        if (note != null) return note;
        note = region(cx, cz).read(cx, cz);
        if (note == null) return null;
        if (notes.size() > KEPT_NOTES) notes.clear();
        notes.put(key, note);
        return note;
    }

    /** Notes a cube column as this edition made it; false if it was noted before, which stands. */
    public boolean add(int cx, int cz, int[] ground, int[] water, int[] sky) {
        if (noted(cx, cz)) return false;
        boolean[] added = {false};
        // Within the map's own lock, so that the region is not let go in between.
        regions.compute(key(cx >> SHIFT, cz >> SHIFT), (key, region) -> {
            if (region == null) region = open(cx, cz);
            added[0] = region.add(cx, cz, new Note(edition, ground, water, sky));
            return region;
        });
        known.add(key(cx >> SHIFT, cz >> SHIFT));
        return added[0];
    }

    /** A visited cube column as it was noted. */
    public record Visited(int x, int z, int edition, int[] ground, int[] water, int[] sky) {}

    /** Any thread; for checks. Every visited cube column, whichever edition made it. */
    public List<Visited> visited() {
        List<Visited> all = new ArrayList<>();
        for (long key : known) {
            int x = (int) (key >> 32) << SHIFT, z = (int) key << SHIFT;
            Region region = region(x, z);
            for (int i = 0; i < SIDE * SIDE; i++) {
                int cx = x + (i & SIDE - 1), cz = z + (i >> SHIFT);
                Note note = region.read(cx, cz);
                if (note != null) all.add(new Visited(cx, cz, note.edition, note.ground, note.water, note.sky));
            }
        }
        return all;
    }

    /** Any thread: writes what was noted since the last time. */
    public void flush() throws IOException {
        for (Region region : regions.values()) region.flush();
        if (regions.size() > KEPT_REGIONS) for (Long key : regions.keySet()) regions.computeIfPresent(key, (k, region) -> region.settled() ? null : region);
    }

    // The land ----------------------------------------------------------------------------------

    /** Turns the generator's ground and water at a block column into what the world has there. */
    void shape(Land land, int level, int x, int z, int[] out) {
        if (!others) return;
        int cx = x >> 4, cz = z >> 4;
        Note note = note(cx, cz);
        if (note != null) {
            int i = (z & 15) << 4 | x & 15;
            out[0] = note.ground[i];
            out[1] = note.water[i];
            return;
        }
        if (level > LEANING_LEVELS) return;
        Edge edge = edge(land, level, cx, cz);
        if (edge == Edge.NONE) return;
        int away = edge.away(x, z);
        if (away > MOST) return;
        double sum = 0, weights = 0;
        for (int i = 0; i < edge.x.length; i++) {
            double dx = edge.x[i] - x, dz = edge.z[i] - z, d = dx * dx + dz * dz, w = 1 / (d * d);
            sum += w * edge.lean[i];
            weights += w;
        }
        double lean = sum / weights, t = Math.clamp((away - 1) / Math.clamp(LEAN * Math.abs(lean), LEAST, MOST), 0, 1);
        int shift = (int) Math.round(lean * (1 - t * t * (3 - 2 * t)));
        int sea = land.sea();
        if (out[1] == sea) out[0] = Math.min(out[0] + shift, sea - 1);
        else if (out[1] == DRY) out[0] = out[0] >= sea ? Math.max(out[0] + shift, sea) : out[0] + shift;
        else { out[0] += shift; out[1] += shift; }
        if (level == 0 && away <= BANK) bank(x, z, out);
    }

    /**
     * {@link #shape} for a dimension with heights of its own, each kept in a folder of its own: what {@code plain} is in this
     * world at a block column. Added with {@link #add(int, int, int[])}.
     */
    public int keep(Plain plain, int x, int z) {
        if (!others) return plain.at(x, z);
        int[] out = {plain.at(x, z), DRY};
        shape(new Land() {
            @Override public void at(int level, int x, int z, int[] out) { out[0] = plain.at(x, z); out[1] = DRY; }
            @Override public int sea() { return DRY + 1; }
        }, 0, x, z, out);
        return out[0];
    }

    /** Whether any other edition made part of this dimension; until then {@link #keep} changes nothing. */
    public boolean mixed() { return others; }

    /** What another edition made at a block column, or {@code none} where none did. */
    public int old(int x, int z, int none) {
        return foreign(x >> 4, z >> 4) ? note(x >> 4, z >> 4).ground[(z & 15) << 4 | x & 15] : none;
    }

    /** Whether another edition made any cube column within so many blocks of a place. */
    public boolean oldWithin(int x, int z, int reach) {
        if (!others) return false;
        for (int cz = z - reach >> 4; cz <= z + reach >> 4; cz++) for (int cx = x - reach >> 4; cx <= x + reach >> 4; cx++) {
            double dx = Math.max(0, Math.abs((cx << 4) + 8 - x) - 8), dz = Math.max(0, Math.abs((cz << 4) + 8 - z) - 8);
            if (dx * dx + dz * dz <= (double) reach * reach && foreign(cx, cz)) return true;
        }
        return false;
    }

    /** Notes the heights of a chunk as this edition made them; false if it was noted before, which stands. */
    public boolean add(int cx, int cz, int[] heights) {
        int[] dry = new int[256];
        Arrays.fill(dry, DRY);
        return add(cx, cz, heights, dry, heights);
    }

    /** Beside old land: a bank along its water, and none of ours standing over its dry ground. */
    private void bank(int x, int z, int[] out) {
        int water = DRY, dry = Integer.MAX_VALUE;
        for (int dz = -BANK; dz <= BANK; dz++) for (int dx = -BANK; dx <= BANK; dx++) {
            Note note = foreign(x + dx >> 4, z + dz >> 4) ? note(x + dx >> 4, z + dz >> 4) : null;
            if (note == null) continue;
            int i = (z + dz & 15) << 4 | x + dx & 15;
            if (note.water[i] > note.ground[i]) water = Math.max(water, note.water[i]);
            else dry = Math.min(dry, note.ground[i]);
        }
        if (out[1] > out[0]) {
            if (out[1] <= dry) return;
            out[0] = out[1];
            out[1] = DRY;
        }
        out[0] = Math.max(out[0], water);
    }

    /** The old land about a cube column: its cube columns, and places along its edge with how far it stands above the new land there. */
    private record Edge(int[] cx, int[] cz, int[] x, int[] z, float[] lean) {
        static final Edge NONE = new Edge(new int[0], new int[0], new int[0], new int[0], new float[0]);

        /** Blocks to the nearest old block column. */
        int away(int bx, int bz) {
            long best = Long.MAX_VALUE;
            for (int i = 0; i < cx.length; i++) {
                long dx = Math.max(0, Math.max((cx[i] << 4) - bx, bx - (cx[i] << 4) - 15)), dz = Math.max(0, Math.max((cz[i] << 4) - bz, bz - (cz[i] << 4) - 15));
                best = Math.min(best, dx * dx + dz * dz);
            }
            return (int) Math.ceil(Math.sqrt(best));
        }
    }

    private Edge edge(Land land, int level, int cx, int cz) {
        long key = CubeKey.pack(cx, level, cz);
        Edge edge = edges.get(key);
        if (edge != null) return edge;
        edge = findEdge(land, level, cx, cz);
        if (edges.size() > KEPT_EDGES) edges.clear();
        edges.put(key, edge);
        return edge;
    }

    private Edge findEdge(Land land, int level, int cx, int cz) {
        boolean any = false;
        for (int rz = cz - REACH >> SHIFT; rz <= cz + REACH >> SHIFT; rz++) for (int rx = cx - REACH >> SHIFT; rx <= cx + REACH >> SHIFT; rx++) any |= known.contains(key(rx, rz));
        if (!any) return Edge.NONE;
        IntArrayList ox = new IntArrayList(), oz = new IntArrayList(), x = new IntArrayList(), z = new IntArrayList();
        List<float[]> found = new ArrayList<>();
        boolean differs = false;
        for (int oldZ = cz - REACH; oldZ <= cz + REACH; oldZ++) for (int oldX = cx - REACH; oldX <= cx + REACH; oldX++) {
            if (!foreign(oldX, oldZ)) continue;
            int open = (foreign(oldX, oldZ - 1) ? 0 : 1) | (foreign(oldX, oldZ + 1) ? 0 : 2) | (foreign(oldX - 1, oldZ) ? 0 : 4) | (foreign(oldX + 1, oldZ) ? 0 : 8);
            if (open == 0) continue;
            ox.add(oldX);
            oz.add(oldZ);
            float[] lean = leans(land, level, oldX, oldZ, open, x, z);
            for (float each : lean) differs |= each != 0;
            found.add(lean);
        }
        // Where the two agree only the few blocks right beside the old land can need a bank.
        if (ox.isEmpty() || !differs && (level > 0 || !touches(cx, cz))) return Edge.NONE;
        float[] all = new float[x.size()];
        int n = 0;
        for (float[] each : found) for (float one : each) all[n++] = one;
        return new Edge(ox.toIntArray(), oz.toIntArray(), x.toIntArray(), z.toIntArray(), all);
    }

    private boolean touches(int cx, int cz) {
        for (int i = 0; i < 9; i++) if (foreign(cx + i % 3 - 1, cz + i / 3 - 1)) return true;
        return false;
    }

    /** Along the open sides of an old cube column: where the two were compared, added to {@code x} and {@code z}, and by how much the old stands higher. */
    private float[] leans(Land land, int level, int cx, int cz, int open, IntArrayList x, IntArrayList z) {
        int from = x.size();
        for (int side = 0; side < 4; side++) {
            if ((open & 1 << side) == 0) continue;
            for (int i = 0; i < 16; i += STEP) {
                x.add((cx << 4) + (side < 2 ? i : side == 2 ? 0 : 15));
                z.add((cz << 4) + (side < 2 ? side == 0 ? 0 : 15 : i));
            }
        }
        long key = CubeKey.pack(cx, level, cz);
        float[] lean = leans.get(key);
        if (lean != null) return lean;
        Note note = note(cx, cz);
        lean = new float[x.size() - from];
        int[] now = new int[2];
        for (int i = 0; i < lean.length; i++) {
            int bx = x.getInt(from + i), bz = z.getInt(from + i), at = (bz & 15) << 4 | bx & 15;
            land.at(level, bx, bz, now);
            lean[i] = Math.max(note.ground[at], note.water[at]) - Math.max(now[0], now[1]);
        }
        if (leans.size() > KEPT_EDGES) leans.clear();
        leans.put(key, lean);
        return lean;
    }

    // Files -------------------------------------------------------------------------------------

    private Region region(int cx, int cz) {
        return regions.computeIfAbsent(key(cx >> SHIFT, cz >> SHIFT), key -> open(cx, cz));
    }
    private Region open(int cx, int cz) { return new Region(directory.resolve("e." + (cx >> SHIFT) + "." + (cz >> SHIFT) + ".bin")); }

    /**
     * 32 by 32 cube columns. The file is a run of records, each added at the end: place in the region and edition (two shorts),
     * length and checksum (two ints), then the deflated note. A record cut short by a crash ends the file; the next write drops it.
     */
    private static final class Region {
        private static final int HEAD = 12;
        private final Path file;
        private final short[] editions = new short[SIDE * SIDE];
        private final byte[][] packed = new byte[SIDE * SIDE][];
        private final IntArrayList unwritten = new IntArrayList();
        /** Bytes of the file that are sound; more than that is a cut record. */
        private long sound;

        Region(Path file) {
            this.file = file;
            Arrays.fill(editions, (short) -1);
            byte[] all;
            try { all = Files.exists(file) ? Files.readAllBytes(file) : new byte[0]; }
            catch (IOException failure) { throw new UncheckedIOException("Could not read explored land in " + file, failure); }
            ByteBuffer in = ByteBuffer.wrap(all);
            while (in.remaining() >= HEAD) {
                int place = in.getShort(), made = in.getShort(), length = in.getInt(), sum = in.getInt();
                if (place < 0 || place >= packed.length || made < 0 || length < 0 || length > in.remaining()) break;
                byte[] bytes = new byte[length];
                in.get(bytes);
                if (sum(bytes) != sum) break;
                if (packed[place] == null) { packed[place] = bytes; editions[place] = (short) made; }
                sound = in.position();
            }
            if (sound < all.length) Cubic.LOGGER.warn("Explored land in {} ends in a damaged record; the {} bytes before it are used", file, sound);
        }

        private static int place(int cx, int cz) { return (cz & SIDE - 1) << SHIFT | cx & SIDE - 1; }
        private static int sum(byte[] bytes) { CRC32 crc = new CRC32(); crc.update(bytes); return (int) crc.getValue(); }

        synchronized int edition(int cx, int cz) { return editions[place(cx, cz)]; }

        @Nullable synchronized Note read(int cx, int cz) {
            int place = place(cx, cz);
            return packed[place] == null ? null : unpack(editions[place], packed[place]);
        }

        synchronized boolean add(int cx, int cz, Note note) {
            int place = place(cx, cz);
            if (packed[place] != null) return false;
            packed[place] = pack(note);
            editions[place] = (short) note.edition;
            unwritten.add(place);
            return true;
        }

        synchronized boolean settled() { return unwritten.isEmpty(); }

        synchronized void flush() throws IOException {
            if (unwritten.isEmpty()) return;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            for (int i = 0; i < unwritten.size(); i++) {
                int place = unwritten.getInt(i);
                out.writeShort(place);
                out.writeShort(editions[place]);
                out.writeInt(packed[place].length);
                out.writeInt(sum(packed[place]));
                out.write(packed[place]);
            }
            Files.createDirectories(file.getParent());
            try (var to = java.nio.channels.FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                if (to.size() > sound) to.truncate(sound);
                to.position(sound);
                ByteBuffer from = ByteBuffer.wrap(bytes.toByteArray());
                while (from.hasRemaining()) to.write(from);
            }
            sound += bytes.size();
            unwritten.clear();
        }

        /** Each height as its step from the one before, water as its height over the ground and sky as its height over both. */
        private static byte[] pack(Note note) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(512);
            Deflater deflater = new Deflater(6);
            try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes, deflater))) {
                for (int i = 0; i < 256; i++) out.writeInt(note.ground[i] - (i == 0 ? 0 : note.ground[i < 16 ? i - 1 : i - 16]));
                for (int i = 0; i < 256; i++) out.writeInt(note.water[i] == DRY ? DRY : note.water[i] - note.ground[i]);
                for (int i = 0; i < 256; i++) out.writeInt(note.sky[i] - note.ground[i]);
            } catch (IOException impossible) { throw new UncheckedIOException(impossible); }
            finally { deflater.end(); }
            return bytes.toByteArray();
        }

        private static Note unpack(int edition, byte[] packed) {
            int[] ground = new int[256], water = new int[256], sky = new int[256];
            try (DataInputStream in = new DataInputStream(new InflaterInputStream(new java.io.ByteArrayInputStream(packed)))) {
                for (int i = 0; i < 256; i++) ground[i] = in.readInt() + (i == 0 ? 0 : ground[i < 16 ? i - 1 : i - 16]);
                for (int i = 0; i < 256; i++) { int over = in.readInt(); water[i] = over == DRY ? DRY : ground[i] + over; }
                for (int i = 0; i < 256; i++) sky[i] = ground[i] + in.readInt();
            } catch (IOException impossible) { throw new UncheckedIOException(impossible); }
            return new Note(edition, ground, water, sky);
        }
    }
}
