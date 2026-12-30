package dev.elysium.radio;

import java.util.ArrayList;
import java.util.List;

/**
 * Who hears whom. No Minecraft types. An aerial reaches the horizon, 3.57 km times the square root of its height in metres
 * over the land around it, as real radio on these bands does; so a short mast on a mountain beats a tall one in a valley.
 */
public final class Signal {
    /** Blocks two walkie-talkies reach each other without a tower. */
    public static final int HANDHELD = 2000;
    /** No tower reaches farther, however high the mountain. */
    public static final int FARTHEST = 150_000;
    /** Segments the shortest working mast has, and blocks each segment of mast can carry a voice. */
    public static final int SHORTEST = 4, CARRIES = 4000;

    private Signal() {}

    public record Tower(double x, double z, int reach) {}

    /** @param mast segments of mast, @param over blocks its tip stands above the land around */
    public static int reach(int mast, double over) {
        if (mast < SHORTEST) return 0;
        double horizon = 3570 * Math.sqrt(Math.max(mast, over));
        return (int) Math.min(FARTHEST, Math.min(horizon, (double) mast * CARRIES));
    }

    /** Which chain of towers each tower belongs to. Two are linked where their horizons meet. */
    public static int[] chains(List<Tower> towers) {
        int[] chain = new int[towers.size()];
        java.util.Arrays.fill(chain, -1);
        List<Integer> open = new ArrayList<>();
        for (int first = 0, name = 0; first < chain.length; first++) {
            if (chain[first] >= 0) continue;
            chain[first] = name;
            open.add(first);
            while (!open.isEmpty()) {
                Tower a = towers.get(open.removeLast());
                for (int n = 0; n < chain.length; n++) {
                    Tower b = towers.get(n);
                    if (chain[n] < 0 && Math.hypot(a.x - b.x, a.z - b.z) <= (double) a.reach + b.reach) { chain[n] = name; open.add(n); }
                }
            }
            name++;
        }
        return chain;
    }

    /** How well a place is served by each chain, 0 (not at all) to 1 (at the mast). */
    public static double[] served(List<Tower> towers, int[] chain, double x, double z) {
        double[] best = new double[towers.size()];
        for (int n = 0; n < chain.length; n++) {
            Tower t = towers.get(n);
            best[chain[n]] = Math.max(best[chain[n]], 1 - Math.hypot(t.x - x, t.z - z) / t.reach);
        }
        return best;
    }

    /** How clearly one place hears another, 0 (not at all) to 1. */
    public static double between(double ax, double az, double[] a, double bx, double bz, double[] b) {
        double best = 1 - Math.hypot(ax - bx, az - bz) / HANDHELD;
        for (int n = 0; n < a.length; n++) best = Math.max(best, Math.min(a[n], b[n]));
        return Math.max(0, best);
    }

    /** Marks on the needle, 0 to 4. The last fifth of the way is where a voice breaks up. */
    public static int bars(double clear) { return clear <= 0 ? 0 : clear < 0.2 ? 1 : clear < 0.45 ? 2 : clear < 0.7 ? 3 : 4; }
}
