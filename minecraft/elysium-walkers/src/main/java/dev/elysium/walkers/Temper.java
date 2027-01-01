package dev.elysium.walkers;

import java.util.Random;
import java.util.UUID;
import net.minecraft.util.Mth;

/**
 * What a walker is like. Its name seeds a few leanings, and its build shapes them: long legs are slow and grave, short ones quick.
 * They colour how it walks, and what it does with itself when nobody tells it to do anything. The heavier it is, the stiller it stands.
 */
final class Temper {
    /** -Delysium_walkers.temper=N gives walkers the tempers N, N + 1 and so on, for the trials; off: none. */
    private static final String FIXED = System.getProperty("elysium_walkers.temper");
    private static int given;
    enum Act { LOOK, SNIFF, STRETCH, SHAKE, ROCK, PAW }

    /** All 0 to 1. */
    final double lively, curious, proud, loose;
    /** In walking: how high it lifts its feet, how it rolls over them and drops onto them, how it carries its nose and its hull, and its rhythm. */
    final double step, roll, drop, nose, carriage, rhythm;
    private final Random chance;
    private final double slow;
    private final boolean none;
    private Act act;
    private double wait, time, lasts, side, big, still, show, breath;
    private int paw = -1;
    /** What it adds to the hull's pose now: up in blocks, nose down, to its left and turned to its left in radians. */
    double up, pitch, tilt, look;

    Temper(UUID name, double size, int legs) {
        none = "off".equals(FIXED);
        chance = new Random(FIXED == null || none ? name.getMostSignificantBits() ^ name.getLeastSignificantBits() : (Long.parseLong(FIXED) + given++) * 7919 + 17);
        chance.nextInt();
        slow = Math.sqrt(size / 4);
        // Small ones are quicker by nature.
        lively = Mth.clamp(0.15 + 0.7 * chance.nextDouble() + 0.15 / slow, 0, 1);
        curious = chance.nextDouble(); proud = chance.nextDouble(); loose = chance.nextDouble();
        step = none ? 1 : 0.8 + 0.7 * proud + 0.2 * lively - 0.15 * loose;
        roll = none ? 1 : 0.5 + 1.5 * loose;
        drop = none ? 1 : 0.7 + 0.5 * loose + 0.4 * (1 - proud);
        nose = none ? 0 : 0.045 * (1 - 2 * proud) + 0.02 * (curious - 0.5);
        carriage = none ? 0 : legs > 2 ? -0.05 + 0.07 * proud : 0.02 * proud; // on two bent knees it would topple over its toes
        rhythm = none ? 1 : 1.05 - 0.09 * lively;
        wait = pause();
        breath = 6 * chance.nextDouble();
        canPaw = legs >= 4; steady = legs == 1 ? 0.3 : legs == 2 ? 0.8 : 1;
    }
    private final boolean canPaw;
    private final double steady;

    private double pause() { return (1 + 8 * (1 - lively) * chance.nextDouble() + 2.5 * chance.nextDouble()) * slow; }

    /** A little off the spot, as a foot on a live leg always is. */
    double stray(double size) { return none ? 0 : chance.nextGaussian() * 0.012 * size * (0.5 + loose); }

    /** A leg it wants to paw the ground with, once, or -1. */
    int paws() { int p = paw; paw = -1; return p; }

    /**
     * @param idle nobody asks anything of it and it stands on its feet
     * @param mass in masses of one default block
     * @param slope how far the ground has it leaning, in radians
     * @param watched which way the nearest player is, to its left of straight ahead in radians, or NaN
     * @param aboard somebody rides on it: it holds still for them, and only breathes
     */
    void live(double dt, boolean idle, double size, double mass, double slope, double watched, boolean aboard) {
        if (none) return;
        // A house on legs must be fit to live on.
        double calm = Mth.clamp(1.2 - mass / 300, 0, 1) * Mth.clamp(1.6 - size / 12, 0.15, 1);
        calm *= Mth.clamp(1.3 - 5 * slope, 0.15, 1); // careful where it leans already
        if (aboard) calm *= 0.4;
        still = idle && !aboard ? still + dt : 0;
        show = Mth.clamp(show + (idle ? dt / 0.8 : -dt / 0.15), 0, 1); // any order comes first
        if (!idle || aboard) { act = null; wait = Math.max(wait, 1.5 * slow); }
        breath += dt * (1.1 + 0.7 * lively) / slow;
        double u = 0.017 * size * Math.sin(breath), p = 0.006 * Math.sin(breath - 0.9), t = 0, l = 0;
        if (idle && act == null && still > 1 && (wait -= dt) <= 0) begin(watched);
        if (act != null) {
            time += dt;
            double x = time / lasts, held = Mth.clamp(Math.min(x, 1 - x) * lasts / (Math.min(0.9 * slow, 0.45 * lasts)), 0, 1), on = held * held * (3 - 2 * held);
            switch (act) {
                case LOOK -> { l = side * on; t = -0.12 * side * on; }
                case SNIFF -> { p += big * on * (0.17 + 0.045 * Math.sin(time * 9 / slow)); u -= 0.05 * size * on * big; }
                case STRETCH -> { double back = Math.sin(Math.PI * 2 * x); p -= 0.15 * big * back * on; u += 0.05 * size * big * (x < 0.5 ? -on : on * 0.8); }
                case SHAKE -> { t = 0.11 * big * Math.sin(time * 15 / slow) * (1 - x) * on; l = 0.05 * big * Math.sin(time * 15 / slow + 1) * (1 - x); }
                case ROCK -> t = 0.1 * big * Math.sin(Math.PI * 2 * x * 2) * on;
                case PAW -> p += 0.05 * on;
            }
            if (x >= 1) { act = null; wait = pause(); }
        }
        double k = calm * show, quick = Math.min(1, 10 * dt);
        if (steady < 1) u = Math.max(u, -0.011 * size);
        up += (u * k - up) * quick; pitch += (p * k - pitch) * quick; tilt += (t * k - tilt) * quick; look += (l * k - look) * quick;
    }

    private void begin(double watched) {
        double[] odds = {0.6 + 1.6 * curious, 0.3 + curious, 0.3 + 0.9 * (1 - lively) + 0.3 * proud, 0.15 + 0.8 * lively, 0.4 + 0.6 * loose, canPaw ? 0.2 + 0.9 * lively * proud : 0};
        double all = 0, at;
        for (double o : odds) all += o;
        at = chance.nextDouble() * all;
        int i = 0;
        while (i < odds.length - 1 && (at -= odds[i]) > 0) i++;
        act = Act.values()[i];
        time = 0;
        big = (0.7 + 0.6 * chance.nextDouble()) * steady;
        lasts = slow * big / steady * switch (act) { case LOOK -> 2.2 + 2 * curious; case SNIFF -> 2.4; case STRETCH -> 3.4; case SHAKE -> 1.1; case ROCK -> 3; case PAW -> 1.2; };
        // The curious ones look at whoever is there.
        side = !Double.isNaN(watched) && chance.nextDouble() < 0.3 + 0.6 * curious ? Mth.clamp(watched, -0.5, 0.5) : (chance.nextBoolean() ? 1 : -1) * (0.18 + 0.3 * chance.nextDouble());
        if (act == Act.PAW) paw = chance.nextInt(2);
    }

    boolean busy() { return act != null; }

    @Override public String toString() { return String.format("lively %.1f curious %.1f proud %.1f loose %.1f %s", lively, curious, proud, loose, act == null ? "-" : act); }
}
