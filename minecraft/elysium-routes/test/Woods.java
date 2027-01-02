package dev.elysium.routes;

import java.util.*;
import net.minecraft.server.level.ServerLevel;

/** Long routes over real land, for {@code EarthWoods}: how much of them lies under trees, against the straight line. */
public final class Woods {
    public static boolean look(ServerLevel level, int x0, int z0, java.util.function.Consumer<String> say) {
        Overland.Land land = FarLand.of(level);
        int step = 250, n = 72;
        float[][] woods = new float[n][n];
        int known = 0;
        for (int turn = 0; turn < 3; turn++) for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) { Overland.Lie l = land.at(x0 + i * step, z0 + j * step); woods[i][j] = l == null ? -1 : l.woods(); if (l != null && turn == 2) known++; }
        say.accept("land known at " + known + " of " + n * n);
        for (int j = 0; j < n; j += 2) { StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(woods[i][j] < 0 ? '?' : " .:-=+*#%@".charAt((int) (woods[i][j] * 9.99))); say.accept(b.toString()); }
        // Pairs of open places with thick woods between them.
        var random = new Random(3);
        boolean good = true;
        int found = 0;
        for (int k = 0; k < 20000 && found < 6; k++) {
            int ai = random.nextInt(n), aj = random.nextInt(n), bi = random.nextInt(n), bj = random.nextInt(n);
            double far = Math.hypot(ai - bi, aj - bj) * step;
            if (far < 2000 || far > 6000 || woods[ai][aj] > 0.15 || woods[bi][bj] > 0.15 || woods[ai][aj] < 0 || woods[bi][bj] < 0) continue;
            double ax = x0 + ai * step, az = z0 + aj * step, bx = x0 + bi * step, bz = z0 + bj * step;
            double straight = under(land, List.of(new double[]{bx, bz}), ax, az)[1];
            if (straight < 0.35) continue;
            found++;
            for (double wide : new double[]{5, 9, 13, 25}) {
                long t = System.nanoTime();
                List<double[]> way = Overland.search(land, ax, az, bx, bz, 12, wide);
                if (way == null) { say.accept("FAIL gave up, wide " + wide); good = false; continue; }
                double[] is = under(land, way, ax, az);
                say.accept(String.format("wide %.0f: %.0f blocks for %.0f, woods %.0f%% for %.0f%%, %d corners, %.0f ms", wide, is[0], far, 100 * is[1], 100 * straight, way.size(), (System.nanoTime() - t) / 1e6));
                // Narrow mechs lose little in woods, so for them gentler slopes may be worth more.
                if (wide >= 13) good &= is[0] * is[1] <= far * straight * 1.02;
            }
        }
        return good && found > 0;
    }
    /** Length, and the share of it in thick woods. */
    private static double[] under(Overland.Land land, List<double[]> way, double x, double z) {
        double all = 0, in = 0;
        for (double[] p : way) {
            double run = Math.hypot(p[0] - x, p[1] - z);
            int n = Math.max(1, (int) (run / 30));
            for (int k = 0; k < n; k++) { Overland.Lie l = land.at((int) (x + (p[0] - x) * k / n), (int) (z + (p[1] - z) * k / n)); all += run / n; if (l != null && l.woods() > 0.4) in += run / n; }
            x = p[0]; z = p[1];
        }
        return new double[]{all, in / all};
    }
}
