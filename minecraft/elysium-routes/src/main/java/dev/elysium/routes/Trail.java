package dev.elysium.routes;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.world.level.ChunkPos;

/**
 * Finds a way for one walker over the land close about it. The square is cut into cells about a third of a leg wide. What sticks out of the
 * ground higher than a step (trunks, walls, boulders) is found by opening the heights: a square lowered and raised again keeps hills and
 * loses whatever is narrower than it. Runs on any thread, on readings nobody changes.
 */
final class Trail {
    /** How far round a walker is searched, in blocks. */
    static final int REACH = 64;
    /** The widest thing taken for a trunk or a wall and not for a hill, in blocks either way. */
    private static final int NARROW = 4;
    private static final float SHUT = Float.POSITIVE_INFINITY;

    /** @param size how long its legs are; @param wide half its hull's width */
    record Walker(double x, double z, double size, double wide) { }
    /** A spot that turned out not to let it through. */
    record Snag(double x, double z, double wide) { }
    /** @param whole whether it ends where it was meant to */
    record Way(double[] x, double[] z, boolean whole) {
        int length() { return x.length; }
    }

    private final int cell, across;
    private final int left, top;
    private final float[] height, cost;

    private Trail(Long2ObjectOpenHashMap<Ground.Plot> plots, Walker w, List<Snag> snags) {
        cell = Math.clamp((int) Math.round(w.size / 3), 1, 4);
        across = 2 * REACH / cell + 1;
        left = Math.floorDiv((int) Math.floor(w.x), cell) * cell - across / 2 * cell;
        top = Math.floorDiv((int) Math.floor(w.z), cell) * cell - across / 2 * cell;
        height = new float[across * across];
        cost = new float[across * across];
        heights(plots, w);
        widen(w);
        for (Snag s : snags) {
            double far = s.wide + w.wide * 0.5;
            for (int n = 0; n < cost.length; n++) if (Math.hypot(midX(n) - s.x, midZ(n) - s.z) < far) cost[n] = Math.max(cost[n], 40);
        }
    }

    private double midX(int n) { return left + (n % across + 0.5) * cell; }
    private double midZ(int n) { return top + (n / across + 0.5) * cell; }
    private int cellAt(double x, double z) {
        int i = Math.clamp((int) Math.floor((x - left) / cell), 0, across - 1), j = Math.clamp((int) Math.floor((z - top) / cell), 0, across - 1);
        return j * across + i;
    }

    /** What each cell's ground is, and what stands or lies on it that a foot can't pass. */
    private void heights(Long2ObjectOpenHashMap<Ground.Plot> plots, Walker w) {
        int wide = across * cell, pad = 2 * NARROW, side = wide + 2 * pad;
        float[] raw = new float[side * side], canopy = new float[side * side];
        byte[] water = new byte[side * side];
        for (int z = 0; z < side; z++) for (int x = 0; x < side; x++) {
            int bx = left - pad + x, bz = top - pad + z, n = z * side + x, in = (bz & 15) << 4 | bx & 15;
            Ground.Plot p = plots.get(ChunkPos.pack(bx >> 4, bz >> 4));
            raw[n] = p == null || p.top()[in] == Ground.UNKNOWN ? Float.NaN : p.top()[in];
            if (!Float.isNaN(raw[n])) { canopy[n] = p.canopy()[in]; water[n] = p.water()[in]; }
        }
        float[] bare = slide(slide(raw, side, NARROW, true), side, NARROW, false);
        // A foot goes up 0.45 of a leg and down 0.5; less than that, so that it needn't land on the very edge.
        double step = Math.max(1.1, 0.38 * w.size), wade = 0.45 * w.size;
        for (int j = 0; j < across; j++) for (int i = 0; i < across; i++) {
            float sum = 0, c = 1;
            int known = 0;
            for (int b = 0; b < cell * cell; b++) {
                int n = (pad + j * cell + b / cell) * side + pad + i * cell + b % cell;
                if (Float.isNaN(raw[n])) continue;
                known++;
                sum += bare[n];
                if (raw[n] - bare[n] > step) c = SHUT;
                if (water[n] > wade) c = SHUT;
                else if (water[n] > 0) c += 1.5f * water[n] / (cell * cell);
                // Leaves low enough to brush the hull: it gets through, but would sooner not.
                float leaves = canopy[n] - raw[n] - water[n];
                if (leaves > step && c != SHUT) c += 2.5f / (cell * cell);
            }
            int n = j * across + i;
            height[n] = known == 0 ? Float.NaN : sum / known;
            cost[n] = known == 0 ? 3 : c;
        }
        // Edges and slopes, from how the ground differs to the cells beside it.
        float[] steep = cost.clone();
        for (int j = 0; j < across; j++) for (int i = 0; i < across; i++) {
            int n = j * across + i;
            float most = 0;
            if (i + 1 < across) most = Math.max(most, Math.abs(height[n + 1] - height[n]));
            if (i > 0) most = Math.max(most, Math.abs(height[n - 1] - height[n]));
            if (j + 1 < across) most = Math.max(most, Math.abs(height[n + across] - height[n]));
            if (j > 0) most = Math.max(most, Math.abs(height[n - across] - height[n]));
            if (Float.isNaN(most)) continue;
            if (most > Math.max(step, 1.25 * cell)) steep[n] = SHUT; else steep[n] += 12 * (most / cell) * (most / cell);
        }
        System.arraycopy(steep, 0, cost, 0, cost.length);
    }

