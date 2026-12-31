package dev.elysium.earth.gen;

import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Where one great highway of the old world went over another, at the real places (data/crossings.gz, from
 * bake/bake_crossings.py). The survey holds the banks the bridges stood on, which give the height of their decks; an
 * {@link Overpass} spans them, and out in the country most were held in the after age. In towns the streets have bridges
 * of their own.
 */
public final class EarthCrossings implements Built {
    private static final int CELL = 1024, FARTHEST = 3;
    /** Of the crossings out in the country, how many were held. */
    private static final double HELD = 0.65;
    /** Blocks between the roads for a bridge to have gone over the other. */
    private static final double LEAST = 4.2, MOST = 18;

    /** As the map has it: the middle, the way the upper road runs, decks as n, half, s0, s1 and lower roads as s, angle, half. */
    private record Mapped(int x, int z, float turn, float[][] decks, float[][] roads) {}
    private static final Mapped[] ALL;
    private static final Long2ObjectOpenHashMap<int[]> IN = new Long2ObjectOpenHashMap<>();
    static {
        try (var in = new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(EarthCrossings.class.getResourceAsStream("/elysium_earth/crossings.gz")), 1 << 16))) {
            ALL = new Mapped[in.readInt()];
            for (int c = 0; c < ALL.length; c++) {
                Mapped m = ALL[c] = new Mapped(in.readInt(), in.readInt(), in.readFloat(), rows(in, 4), rows(in, 3));
                int far = 200;
                for (int j = Math.floorDiv(m.z - far, CELL); j <= Math.floorDiv(m.z + far, CELL); j++) for (int i = Math.floorDiv(m.x - far, CELL); i <= Math.floorDiv(m.x + far, CELL); i++) {
                    int[] old = IN.get(key(i, j)), now = old == null ? new int[1] : java.util.Arrays.copyOf(old, old.length + 1);
                    now[now.length - 1] = c;
                    IN.put(key(i, j), now);
                }
            }
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }
    private static float[][] rows(DataInputStream in, int n) throws IOException {
        float[][] all = new float[in.readUnsignedByte()][n];
        for (float[] row : all) for (int i = 0; i < n; i++) row[i] = in.readFloat();
        return all;
    }
    private static long key(long i, long j) { return i << 32 | j & 0xFFFFFFFFL; }

    private final EarthPower.World world;
    private final Noise noise;
    private final long seed;
    private final ConcurrentHashMap<Integer, java.util.Optional<Overpass>> known = new ConcurrentHashMap<>();

    /** Whether people knew a place before anything lay buried in ruins. */
    private final EarthCastles.Free digs;

    /** Everything to be brushed out beside the crossings within so many blocks, for tests. */
    List<Buried> finds(int x, int z, int reach) { return over(x - reach, z - reach, x + reach, z + reach).stream().flatMap(o -> o.uncovered(digs).stream()).toList(); }

    EarthCrossings(EarthPower.World world, Noise noise, EarthCastles.Free digs, long seed) { this.digs = digs; this.world = world; this.noise = noise; this.seed = seed; }

    private Overpass crossing(int c) {
        var found = known.get(c);
        if (found == null) {
            // Worked out with no lock held, as others must not wait for a map; twice at worst, and the same each time.
            Overpass made = measure(ALL[c]);
            var before = known.putIfAbsent(c, found = java.util.Optional.ofNullable(made));
            if (before != null) found = before;
        }
        return found.orElse(null);
    }

    private Overpass measure(Mapped m) {
        for (int k = 0; k < 5; k++) if (!world.free(m.x + (k == 1 ? 150 : k == 2 ? -150 : 0), m.z + (k == 3 ? 150 : k == 4 ? -150 : 0))) return null;
        if (world.older(m.x, m.z, 300)) return null;
        double cos = Math.cos(m.turn), sin = Math.sin(m.turn), skew = 0;
        List<Overpass.Under> unders = new ArrayList<>();
        for (float[] r : m.roads) skew += 1 / Math.tan(r[1]) / m.roads.length;
        for (float[] r : m.roads) unders.add(new Overpass.Under(r[0], (r[2] + 1.5) / Math.sin(r[1])));
        // The map cuts a bridge where its road changes its name.
        List<float[]> whole = new ArrayList<>();
        for (float[] d : m.decks) {
            float[] with = null;
            for (float[] w : whole) if (Math.abs(w[0] - d[0]) < 3 && d[2] < w[3] + 6 && d[3] > w[2] - 6) with = w;
            if (with == null) whole.add(d.clone()); else { with[2] = Math.min(with[2], d[2]); with[3] = Math.max(with[3], d[3]); with[1] = Math.max(with[1], d[1]); }
        }
        List<Overpass.Deck> decks = new ArrayList<>();
        for (float[] d : whole) {
            double low = Double.MAX_VALUE, a = bank(m, cos, sin, d[2] - 7, d[0]), b = bank(m, cos, sin, d[3] + 7, d[0]);
            for (float[] r : m.roads) low = Math.min(low, bank(m, cos, sin, r[0] + d[0] * skew, d[0]));
            if (Math.min(a, b) - low < LEAST || Math.max(a, b) - low > MOST || d[3] - d[2] < 24) continue;
            double inside = Math.min(m.roads[0][0], m.roads[m.roads.length - 1][0]) + d[0] * skew;
            if (inside < d[2] || inside > d[3]) continue;
            decks.add(new Overpass.Deck(d[0], d[1], d[2], d[3], a, b));
        }
        if (decks.isEmpty()) return null;
        long own = seed ^ (m.x * 0x9E3779B97F4A7C15L + m.z * 0xC2B2AE3D27D4EB4FL);
        boolean held = noise.hash(m.x, m.z, 460) < HELD && world.unbuilt(m.x, m.z);
        Overpass made = Overpass.over(m.x, m.z, m.turn, skew, List.copyOf(decks), List.copyOf(unders), held, own, EarthCastles.gloom(own, world.dark(m.x, m.z)), noise, world.decay(m.x, m.z), (px, pz) -> world.land(0, px, pz)).of(world.whose(m.x, m.z), world.rival(m.x, m.z));
        System.out.println("[crossings] " + m.x + " " + m.z + " " + made.plan());
        return made;
    }
    private double bank(Mapped m, double cos, double sin, double s, double n) { return world.land(1, m.x + s * cos - n * sin, m.z + s * sin + n * cos); }

    private List<Overpass> over(int x0, int z0, int x1, int z1) {
        List<Overpass> found = null;
        for (int j = Math.floorDiv(z0, CELL); j <= Math.floorDiv(z1, CELL); j++) for (int i = Math.floorDiv(x0, CELL); i <= Math.floorDiv(x1, CELL); i++) {
            int[] in = IN.get(key(i, j));
            if (in != null) for (int c : in) {
                if (ALL[c].x + 200 < x0 || ALL[c].x - 200 > x1 || ALL[c].z + 200 < z0 || ALL[c].z - 200 > z1) continue;
                Overpass o = crossing(c);
                if (o != null && o.x + o.wide >= x0 && o.x - o.wide <= x1 && o.z + o.wide >= z0 && o.z - o.wide <= z1 && (found == null || !found.contains(o))) (found == null ? found = new ArrayList<>(2) : found).add(o);
            }
        }
        return found == null ? List.of() : found;
    }

    /** The held crossings in a box as x, y, z and reach, for tests, and for the map. */
    public List<int[]> holds(int x0, int z0, int x1, int z1) { return over(x0, z0, x1, z1).stream().filter(o -> o.held).map(o -> { int[] f = o.landmarks().get("other end"); return new int[]{o.x + f[0], f[1], o.z + f[2], o.wide}; }).toList(); }
    List<Overpass> crossings(int x0, int z0, int x1, int z1) { return over(x0, z0, x1, z1); }

    // Into the world -----------------------------------------------------------------------------

    @Override public int skyTop(int x, int z) { int top = NOTHING; for (Overpass o : over(x, z, x, z)) top = Math.max(top, o.roof(x, z)); return top; }
    @Override public int top(int x0, int z0, int x1, int z1) { int top = NOTHING; for (Overpass o : over(x0, z0, x1, z1)) top = Math.max(top, o.summit()); return top; }
    @Override public boolean covers(int x, int z) { for (Overpass o : over(x, z, x, z)) if (o.covers(x, z)) return true; return false; }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        int x0 = cx << 4, z0 = cz << 4;
        for (Overpass o : over(x0, z0, x0 + 15, z0 + 15)) {
            o.place(section, cx, cy, cz, blockEntities);
            List<Buried> finds = o.uncovered(digs);
            if (finds.isEmpty()) continue;
            Buried.spread(finds, noise, section, cx, cy, cz);
            Buried.lay(finds, noise, section, cx, cy, cz, blockEntities);
        }
    }

    @Override public int farthest() { return FARTHEST; }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        for (Overpass o : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) o.far(level, x0, y0, z0, height, out);
    }
}
