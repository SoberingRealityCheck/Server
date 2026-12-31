package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One subway line, laid out so that Create's trains can run on it: straights along the grid or its diagonals, joined by
 * bends of 45 degrees, sideways shifts and slopes that its own track placement would accept (bake/subway/bake.py lays them
 * along the real line). Two tracks run three blocks either side of the middle. What has survived of them lies in stretches.
 */
final class Rails {
    static final int[][] EIGHT = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    static final int STRAIGHT = 0, SHIFT = 1, TURN = 2, SLOPE = 3;
    /** Track is lost at least once in this many blocks: laying one block makes Create follow the whole piece it joins. */
    private static final int GAP = 72;
    private static final boolean WHOLE = Boolean.getBoolean("elysium.earth.subways.whole");

    /** @param n blocks along, or how far sideways (right is positive), which way it turns, or how much it rises over {@code along} */
    record Move(int kind, int n, int along) {}
    record Track(BlockState state, CompoundTag tag) {}

    final int line, x2, z2, heading, y;
    final Move[] moves;
    final List<Station> stations = new ArrayList<>();

    Rails(int line, int x2, int z2, int heading, int y, Move[] moves) { this.line = line; this.x2 = x2; this.z2 = z2; this.heading = heading; this.y = y; this.moves = moves; }

    /** The middle of the line about every block, and the tracks. */
    static final class Laid {
        /** Along the line, metres from its start; the middle; its bed; which way it runs. */
        double[] s = new double[1024], x = new double[1024], z = new double[1024], y = new double[1024], dx = new double[1024], dz = new double[1024];
        int size;
        final Long2ObjectOpenHashMap<int[]> chunks = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<Track> tracks = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<List<BlockPos>> tagged = new Long2ObjectOpenHashMap<>();

        private void add(double px, double py, double pz, double ax, double az) {
            if (size > 0 && Math.hypot(px - x[size - 1], pz - z[size - 1]) < 0.3) return;
            if (size == s.length) { int n = size * 2; s = java.util.Arrays.copyOf(s, n); x = java.util.Arrays.copyOf(x, n); z = java.util.Arrays.copyOf(z, n); y = java.util.Arrays.copyOf(y, n); dx = java.util.Arrays.copyOf(dx, n); dz = java.util.Arrays.copyOf(dz, n); }
            double l = Math.hypot(ax, az);
            s[size] = size == 0 ? 0 : s[size - 1] + Math.hypot(px - x[size - 1], pz - z[size - 1]);
            x[size] = px; y[size] = py; z[size] = pz; dx[size] = ax / l; dz[size++] = az / l;
        }

        int[] in(int cx, int cz) { return chunks.get(flat(cx, cz)); }
    }

