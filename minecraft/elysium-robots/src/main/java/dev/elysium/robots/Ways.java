package dev.elysium.robots;

import net.minecraft.util.RandomSource;

/** Ways of fighting a machine can keep to for a while, and how each has paid: harm done less harm taken. */
final class Ways {
    private final double[] paid;
    private final RandomSource random;
    private int now;
    private double dealt, taken;
    private long until;

    Ways(int many, RandomSource random) {
        paid = new double[many];
        this.random = random;
    }

    int now() { return now; }
    void dealt(double harm) { dealt += harm; }
    void taken(double harm) { taken += harm; }

    /** Leave this one early: it has just gone badly wrong. */
    void rethink() { until = 0; }

    /** Settles the one that has run its time, or gone badly, and picks the next by how it suits (0 to 1) and how it has paid. */
    void think(long time, double[] suits) {
        if (time < until && taken - dealt < 14 && suits[now] > 0.05) return;
        paid[now] = paid[now] * 0.6 + Math.clamp((dealt - taken) / 20, -1, 1) * 0.4;
        dealt = taken = 0;
        int best = now;
        double most = -9;
        for (int i = 0; i < paid.length; i++) {
            if (suits[i] <= 0) continue;
            double worth = suits[i] + paid[i] * 0.7 + random.nextDouble() * 0.3 - (i == now ? 0.15 : 0);
            if (worth > most) {
                most = worth;
                best = i;
            }
            paid[i] *= 0.93;
        }
        now = best;
        until = time + 50 + random.nextInt(60);
    }
}
