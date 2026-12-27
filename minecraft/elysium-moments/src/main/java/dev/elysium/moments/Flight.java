package dev.elysium.moments;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How a flock of cranes comes down in the evening and leaves in the morning, as plain functions of the seed and the time.
 * Nothing about the single birds is sent or stored: every player's game works out the same sky, also for one who comes late.
 */
public final class Flight {
    /** Birds of one skein, which find each other in the air and leave in a line. */
    private static final int SKEIN = 19;

    public final int seed, count;
    /** The way they leave, and the way they come in from, in radians; the direction the roost lies along. */
    final double away, from, lie;
    private final double size;
    private final double[][] clumps;

    public Flight(int seed, int count) {
        this.seed = seed;
        this.count = count;
        away = unit(-1, 0) * Math.PI * 2;
        from = away + Math.PI + (unit(-1, 1) - 0.5) * 1.6;
        lie = unit(-1, 2) * Math.PI;
        size = Math.sqrt(count / 300.0);
        clumps = new double[7 + (int) (unit(-1, 3) * 6)][];
        for (int i = 0; i < clumps.length; i++) {
            double turn = unit(-2 - i, 0) * Math.PI * 2, far = Math.sqrt(unit(-2 - i, 1));
            clumps[i] = new double[]{Math.cos(turn) * far * 30 * size, Math.sin(turn) * far * 13 * size, 2.2 + unit(-2 - i, 2) * 3.4};
        }
    }

    /** 0 to 1, always the same for a bird and a purpose. */
    public double unit(int bird, int purpose) {
        long h = (seed * 0x9E3779B97F4A7C15L ^ bird * 0xC2B2AE3D27D4EB4FL) + purpose * 0x165667B19E3779F9L;
        h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 29) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 32) & 0xffffffL) / (double) 0x1000000L;
    }

    /** Where a bird would like to stand, from the middle of the roost; tries give it other places. */
    public Vec3 place(int bird, int attempt) {
        double[] c = clumps[(int) (unit(bird, 10) * clumps.length)];
        double turn = unit(bird, 11 + attempt * 2) * Math.PI * 2, far = Math.sqrt(-2 * Math.log(1 - unit(bird, 12 + attempt * 2) * 0.98)) * c[2] * (1 + attempt * 0.5);
        double a = c[0] + Math.cos(turn) * far, b = c[1] + Math.sin(turn) * far, cos = Math.cos(lie), sin = Math.sin(lie);
        return new Vec3(a * cos - b * sin, 0, a * sin + b * cos);
    }

    /** Seconds after the first bird that this one goes: a wave over the roost, whole groups a little apart, and a few stragglers. */
    public double leaves(int bird, Vec3 stands) {
        double wave = (stands.x * Math.cos(away + 2.2) + stands.z * Math.sin(away + 2.2) + 34 * size) / 11;
        return Math.max(0, wave) + unit(bird / SKEIN, 30) * 5 + unit(bird, 31) * 3 + (unit(bird, 32) > 0.93 ? unit(bird, 33) * 9 : 0);
    }

    /** Seconds after the first bird that this one sets down in the evening. */
    public double lands(int bird) { return 12 + Math.pow(unit(bird / 5, 34), 0.8) * 75 + unit(bird, 35) * 5; }

    /** How far along a bird is after some seconds in the air, and how high. */
    private static double gone(double s) { return s <= 0 ? 0 : 9.6 * (s - 2.4 * (1 - Math.exp(-s / 2.4))); }
    private static double risen(double s, double top) { return s <= 0 ? 0 : top * (1 - Math.exp(-s / 19)) * Mth.clamp(s / 1.6, 0.25, 1); }

    /** Where a bird is, from the middle of the roost, some seconds after it left the place it stood on. */
    public Vec3 leaving(int bird, Vec3 stands, double s) {
        int skein = bird / SKEIN, rank = bird % SKEIN;
        double way = away + (unit(skein, 40) - 0.5) * 0.9, cos = Math.cos(way), sin = Math.sin(way);
        double top = 34 + unit(skein, 41) * 40;
        // Each finds its place in the line, behind and to one side of the first, over the first half minute.
        double join = Mth.smoothstep(Mth.clamp((s - 5) / 26, 0, 1)), side = rank % 2 == 0 ? 1 : -1, arm = (rank + 1) / 2;
        double back = -arm * (1.9 + unit(bird, 42) * 0.8), out = side * arm * (1.3 + unit(skein, 43)) * (unit(skein, 44) < 0.4 && side < 0 ? 0.25 : 1);
        double timed = s + (leaves(bird, stands) - 6 - unit(skein, 30) * 5) * join;
        double swing = Math.sin(s * (0.22 + unit(skein, 45) * 0.12) + unit(skein, 46) * 6) * (6 + unit(skein, 47) * 12) * (1 - Math.exp(-s / 6)) * (1 - 0.6 * join);
        double own = Math.sin(s * 0.8 + unit(bird, 48) * 6.3) * 0.9 * (1 - Math.exp(-s / 3));
        double along = gone(timed) + back * join + own * 0.5, across = swing + own + out * join;
        Vec3 start = stands.lerp(new Vec3((unit(skein, 49) - 0.5) * 30, 0, (unit(skein, 50) - 0.5) * 30), join);
        double high = risen(s, top) + (unit(bird, 51) - 0.5) * 7 * Mth.clamp(s / 8, 0, 1) * (1 - 0.75 * join) + own * 0.4;
        return new Vec3(start.x + along * cos - across * sin, Math.max(high, 0) + stands.y, start.z + along * sin + across * cos);
    }

    /** Where a bird is some seconds before it sets down: a long glide, steeper and slower at the end. */
    public Vec3 arriving(int bird, Vec3 stands, double s) {
        double way = from + (unit(bird / 5, 52) - 0.5) * 0.7, far = 8.5 * s * s / (s + 1.6);
        double curl = Math.sin(s * 0.16 + unit(bird / 5, 53) * 6) * s * 0.9 - Math.sin(unit(bird / 5, 53) * 6) * s * 0.9 * Math.exp(-s);
        return stands.add(Math.cos(way) * far - Math.sin(way) * curl, 0.34 * far + 0.5 * Math.min(s, 2), Math.sin(way) * far + Math.cos(way) * curl);
    }

    /** The middle of the leaving flock, kept close enough to the roost that it is still looked at from there. */
    Vec3 middle(double s) {
        double far = Math.min(58, gone(s - 7)), high = Math.min(30, risen(s - 4, 48));
        return new Vec3(Math.cos(away) * far, Math.max(0, high), Math.sin(away) * far);
    }
}
