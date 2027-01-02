package dev.elysium.routes;

import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;

/** Plans the long stretch between two stops over land nobody has loaded: round lakes, bays, woods and canyons too wide to see across from close by. */
final class Overland {
    /** Ground, water and woods of far land. Null where it isn't known. Any thread. */
    interface Land { Lie at(int x, int z); }
    /** @param woods the share of the ground under trees, 0 to 1 */
    record Lie(float ground, float deep, float woods) { }

    private static final boolean CUBES = FabricLoader.getInstance().isModLoaded("chunks3");
    /** At most this many places are looked at; past that a straight line must do. */
    private static final int MOST = 30_000;

    private Overland() { }

    /** Points to pass on the way, the last of them the goal itself. Only the 1:1 world knows its land ahead of time; elsewhere it is the straight line. */
    static CompletableFuture<List<double[]>> plan(ServerLevel level, double x0, double z0, double x1, double z1, double size, double wide) {
        List<double[]> straight = List.of(new double[]{x1, z1});
        Land land = CUBES ? FarLand.of(level) : null;
        if (land == null || Math.hypot(x1 - x0, z1 - z0) < 2 * Trail.REACH) return CompletableFuture.completedFuture(straight);
        return CompletableFuture.supplyAsync(() -> {
            List<double[]> way = search(land, x0, z0, x1, z1, size, wide);
            return way == null ? straight : way;
        }, Util.backgroundExecutor());
    }

    /** @param wide the whole width of the hull, and some more for many legs */
    static List<double[]> search(Land land, double x0, double z0, double x1, double z1, double size, double wide) {
        double far = Math.hypot(x1 - x0, z1 - z0);
        int cell = 32;
        while (cell < 256 && far / cell > 120) cell *= 2;
        int gi = (int) Math.round((x1 - x0) / cell), gj = (int) Math.round((z1 - z0) / cell);
        double wade = 0.4 * size;
        Long2FloatOpenHashMap best = new Long2FloatOpenHashMap();
        best.defaultReturnValue(Float.POSITIVE_INFINITY);
        Long2LongOpenHashMap from = new Long2LongOpenHashMap();
        java.util.HashMap<Long, Lie> seen = new java.util.HashMap<>();
        it.unimi.dsi.fastutil.longs.LongOpenHashSet done = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        record Open(float guess, int i, int j) { }
        // A narrow mech walks between the trunks at half its pace; from about 13 blocks wide it hardly gets through, however long its legs.
        float thick = (float) Math.clamp(1 + 0.9 * (wide - 5), 1, 9);
        // Where all the land is hard going it must not look everywhere for better, or it would look at too many places and give up.
        float toll = 0;
        for (int k = 1; k < 16; k++) { Lie l = land.at((int) (x0 + (x1 - x0) * k / 16), (int) (z0 + (z1 - z0) * k / 16)); toll += (l == null ? 0 : thick * woods(l)) / 15; }
        float pull = Math.max(1, 0.6f * (1 + toll));
        PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Float.compare(a.guess, b.guess));
        open.add(new Open(0, 0, 0));
        best.put(key(0, 0), 0);
        int step = cell;
        java.util.function.BiFunction<Integer, Integer, Lie> look = (i, j) -> seen.computeIfAbsent(key(i, j), k -> land.at((int) x0 + i * step, (int) z0 + j * step));
        while (!open.isEmpty() && seen.size() < MOST) {
            Open o = open.poll();
            long at = key(o.i, o.j);
            if (!done.add(at)) continue;
            if (o.i == gi && o.j == gj) {
                List<double[]> way = new ArrayList<>();
                for (long k = at; k != key(0, 0); k = from.get(k)) way.add(new double[]{x0 + (int) (k >> 32) * (double) cell, z0 + (int) k * (double) cell});
                if (!way.isEmpty()) way.set(0, new double[]{x1, z1});
                Collections.reverse(way);
                return thin(way, x0, z0);
            }
            Lie here = look.apply(o.i, o.j);
            for (int dj = -1; dj <= 1; dj++) for (int di = -1; di <= 1; di++) {
                if (di == 0 && dj == 0) continue;
                int i = o.i + di, j = o.j + dj;
                long to = key(i, j);
                if (done.contains(to)) continue;
                double run = Math.hypot(di, dj);
                Lie there = look.apply(i, j);
                float c = 1 + (there == null ? 0 : thick * woods(there));
                if (here != null && there != null) {
                    double slope = Math.abs(there.ground - here.ground) / (run * cell);
                    c += 15 * (float) (slope * slope);
                    // Steep land on the whole still has a way up it here and there; a cliff seldom has.
                    if (slope > 0.6) c += 30;
                    // The goal itself may be drawn in a lake: it goes as near as it can.
                    if (there.deep > wade) c += 60; else if (there.deep > 0) c += 1;
                }
                float sum = o.i == 0 && o.j == 0 ? (float) run * c : best.get(at) + (float) run * c;
                if (sum >= best.get(to)) continue;
                best.put(to, sum);
                from.put(to, at);
                open.add(new Open(sum + pull * (float) Math.hypot(i - gi, j - gj), i, j));
            }
        }
        return null;
    }

    /** Scattered trees are no hindrance; over half under crowns, it is all trunks. */
    private static float woods(Lie l) { return Math.clamp((l.woods - 0.15f) / 0.45f, 0, 1); }

    private static long key(int i, int j) { return (long) i << 32 | j & 0xFFFFFFFFL; }

    /** Keeps only the corners. */
    private static List<double[]> thin(List<double[]> way, double x0, double z0) {
        List<double[]> out = new ArrayList<>();
        double px = x0, pz = z0;
        for (int k = 0; k < way.size(); k++) {
            double[] a = way.get(k), b = k + 1 < way.size() ? way.get(k + 1) : null;
            if (b != null && Math.abs((a[0] - px) * (b[1] - a[1]) - (a[1] - pz) * (b[0] - a[0])) < 1e-3) continue;
            out.add(a);
            px = a[0];
            pz = a[1];
        }
        return out;
    }
}
