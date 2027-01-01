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
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The old world's great dams at their real places. The terrain survey holds them as ground, with their lakes behind them,
 * so nothing is raised here: the map (bake/bake_dams.py) says where to look, the ground says where the crest runs, how high
 * it stands and how steep its face is. A steep one is of concrete and gets its face, streaked and overgrown; an earthen
 * one stays a green bank. On every concrete dam {@value #HELD} m or more high the after age built a {@link DamKeep}.
 */
public final class EarthDams implements Built {
    /** Metres of drop from which a concrete dam shows its face, and from which one was held. */
    private static final int FACED = 10, HELD = 30;
    private static final int CELL = 1024, FARTHEST = 3, STEP = 4, MOST = 420;

    private static final byte[] STUFF;
    private static final int[] REACH;
    private static final int[][] LINES;
    private static final Long2ObjectOpenHashMap<int[]> IN = new Long2ObjectOpenHashMap<>();
    static {
        try (var in = new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(EarthDams.class.getResourceAsStream("/elysium_earth/dams.gz")), 1 << 16))) {
            int n = in.readInt();
            STUFF = new byte[n]; REACH = new int[n]; LINES = new int[n][];
            for (int d = 0; d < n; d++) {
                STUFF[d] = in.readByte(); REACH[d] = in.readUnsignedByte();
                int[] p = LINES[d] = new int[2 * in.readInt()];
                int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
                for (int i = 0; i < p.length; i += 2) {
                    p[i] = in.readInt(); p[i + 1] = in.readInt();
                    x0 = Math.min(x0, p[i]); x1 = Math.max(x1, p[i]); z0 = Math.min(z0, p[i + 1]); z1 = Math.max(z1, p[i + 1]);
                }
                // What it covers reaches this far from its line: the face of the highest, or the keep.
                int far = REACH[d] + 260;
                for (int j = Math.floorDiv(z0 - far, CELL); j <= Math.floorDiv(z1 + far, CELL); j++) for (int i = Math.floorDiv(x0 - far, CELL); i <= Math.floorDiv(x1 + far, CELL); i++) {
                    int[] old = IN.get(key(i, j)), now = old == null ? new int[1] : java.util.Arrays.copyOf(old, old.length + 1);
                    now[now.length - 1] = d;
                    IN.put(key(i, j), now);
                }
            }
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }
    private static long key(long i, long j) { return i << 32 | j & 0xFFFFFFFFL; }

    /** A concrete dam as the ground shows it: its crest, how far its face reaches out at each point of it, and its keep, if it was held. */
    record Dam(int id, DamKeep.Line crest, double[] toe, int high, int x0, int z0, int x1, int z1, DamKeep keep) {
        boolean by(int ax, int az, int bx, int bz, int m) { return x0 - m <= bx && x1 + m >= ax && z0 - m <= bz && z1 + m >= az; }
    }

    private final EarthPower.World world;
    private final Noise noise;
    private final long seed;
    private final ConcurrentHashMap<Integer, java.util.Optional<Dam>> known = new ConcurrentHashMap<>();

    EarthDams(EarthPower.World world, Noise noise, long seed) { this.world = world; this.noise = noise; this.seed = seed; }

    // Finding the crest ---------------------------------------------------------------------------

    /** The ground, or the water where it stands over it. */
    private double top(double x, double z) { double w = world.water(1, x, z), g = world.land(1, x, z); return w > g ? w : g; }

    private Dam dam(int d) {
        var found = known.get(d);
        if (found == null) {
            // Worked out with no lock held, as others must not wait for a map; twice at worst, and the same each time.
            Dam made = measure(d);
            var before = known.putIfAbsent(d, found = java.util.Optional.ofNullable(made));
            if (before != null) found = before;
        }
        return found.orElse(null);
    }

    private Dam measure(int d) {
        int[] p = LINES[d];
        int mid = p.length / 4 * 2;
        if (STUFF[d] == 2 || !world.free(p[mid], p[mid + 1])) return null;
        // Points along the mapped line, run on a little at both ends, for the map often stops short of the banks.
        List<double[]> points = new ArrayList<>();
        double rest = 0;
        for (int i = 0; i + 3 < p.length; i += 2) {
            double dx = p[i + 2] - p[i], dz = p[i + 3] - p[i + 1], l = Math.hypot(dx, dz);
            for (; rest < l; rest += STEP) points.add(new double[]{p[i] + dx * rest / l, p[i + 1] + dz * rest / l});
            rest -= l;
        }
        int n = points.size();
        if (n < 12) return null;
        // A shape's middle wavers with its outline.
        List<double[]> rough = List.copyOf(points);
        for (int i = 0; i < n; i++) {
            int t = Math.min(10, Math.min(i, n - 1 - i));
            double sx = 0, sz = 0;
            for (int k = -t; k <= t; k++) { sx += rough.get(i + k)[0]; sz += rough.get(i + k)[1]; }
            points.set(i, new double[]{sx / (2 * t + 1), sz / (2 * t + 1)});
        }
        double[][] across = new double[n][];
        for (int i = 0; i < n; i++) {
            double[] q = points.get(Math.max(0, i - 9)), r = points.get(Math.min(n - 1, i + 9));
            double l = Math.max(1e-6, Math.hypot(r[0] - q[0], r[1] - q[1]));
            across[i] = new double[]{-(r[1] - q[1]) / l, (r[0] - q[0]) / l};
        }
        int reach = REACH[d] + 14, wide = reach + 1;
        double[][] h = new double[n][wide];
        double[] peaks = new double[n];
        for (int i = 0; i < n; i++) {
            peaks[i] = -1e9;
            for (int k = 0; k < wide; k++) {
                double v = 2 * k - reach;
                h[i][k] = top(points.get(i)[0] + v * across[i][0], points.get(i)[1] + v * across[i][1]);
                peaks[i] = Math.max(peaks[i], h[i][k]);
            }
        }
        double[] middle = java.util.Arrays.copyOfRange(peaks, n / 4, n - n / 4);
        java.util.Arrays.sort(middle);
        double level = middle[middle.length / 2];
        // Where the ground stands at that level, nearest to where it did at the point before; out from the middle both ways.
        double[] off = new double[n], broad = new double[n];
        java.util.Arrays.fill(off, Double.NaN);
        int start = -1;
        for (int k = 0; k < n / 2 && start < 0; k++) for (int i : new int[]{n / 2 + k, n / 2 - k}) if (start < 0 && Math.abs(peaks[i] - level) < 1.2) start = i;
        if (Boolean.getBoolean("dams.tell")) System.out.println("dam " + d + " level " + level + " start " + start + " of " + n);
        if (start < 0) return null;
        for (int way = -1; way <= 1; way += 2) {
            double last = Double.NaN;
            int missed = 0;
            for (int i = start; i >= 0 && i < n && missed < 6; i += way) {
                double best = 1e9, at = 0, size = 0;
                for (int k = 0; k < wide; k++) if (Math.abs(h[i][k] - level) < 2.2) {
                    int e = k;
                    while (e + 1 < wide && Math.abs(h[i][e + 1] - level) < 2.2) e++;
                    double v = k + e - reach, far = Double.isNaN(last) ? -(e - k) : Math.abs(v - last);
                    // A plateau as broad as this is the bank it runs into.
                    if (far < best && e - k < 26) { best = far; at = v; size = e - k + 1; }
                    k = e;
                }
                if (best > 14 && !Double.isNaN(last) || best == 1e9) { missed++; continue; }
                missed = 0;
                off[i] = last = at; broad[i] = size;
            }
        }
        if (Double.isNaN(off[start])) return null;
        int a = start, b = start;
        while (a > 0 && !gone(off, a, -1)) a--;
        while (b < n - 1 && !gone(off, b, 1)) b++;
        while (Double.isNaN(off[a])) a++;
        while (Double.isNaN(off[b])) b--;
        if (b - a < 12) return null;
        double[] sizes = java.util.Arrays.stream(broad, a, b + 1).filter(s -> s > 0).sorted().toArray();
        double half = Math.clamp(sizes[sizes.length / 2], 2.5, 9);
        int m = b - a + 1;
        double[] x = new double[m], z = new double[m], along = new double[m], deck = new double[m];
        for (int i = a, before = a; i <= b; i++) {
            if (Double.isNaN(off[i])) { int next = i; while (Double.isNaN(off[next])) next++; off[i] = off[before] + (off[next] - off[before]) * (i - before) / (next - before); }
            before = i;
        }
        for (int i = 0; i < m; i++) {
            double sx = 0, sz = 0, w = 0;
            for (int k = -5; k <= 5; k++) {
                int j = a + i + k, t = Math.min(i, m - 1 - i);
                if (Math.abs(k) > t) continue;
                double g = 6 - Math.abs(k);
                sx += g * (points.get(j)[0] + off[j] * across[j][0]); sz += g * (points.get(j)[1] + off[j] * across[j][1]); w += g;
            }
            x[i] = sx / w; z[i] = sz / w;
            if (i > 0) along[i] = along[i - 1] + Math.max(0.5, Math.hypot(x[i] - x[i - 1], z[i] - z[i - 1]));
        }
        for (int i = 0; i < m; i++) {
            double sum = 0; int w = 0;
            for (int k = Math.max(0, i - 4); k <= Math.min(m - 1, i + 4); k++) { sum += Math.clamp(world.land(1, x[k], z[k]), level - 2.5, level + 2.5); w++; }
            deck[i] = sum / w;
        }
        // The side the river leaves by, how deep, and how steep the face is on the way down.
        var plain = new DamKeep.Line(x, z, along, deck, half, 1);
        double length = plain.length(), one = 0, other = 0;
        for (int k = 1; k < 8; k++) {
            double[] q = plain.point(length * (0.25 + 0.0625 * k), 60), r = plain.point(length * (0.25 + 0.0625 * k), -60);
            one += top(q[0], q[1]); other += top(r[0], r[1]);
        }
        var crest = new DamKeep.Line(x, z, along, deck, half, one < other ? 1 : -1);
        double[] toe = new double[m];
        double[] falls = new double[m];
        int high = 0;
        List<Double> steepness = new ArrayList<>();
        for (int i = 0; i < m; i++) {
            double before = deck[i], run = half, slow = 0;
            // Out over the face until it lies easy.
            for (double v = half + 2; v < 230 && slow < 8; v += 2) {
                double[] q = crest.point(along[i], v);
                double g = world.land(1, q[0], q[1]);
                if (before - g > 0.7) { run = v; slow = 0; } else slow++;
                before = Math.min(before, g);
            }
            toe[i] = run;
            double[] q = crest.point(along[i], run + 2);
            int drop = (int) (deck[i] - top(q[0], q[1]));
            high = Math.max(high, drop);
            double lies = drop / Math.max(1, run - half);
            if (drop >= FACED) steepness.add(lies);
            falls[i] = drop < 5 ? 0 : lies;
        }
        java.util.Collections.sort(steepness);
        if (Boolean.getBoolean("dams.tell")) System.out.println("  crest " + (int) length + " high " + high + " steep " + (steepness.isEmpty() ? 0 : steepness.get(steepness.size() / 2)) + " at " + steepness.size() + " of " + m);
        if (steepness.size() < 8) return null;
        double steep = steepness.get(steepness.size() / 2);
        // Before looking for the wall: a gentle bank has none.
        if (high < FACED || steep < (STUFF[d] == 1 ? 0.6 : 0.85)) return null;
        int first, end, tall;
        // Where it runs into the valley's side, which lies easier, the ground is only ground.
        double wall = Math.max(0.6, 0.55 * steep);
        if (Boolean.getBoolean("dams.tell")) { StringBuilder all = new StringBuilder("  falls"); for (int i = 0; i < m; i++) all.append(" " + (int) (100 * falls[i]) + "/" + (int) toe[i]); System.out.println(all); }
        List<Integer> sheer = new ArrayList<>();
        for (int i = 0; i < m; i++) if (falls[i] >= wall) sheer.add(i);
        tall = sheer.get(sheer.size() / 2);
        first = end = tall;
        while (first > 1 && Math.max(falls[first - 1], falls[first - 2]) >= wall) first--;
        while (end < m - 2 && Math.max(falls[end + 1], falls[end + 2]) >= wall) end++;
        for (int i = 0; i < m; i++) toe[i] = Math.min(toe[i], half + 4 + high / wall);
        for (int i = 0; i < m; i++) if (i < first || i > end) toe[i] = Double.NaN;
        int cx = (int) x[m / 2], cz = (int) z[m / 2];
        if (world.older(cx, cz, (int) (length / 2) + 200)) return null;
        DamKeep keep = null;
        // Where the drop is worth having a tower over, and no more of a long one than that.
        int from = 0, to = m - 1;
        while (from < m / 2 && deck[from] - below(crest, along[from]) < 5) from++;
        while (to > m / 2 && deck[to] - below(crest, along[to]) < 5) to--;
        double s0 = Math.max(0, along[from] - 8), s1 = Math.min(length, along[to] + 8), middleAt = (s0 + s1) / 2;
        s0 = Math.max(s0, middleAt - MOST / 2.0); s1 = Math.min(s1, middleAt + MOST / 2.0);
        if (high >= HELD && s1 - s0 >= 80 && world.unbuilt(cx, cz)) {
            long own = seed ^ (cx * 0x9E3779B97F4A7C15L + cz * 0xC2B2AE3D27D4EB4FL);
            keep = DamKeep.on(crest, s0, s1, own, EarthCastles.gloom(own, world.dark(cx, cz)), noise, world.decay(cx, cz), (px, pz) -> world.land(1, px, pz)).of(world.whose(cx, cz), world.rival(cx, cz));
            System.out.println("[dams] " + cx + " " + (int) level + " " + cz + " high " + high + " steep " + (int) (100 * steep) + " " + keep.plan());
        }
        int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
        for (int i = 0; i < m; i++) for (double v : new double[]{-UP, Double.isNaN(toe[i]) ? half : toe[i] + 3}) { double[] q = crest.point(along[i], v); x0 = Math.min(x0, (int) q[0] - 3); x1 = Math.max(x1, (int) q[0] + 3); z0 = Math.min(z0, (int) q[1] - 3); z1 = Math.max(z1, (int) q[1] + 3); }
        if (keep != null) { x0 = Math.min(x0, keep.x - keep.wide); x1 = Math.max(x1, keep.x + keep.wide); z0 = Math.min(z0, keep.z - keep.wide); z1 = Math.max(z1, keep.z + keep.wide); }
        return new Dam(d, crest, toe, high, x0, z0, x1, z1, keep);
    }
    private static boolean gone(double[] off, int i, int way) { for (int k = 1; k <= 6; k++) { int j = i + k * way; if (j >= 0 && j < off.length && !Double.isNaN(off[j])) return false; } return true; }
    private double below(DamKeep.Line crest, double s) { double[] q = crest.point(s, crest.half() + 26); return top(q[0], q[1]); }

    private List<Dam> over(int x0, int z0, int x1, int z1) {
        List<Dam> found = null;
        for (int j = Math.floorDiv(z0, CELL); j <= Math.floorDiv(z1, CELL); j++) for (int i = Math.floorDiv(x0, CELL); i <= Math.floorDiv(x1, CELL); i++) {
            int[] in = IN.get(key(i, j));
            if (in != null) for (int d : in) { Dam dam = dam(d); if (dam != null && dam.by(x0, z0, x1, z1, 0) && (found == null || !found.contains(dam))) (found == null ? found = new ArrayList<>(2) : found).add(dam); }
        }
        return found == null ? List.of() : found;
    }

    /** The keeps in a box, for tests, and for the map. */
    public List<int[]> keeps(int x0, int z0, int x1, int z1) { return over(x0, z0, x1, z1).stream().filter(d -> d.keep != null).map(d -> { int[] f = d.keep.landmarks().get("ground hall"); return new int[]{d.keep.x + f[0], f[1], d.keep.z + f[2], d.keep.wide}; }).toList(); }
    List<Dam> dams(int x0, int z0, int x1, int z1) { return over(x0, z0, x1, z1); }

    // The face -----------------------------------------------------------------------------------

    /** How far over the upstream edge the concrete goes on down. */
    private static final int UP = 14;
    private static final BlockState[] CONCRETE = {Blocks.ANDESITE.defaultBlockState(), Ruin.named("light_gray_concrete"), Blocks.STONE.defaultBlockState(), Blocks.SMOOTH_STONE.defaultBlockState()};
    private static final BlockState JOINT = Blocks.TUFF.defaultBlockState(), DARK = Ruin.named("gray_concrete"), LIME = Blocks.CALCITE.defaultBlockState(), BROKEN = Blocks.COBBLESTONE.defaultBlockState(), MOSS = Blocks.MOSS_BLOCK.defaultBlockState(), MOSSY = Blocks.MOSSY_COBBLESTONE.defaultBlockState();

    /** Where a column lies on the dam's concrete, along and out, or null. */
    private double[] on(Dam dam, int x, int z) {
        double[] at = dam.crest.at(x + 0.5, z + 0.5, 235);
        if (at == null || at[1] < -dam.crest.half() - UP) return null;
        int i = 0;
        while (i + 1 < dam.toe.length && dam.crest.along()[i + 1] < at[0]) i++;
        return at[1] <= dam.toe[i] + 1.5 * noise.at(x, z, 9, 440) ? at : null;
    }

    private BlockState concrete(double s, double n, int y, double green) { return concrete(noise, s, n, y, green); }
    /** Old concrete at a place along, out and up. */
    static BlockState concrete(Noise noise, double s, double n, int y, double green) {
        // Poured in lifts and blocks; water has drawn dark and white lines down it from the crest.
        if ((Math.floorMod((int) Math.floor(s), 16) == 0 || Math.floorMod(y, 12) == 0) && noise.even(s, y, 8, 441) < 0.55) return JOINT;
        double streak = noise.even(s, y * 0.06, 3.2, 442), patch = noise.even(s, y, 14, 443), speck = noise.hash((int) Math.floor(s) * 31 + y, (int) Math.floor(n), 444);
        if (green > 0.2 && patch < 0.3 * green && speck < 0.75) return speck < 0.35 ? MOSS : MOSSY;
        if (streak > 0.8) return speck < 0.45 ? DARK : JOINT;
        if (streak < 0.13) return speck < 0.4 ? LIME : CONCRETE[1];
        if (patch > 0.86) return BROKEN;
        return CONCRETE[(int) (4 * Math.clamp(0.75 * noise.even(s, y, 7, 445) + 0.25 * speck, 0, 0.999))];
    }

    /** What a dam's concrete shows on top of a column, near or far, or null off it. */
    BlockState cover(int x, int z) {
        for (Dam dam : over(x, z, x, z)) {
            double[] at = on(dam, x, z);
            if (at != null) return concrete(at[0], at[1], (int) world.land(1, x, z), world.decay(x, z).green());
        }
        return null;
    }

    // Into the world -----------------------------------------------------------------------------

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (Dam d : over(x, z, x, z)) if (d.keep != null) top = Math.max(top, d.keep.roof(x, z));
        return top;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (Dam d : over(x0, z0, x1, z1)) if (d.keep != null) top = Math.max(top, d.keep.summit());
        return top;
    }

    @Override public boolean covers(int x, int z) {
        for (Dam d : over(x, z, x, z)) if (on(d, x, z) != null) return true;
        return false;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        int x0 = cx << 4, y0 = cy << 4, z0 = cz << 4;
        for (Dam dam : over(x0, z0, x0 + 15, z0 + 15)) {
            double green = world.decay(x0 + 8, z0 + 8).green();
            for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
                double[] at = on(dam, x0 + lx, z0 + lz);
                if (at == null) continue;
                int x = x0 + lx, z = z0 + lz, surface = world.surface(x, z);
                if (surface < y0) continue;
                // As deep as its steepest side shows.
                int low = Math.min(Math.min(world.surface(x + 1, z), world.surface(x - 1, z)), Math.min(world.surface(x, z + 1), world.surface(x, z - 1)));
                for (int y = Math.max(y0, Math.min(low, surface) - 2); y <= Math.min(surface, y0 + 15); y++) {
                    BlockState there = section.getBlockState(lx, y - y0, lz);
                    if (!there.isAir() && there.getFluidState().isEmpty()) section.setBlockState(lx, y - y0, lz, concrete(at[0], at[1], y, green), false);
                }
            }
            if (dam.keep != null && dam.keep.within(x0 + 8, z0 + 8, 40)) dam.keep.place(section, cx, cy, cz, blockEntities);
        }
    }

    @Override public int farthest() { return FARTHEST; }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level, v = 1 << level;
        for (Dam d : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) {
            double green = world.decay(x0 + wide / 2, z0 + wide / 2).green();
            // Far ground shows its rock on steep faces; here that is concrete, as low as the lowest place beside each voxel.
            for (int vz = 0; vz < 16; vz++) for (int vx = 0; vx < 16; vx++) {
                double x = x0 + (vx + 0.5) * v, z = z0 + (vz + 0.5) * v;
                double[] at = on(d, (int) x, (int) z);
                if (at == null) continue;
                double low = Math.min(Math.min(world.land(1, x + v, z), world.land(1, x - v, z)), Math.min(world.land(1, x, z + v), world.land(1, x, z - v)));
                for (int vy = Math.floorDiv((int) low - y0, v); vy < Math.floorDiv((int) Math.round(world.land(1, x, z)) - y0, v); vy++) if (vy >= 0 && vy < height) out.set(vx, vy, vz, concrete(at[0], at[1], y0 + vy * v, green));
            }
            if (d.keep != null) d.keep.far(level, x0, y0, z0, height, out);
        }
    }
}
