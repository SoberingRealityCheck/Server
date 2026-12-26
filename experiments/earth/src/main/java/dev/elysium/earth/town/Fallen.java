package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;

/**
 * A tower that has gone over: it lies beside its stump in two or three lengths, half crushed under its own weight. What
 * were floors are now walls across it, what were walls are roof and ground, and the lift shaft is a way through. No
 * length lies flat: each has rolled onto an edge, long stretches have lost their roof and show the old floors as ribs,
 * and rubble has spilled out along both sides.
 */
final class Fallen {
    final Building tower;
    /** Direction it fell in, and metres from the tower's middle to the near and far end. */
    final double ax, az, from, to;
    /** Half its breadth, and how high the crushed shell still stands. */
    final double half, high;
    /** How far rubble can spill beyond the shell, and how much taller than {@link #high} its raised edge can stand. */
    private static final double SPILL = 9, RAISED = 1.5;
    /** Where it broke, and how far each length was knocked aside: metres at its start and per metre further. */
    private final double[] breaks, aside, skew, roll, ground;

    private Fallen(Building b, double ax, double az, double from, double to, double half, double high, double[] breaks, double[] aside, double[] skew, double[] roll, double[] ground) {
        tower = b; this.ax = ax; this.az = az; this.from = from; this.to = to; this.half = half; this.high = high;
        this.breaks = breaks; this.aside = aside; this.skew = skew; this.roll = roll; this.ground = ground;
    }

    /** The fallen part of a toppled building, or null where it would lie in water or up a steep slope. */
    static Fallen of(Building b, Towns.Land land) {
        int quarter = (int) (4 * b.roll(47));
        // As broad as it is long, a shell looks like a low hall: such a tower goes over its narrow side.
        double length = (b.storeys - b.stump) * b.storey * 0.94;
        if ((quarter % 2 == 0 ? b.alongV : b.alongU) > 0.5 * length && (quarter % 2 == 0) == (b.alongV > b.alongU)) quarter ^= 1;
        double ax = quarter % 2 == 0 ? b.cos : -b.sin, az = quarter % 2 == 0 ? b.sin : b.cos;
        if (quarter > 1) { ax = -ax; az = -az; }
        double deep = quarter % 2 == 0 ? b.alongU : b.alongV, broad = quarter % 2 == 0 ? b.alongV : b.alongU;
        double from = deep / 2 + 3, to = from + length;
        int n = to - from > 90 ? 3 : 2;
        double[] breaks = new double[n + 1], aside = new double[n], skew = new double[n], roll = new double[n], ground = new double[9];
        breaks[0] = from; breaks[n] = to;
        for (int i = 1; i < n; i++) breaks[i] = from + (to - from) * (i + 0.5 * (b.roll(160 + i) - 0.5)) / n;
        for (int i = 0; i < n; i++) {
            skew[i] = (b.roll(170 + i) - 0.5) * 0.2 * (i + 1);
            roll[i] = (b.roll(49) < 0.5 ? -1 : 1) * (0.2 + 0.4 * b.roll(190 + i));
            aside[i] = i == 0 ? 0 : aside[i - 1] + skew[i - 1] * (breaks[i] - breaks[i - 1]) + 5 * (b.roll(180 + i) - 0.5);
        }
        for (int i = 0; i < ground.length; i++) {
            double a = from + (to - from) * i / (ground.length - 1), x = b.cx + ax * a, z = b.cz + az * a;
            if (land.wet(x, z)) return null;
            ground[i] = land.ground(1, x, z);
            if (i > 0 && Math.abs(ground[i] - ground[i - 1]) > 0.35 * (to - from) / (ground.length - 1)) return null;
        }
        return new Fallen(b, ax, az, from, to, broad / 2, Math.clamp(deep * (0.6 + 0.3 * b.roll(48)), 8, 30), breaks, aside, skew, roll, ground);
    }

    /** Metres along it, across it from its middle, from the nearest break, and out from the shell where only rubble lies; null off it. */
    double[] at(double x, double z) {
        double dx = x - tower.cx, dz = z - tower.cz, a = dx * ax + dz * az, w = dz * ax - dx * az;
        if (a < from || a > to + SPILL || Math.abs(w) > half + SPILL + 0.4 * (to - from)) return null;
        int i = 0;
        while (i < roll.length - 1 && a > breaks[i + 1]) i++;
        w -= aside[i] + skew[i] * (a - breaks[i]);
        double out = Math.hypot(Math.max(0, Math.abs(w) - half), Math.max(0, a - to));
        // The way through the shaft stays clear at the far end.
        if (out > 0 && (spill(a, w, out) < 1 || Math.abs(w) < 3)) return null;
        return new double[]{a, w, Math.min(a - breaks[i], breaks[i + 1] - a), out, roll[i]};
    }

    /** The ground it lies on. */
    double base(double a) {
        double t = Math.clamp((a - from) / (to - from), 0, 1) * (ground.length - 1);
        int i = Math.min((int) t, ground.length - 2);
        return ground[i] + (ground[i + 1] - ground[i]) * (t - i);
    }

    private double spill(double a, double w, double out) {
        return 4.5 * tower.noise.even(a, w + (tower.key & 1023), 8, 198) * (1 - out / SPILL);
    }

    /** No part of it stands higher over {@link #base}. */
    double most() { return high * RAISED; }

    /** Whether the roof is gone here, so that the old floors stand up like ribs. */
    boolean open(double a, double w) { return tower.noise.even(a + 0.25 * w, tower.key & 1023, 26, 199) > 0.66 - 0.25 * tower.skin; }

    /** How high the shell or its rubble stands at a place {@link #at} gave, in metres over {@link #base}. */
    double stands(double[] p) {
        double a = p[0], w = p[1], end = p[2];
        if (p[3] > 0) return spill(a, w, p[3]);
        Noise noise = tower.noise;
        double torn = noise.even(a, w + (tower.key & 1023), 11, 190), tip = (a - from) / (to - from);
        double h = high * (1 - 0.35 * tip) * (1 + p[4] * w / half) * (0.72 + 0.4 * noise.even(a, tower.key & 1023, 34, 191));
        if (end < 9) h *= 0.25 + 0.75 * Math.clamp(end / 9 + 0.5 * (torn - 0.5), 0, 1);
        return Math.min(h, most());
    }
}