    /** Keeps the middle of the hull half its width off whatever is shut, and makes the ground just outside that dearer. */
    private void widen(Walker w) {
        int near = (int) Math.ceil(w.wide / cell), out = near + Math.max(1, (int) Math.round(w.size / 3 / cell));
        float[] was = cost.clone();
        for (int n = 0; n < was.length; n++) if (was[n] == SHUT) {
            int i = n % across, j = n / across;
            for (int dj = -out; dj <= out; dj++) for (int di = -out; di <= out; di++) {
                if (i + di < 0 || j + dj < 0 || i + di >= across || j + dj >= across) continue;
                double far = Math.hypot(di, dj);
                int m = (j + dj) * across + i + di;
                if (far * cell <= w.wide) cost[m] = SHUT; else if (far <= out && cost[m] != SHUT) cost[m] = Math.max(cost[m], was[m] + 2);
            }
        }
        // Already in the thick of it: let it out, at a price.
        double free = Math.max(w.size, 2 * w.wide);
        for (int n = 0; n < cost.length; n++) if (cost[n] == SHUT && Math.hypot(midX(n) - w.x, midZ(n) - w.z) < free) cost[n] = was[n] == SHUT ? 200 : 30;
    }

    private static float[] slide(float[] of, int side, int by, boolean least) {
        float[] a = new float[of.length], b = new float[of.length];
        for (int pass = 0; pass < 2; pass++) {
            float[] from = pass == 0 ? of : a, to = pass == 0 ? a : b;
            int step = pass == 0 ? 1 : side;
            for (int n = 0; n < of.length; n++) {
                int at = pass == 0 ? n % side : n / side;
                float best = Float.NaN;
                for (int k = Math.max(-by, -at); k <= Math.min(by, side - 1 - at); k++) {
                    float v = from[n + k * step];
                    if (Float.isNaN(v)) continue;
                    if (Float.isNaN(best) || (least ? v < best : v > best)) best = v;
                }
                to[n] = best;
            }
        }
        return b;
    }

    /**
     * The cheapest way from a walker to ({@code x}, {@code z}), or as near to it as the land allows; straying far from the line
     * {@code (x0, z0)} to there costs a little. Null if it can't move at all.
     */
    static Way find(Long2ObjectOpenHashMap<Ground.Plot> plots, Walker w, List<Snag> snags, double x0, double z0, double x, double z) {
        Trail t = new Trail(plots, w, snags);
        int count = t.cost.length, start = t.cellAt(w.x, w.z), goal = t.cellAt(x, z);
        float[] best = new float[count];
        int[] from = new int[count];
        boolean[] done = new boolean[count];
        Arrays.fill(best, SHUT);
        record Open(float guess, int at) { }
        PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Float.compare(a.guess, b.guess));
        best[start] = 0;
        from[start] = -1;
        open.add(new Open(0, start));
        double lx = x - x0, lz = z - z0, line = Math.max(1, Math.hypot(lx, lz));
        int nearest = start;
        double least = Double.MAX_VALUE;
        while (!open.isEmpty()) {
            int at = open.poll().at;
            if (done[at]) continue;
            done[at] = true;
            int i = at % t.across, j = at / t.across;
            double left = Math.hypot(i - goal % t.across, j - goal / t.across);
            // Nearer is better, but not at any price: of two dead ends it takes the one less far round.
            if (left + 0.05 * best[at] < least) { least = left + 0.05 * best[at]; nearest = at; }
            if (left <= 1) { nearest = at; break; }
            for (int dj = -1; dj <= 1; dj++) for (int di = -1; di <= 1; di++) {
                int a = i + di, b = j + dj;
                if (di == 0 && dj == 0 || a < 0 || b < 0 || a >= t.across || b >= t.across) continue;
                int to = b * t.across + a;
                if (done[to] || t.cost[to] == SHUT || di != 0 && dj != 0 && (t.cost[j * t.across + a] == SHUT || t.cost[b * t.across + i] == SHUT)) continue;
                double off = Math.abs((t.midX(to) - x0) * lz - (t.midZ(to) - z0) * lx) / line;
                float c = (float) (best[at] + Math.hypot(di, dj) * (t.cost[to] + 0.01 * off));
                if (c >= best[to]) continue;
                best[to] = c;
                from[to] = at;
                open.add(new Open((float) (c + Math.hypot(a - goal % t.across, b - goal / t.across)), to));
            }
        }
        List<Integer> cells = new ArrayList<>();
        for (int n = nearest; n >= 0; n = from[n]) cells.add(n);
        Collections.reverse(cells);
        double[] wx = new double[cells.size()], wz = new double[cells.size()];
        for (int k = 0; k < wx.length; k++) { wx[k] = t.midX(cells.get(k)); wz[k] = t.midZ(cells.get(k)); }
        // Rounded off a little, as nothing that heavy turns on the spot at every cell.
        for (int pass = 0; pass < 2; pass++) for (int k = 1; k < wx.length - 1; k++) { wx[k] = (wx[k - 1] + 2 * wx[k] + wx[k + 1]) / 4; wz[k] = (wz[k - 1] + 2 * wz[k] + wz[k + 1]) / 4; }
        return new Way(wx, wz, Math.hypot(t.midX(nearest) - x, t.midZ(nearest) - z) < Math.max(4, 2.5 * t.cell));
    }
}