    static long flat(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    /** Whether a track has lost its rails at a distance along the line. {@code side} is -1 or 1. */
    boolean gone(Noise noise, int side, double s) {
        if (WHOLE) return false;
        int c = Math.floorDiv((int) s, GAP), k = line * 2 + (side > 0 ? 1 : 0);
        for (int n = c - 1; n <= c; n++) {
            double from = n * GAP + 30 * noise.hash(n, k, 501), r = noise.hash(n, k, 502);
            // Mostly a few metres; one stretch in four has nearly nothing left.
            if (s >= from && s < from + (r < 0.25 ? 40 + 60 * noise.hash(n, k, 503) : 4 + 14 * r)) return true;
        }
        return false;
    }

    private static double[] bezier(double[] a, double[] b, double[] da, double[] db, double h, double t) {
        double u = 1 - t, k0 = u * u * u, k1 = 3 * u * u * t, k2 = 3 * u * t * t, k3 = t * t * t;
        double[] p = new double[3];
        for (int i = 0; i < 3; i++) p[i] = k0 * a[i] + k1 * (a[i] + da[i] * h) + k2 * (b[i] + db[i] * h) + k3 * b[i];
        return p;
    }

    /** How far the handles of Create's curves reach (BezierConnection.Runtime). */
    private static double handle(double[] a, double[] b, int[] d, int[] e, int kind) {
        double wide = Math.hypot(b[0] - a[0], b[2] - a[2]);
        if (kind == SHIFT) {
            double l = Math.hypot(d[0], d[1]), along = ((b[0] - a[0]) * d[0] + (b[2] - a[2]) * d[1]) / l, across = Math.abs((b[0] - a[0]) * d[1] - (b[2] - a[2]) * d[0]) / l;
            double min = Math.min(along, across), max = Math.max(along, across);
            if (min > 1.2 && max / min < 3) return max - min;
        }
        if (kind == TURN) return wide / 2 / Math.sin(Math.PI / 8) * 4 / 3 * Math.tan(Math.PI / 16);
        return Math.sqrt(wide * wide + (b[1] - a[1]) * (b[1] - a[1])) / 3;
    }

    private static double[] unit(int[] d, int sign) { double l = Math.hypot(d[0], d[1]); return new double[]{sign * d[0] / l, 0, sign * d[1] / l}; }

    Laid lay(Noise noise) {
        Laid l = new Laid();
        double x = x2 / 2.0, z = z2 / 2.0;
        int h = heading, bed = y;
        l.add(x, y, z, EIGHT[h][0], EIGHT[h][1]);
        for (Move m : moves) {
            int[] d = EIGHT[h], r = EIGHT[h + 2 & 7];
            if (m.kind == STRAIGHT) {
                straight(l, noise, x, z, h, bed, m.n);
                x += d[0] * m.n; z += d[1] * m.n;
                continue;
            }
            int k = m.kind == TURN ? h + m.n & 7 : h, pad = m.kind == TURN ? 2 : m.kind == SHIFT ? 1 : 0;
            int[] e = EIGHT[k];
            double[] a = {x + d[0] * pad, bed, z + d[1] * pad}, b;
            if (m.kind == TURN) {
                boolean slant = h % 2 == 1;
                double u = slant ? 9.5 : 13.5, v = slant ? 13.5 : 9.5;
                b = new double[]{a[0] + d[0] * u + e[0] * v, bed, a[2] + d[1] * u + e[1] * v};
            } else if (m.kind == SHIFT) {
                int side = Integer.signum(m.n), w = Math.abs(m.n);
                b = new double[]{a[0] + d[0] * 2 * w + side * r[0] * w, bed, a[2] + d[1] * 2 * w + side * r[1] * w};
            } else b = new double[]{x + d[0] * m.along, bed + m.n, z + d[1] * m.along};
            double from = l.s[l.size - 1], reach = handle(a, b, d, e, m.kind);
            double[] da = unit(d, 1), db = unit(e, -1);
            for (int n = 1; n <= pad; n++) l.add(x + d[0] * n, bed, z + d[1] * n, d[0], d[1]);
            int steps = (int) Math.ceil(Math.hypot(b[0] - a[0], b[2] - a[2]) * 1.1);
            for (int n = 1; n <= steps; n++) {
                double[] p = bezier(a, b, da, db, reach, (double) n / steps), q = bezier(a, b, da, db, reach, (n - 0.5) / steps);
                l.add(p[0], p[1], p[2], p[0] - q[0], p[2] - q[2]);
            }
            for (int n = 1; n <= pad; n++) l.add(b[0] + e[0] * n, b[1], b[2] + e[1] * n, e[0], e[1]);
            double to = l.s[l.size - 1];
            for (int side = -1; side <= 1; side += 2) {
                double[] o = off(h, side * 3), w = off(k, side * 3);
                // On the inside of a bend the straights end earlier, on the outside later.
                int early = m.kind == TURN ? side * m.n : 0;
                double[] sa = {a[0] + o[0] - d[0] * early, a[1], a[2] + o[1] - d[1] * early}, sb = {b[0] + w[0] + e[0] * early, b[1], b[2] + w[1] + e[1] * early};
                for (int n = 0; n < pad - early; n++) piece(l, noise, side, from + n, x + o[0] + d[0] * (n + 0.5), bed, z + o[1] + d[1] * (n + 0.5), h);
                for (int n = 0; n < pad - early; n++) piece(l, noise, side, to - n, b[0] + w[0] + e[0] * (pad - n - 0.5), (int) b[1], b[2] + w[1] + e[1] * (pad - n - 0.5), k);
                curve(l, noise, side, from, to, sa, sb, d, e);
            }
            x = b[0] + e[0] * pad; z = b[2] + e[1] * pad; bed = (int) b[1]; h = k;
        }
        it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<it.unimi.dsi.fastutil.ints.IntArrayList> by = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        for (int n = 0; n < l.size; n++) by.computeIfAbsent(flat((int) Math.floor(l.x[n]) >> 4, (int) Math.floor(l.z[n]) >> 4), i -> new it.unimi.dsi.fastutil.ints.IntArrayList()).add(n);
        for (var one : by.long2ObjectEntrySet()) l.chunks.put(one.getLongKey(), one.getValue().toIntArray());
        for (long at : l.tracks.keySet()) if (l.tracks.get(at).tag != null) {
            // A packed position keeps twelve bits of its height, too few for Mexico City.
            BlockPos p = new BlockPos(BlockPos.getX(at), y + (BlockPos.getY(at) - y << 20 >> 20), BlockPos.getZ(at));
            l.tagged.computeIfAbsent(BlockPos.asLong(p.getX() >> 4, p.getY() >> 4, p.getZ() >> 4), i -> new ArrayList<>()).add(p);
        }
        return l;
    }

    /** From the middle to a track: across the grid by its distance, on diagonals by as many whole blocks as come nearest. */
    private static double[] off(int h, int by) {
        int[] r = EIGHT[h + 2 & 7];
        int n = h % 2 == 0 ? by : Integer.signum(by) * (int) Math.round(Math.abs(by) / Math.sqrt(2));
        return new double[]{r[0] * n, r[1] * n};
    }

    private void straight(Laid l, Noise noise, double x, double z, int h, int bed, int n) {
        int[] d = EIGHT[h];
        double step = Math.hypot(d[0], d[1]), from = l.s[l.size - 1];
        for (int i = 1; i <= n; i++) l.add(x + d[0] * i, bed, z + d[1] * i, d[0], d[1]);
        boolean[][] done = new boolean[2][n];
        for (Station st : stations) if (st.spread > 0 && h % 2 == 0) {
            // The tracks part to make room for an island, and meet again.
            int mid = (int) Math.round((st.x + (st.axis == 0 ? 0 : 0.5) - x) * d[0] + (st.z + (st.axis == 1 ? 0 : 0.5) - z) * d[1]);
            double beside = Math.abs((st.x + 0.5 * st.axis - x) * d[1]) + Math.abs((st.z + 0.5 * (1 - st.axis) - z) * d[0]);
            if (beside > 0.1 || mid - st.half < 0 || mid + st.half > n || st.bed != bed) continue;
            int a = mid - st.half + 2, long_ = 2 * st.spread, b = mid + st.half - 2 - long_;
            for (int side = -1; side <= 1; side += 2) {
                double[] in = off(h, side * 3), out = off(h, side * (3 + st.spread));
                double[] p = {x + d[0] * a + in[0], bed, z + d[1] * a + in[1]}, q = {x + d[0] * (a + long_) + out[0], bed, z + d[1] * (a + long_) + out[1]};
                double[] v = {x + d[0] * b + out[0], bed, z + d[1] * b + out[1]}, w = {x + d[0] * (b + long_) + in[0], bed, z + d[1] * (b + long_) + in[1]};
                curve(l, noise, side, from + a, from + a + long_, p, q, d, d);
                curve(l, noise, side, from + b, from + b + long_, v, w, d, d);
                for (int i = a; i < b + long_; i++) {
                    done[side > 0 ? 1 : 0][i] = true;
                    if (i >= a + long_ && i < b) piece(l, noise, side, from + i, x + out[0] + d[0] * (i + 0.5), bed, z + out[1] + d[1] * (i + 0.5), h);
                }
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            double[] o = off(h, side * 3);
            for (int i = 0; i < n; i++) if (!done[side > 0 ? 1 : 0][i]) piece(l, noise, side, from + i * step, x + o[0] + d[0] * (i + 0.5), bed, z + o[1] + d[1] * (i + 0.5), h);
        }
    }

    private void piece(Laid l, Noise noise, int side, double s, double x, int bed, double z, int h) {
        if (gone(noise, side, s)) return;
        l.tracks.putIfAbsent(BlockPos.asLong((int) Math.floor(x), bed + 1, (int) Math.floor(z)), new Track(track(h), null));
    }

    /** A curve is kept in both of its ends, and each end must lie on a straight that leads out of it. */
    private void curve(Laid l, Noise noise, int side, double from, double to, double[] a, double[] b, int[] d, int[] e) {
        for (double s = from - 1; s <= to + 1; s += 0.5) if (gone(noise, side, s)) return;
        BlockPos p = BlockPos.containing(a[0] - d[0] * 0.5, a[1] + 1.01, a[2] - d[1] * 0.5), q = BlockPos.containing(b[0] + e[0] * 0.5, b[1] + 1.01, b[2] + e[1] * 0.5);
        end(l, p, q, a, b, d, new int[]{-e[0], -e[1]}, true);
        end(l, q, p, b, a, new int[]{-e[0], -e[1]}, d, false);
    }

    private void end(Laid l, BlockPos at, BlockPos other, double[] a, double[] b, int[] d, int[] e, boolean first) {
        Track was = l.tracks.get(at.asLong());
        CompoundTag tag = was != null && was.tag != null ? was.tag : new CompoundTag();
        if (tag.isEmpty()) {
            tag.putString("id", "create:track");
            tag.putInt("x", at.getX()); tag.putInt("y", at.getY()); tag.putInt("z", at.getZ());
            tag.put("Connections", new ListTag());
        }
        CompoundTag c = new CompoundTag();
        c.putBoolean("Girder", false);
        c.putBoolean("Primary", first);
        c.put("Positions", pair(new IntArrayTag(new int[]{0, 0, 0}), new IntArrayTag(new int[]{other.getX() - at.getX(), other.getY() - at.getY(), other.getZ() - at.getZ()})));
        c.put("Starts", pair(vec(a[0] - at.getX(), a[1] + 1 - at.getY(), a[2] - at.getZ()), vec(b[0] - at.getX(), b[1] + 1 - at.getY(), b[2] - at.getZ())));
        c.put("Axes", pair(vec(d[0], 0, d[1]), vec(e[0], 0, e[1])));
        c.put("Normals", pair(vec(0, 1, 0), vec(0, 1, 0)));
        c.putString("Material", "create:andesite");
        tag.getListOrEmpty("Connections").add(c);
        int h = 0;
        while (EIGHT[h][0] != d[0] || EIGHT[h][1] != d[1]) h++;
        BlockState s = track(h);
        for (var p : s.getProperties()) if (p.getName().equals("turn")) s = s.setValue((net.minecraft.world.level.block.state.properties.BooleanProperty) p, true);
        l.tracks.put(at.asLong(), new Track(s, tag));
    }

    private static ListTag vec(double x, double y, double z) { ListTag t = new ListTag(); t.add(DoubleTag.valueOf(x)); t.add(DoubleTag.valueOf(y)); t.add(DoubleTag.valueOf(z)); return t; }

    static net.minecraft.nbt.Tag pair(net.minecraft.nbt.Tag a, net.minecraft.nbt.Tag b) { ListTag t = new ListTag(); t.add(a); t.add(b); return t; }

    private static final BlockState[] SHAPES = new BlockState[4];

    /** Straight track along one of the eight ways, or plain rails where Create is missing. */
    static BlockState track(int h) {
        BlockState s = SHAPES[h & 3];
        if (s != null) return s;
        var create = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("create", "track"));
        s = create.isEmpty() ? Blocks.RAIL.defaultBlockState() : create.get().defaultBlockState();
        for (var p : s.getProperties()) if (p.getName().equals("shape") && create.isPresent()) s = shape(s, p, new String[]{"xo", "pd", "zo", "nd"}[h & 3]);
        return SHAPES[h & 3] = s;
    }
    private static <T extends Comparable<T>> BlockState shape(BlockState s, net.minecraft.world.level.block.state.properties.Property<T> p, String name) { return s.setValue(p, p.getValue(name).orElseThrow()); }
}
