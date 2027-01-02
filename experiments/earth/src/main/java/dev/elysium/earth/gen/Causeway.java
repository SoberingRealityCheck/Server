package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Slim;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One pier of a viaduct in the sea and what is left of the spans to the next: two legs under two storeys of pointed ribs, the
 * road on the upper long fallen but for a stretch here and there. The old world lifted its highways as the sea came over the
 * coast, and then the sea kept the piers.
 */
final class Causeway {
    final double x, z, toX, toZ;
    final int base, low, high;
    private final boolean goes;
    private final double water, run, dx, dz, px, pz, cut;
    private final Noise noise;
    private final Decay decay;
    private final Overgrown wild;
    private final long key;
    /** How much of it still stands, 0..1 of its height. */
    private final double left;

    /**
     * @param next where the next pier stands, or null at an end
     * @param ruin how hard the ages were on this stretch, 0..1
     */
    Causeway(OldRoads.Post at, OldRoads.Post next, int base, double water, double ruin, Noise noise, Decay decay) {
        x = at.x(); z = at.z(); goes = next != null; this.base = base; this.water = water; this.noise = noise; this.decay = decay;
        toX = goes ? next.x() : x + 30 * at.dx(); toZ = goes ? next.z() : z + 30 * at.dz();
        run = Math.hypot(toX - x, toZ - z); dx = (toX - x) / run; dz = (toZ - z) / run;
        // The pier itself stands across the road, whichever way the span leaves it.
        px = at.dx(); pz = at.dz();
        key = (long) Math.floor(x) * 31 + (long) Math.floor(z);
        // The same all along a viaduct, and it climbs and sinks over some hundreds of blocks.
        double climb = noise.even(x, z, 1500, 701);
        low = (int) Math.round(water + 13 + 5 * climb); high = (int) Math.round(water + 32 + 12 * climb);
        double r = 0.55 * ruin + 0.45 * roll(1);
        left = r < 0.56 ? 1 : r < 0.84 ? 0.45 + 0.5 * roll(2) : 0.06 + 0.3 * roll(3);
        cut = 1 - ruin;
        double lush = Math.clamp(0.55 * decay.green() + 0.3 * decay.moss() + 0.25 * decay.climbers() - 0.6 * decay.dust() + 0.68 + 0.3 * (roll(4) - 0.5), 0, 1);
        wild = new Overgrown(noise, decay, lush, water, 6.3 * noise.hash(at.line(), 1, 702), key);
    }

    private double roll(int n) { return noise.hash(key, n, 700); }
    static final int REACH = 48;
    int top() { return high + 8; }

    /** How far a storey still reaches out towards the next pier, of half a span; over 1, all the way. */
    private double reach(int storey) {
        double all = storey == 0 ? 0.42 + 0.3 * cut : 0.12 + 0.3 * cut;
        return noise.hash(key, storey, 703) < all ? 1.1 : 0.12 + 0.55 * noise.hash(key, 10 + storey, 703);
    }

    private BlockState stone(double bx, double y, double bz) {
        BlockState old = wild.weathered(bx, y, bz);
        if (old != null) return old;
        double q = noise.hash((long) Math.floor(bx * 3 + y * 17), (long) Math.floor(bz), 704);
        return noise.even(bx + bz, y, 6, 705) < 0.3 ? Blocks.ANDESITE.defaultBlockState() : q < 0.5 ? LIGHT : q < 0.75 ? Blocks.DIORITE.defaultBlockState() : SMOOTH;
    }
    private static final BlockState LIGHT = Ruin.named("light_gray_concrete"), SMOOTH = Blocks.SMOOTH_STONE.defaultBlockState(), ROAD = Ruin.named("gray_concrete");
    private static final double LEG = 4.1;

    interface Ground { double at(double x, double z); }

    Masonry build(Ground ground, boolean near) {
        Masonry pile = new Masonry(base);
        int top = (int) Math.round(base + left * (high - base));
        pier(pile, ground, x, z, top);
        if (goes) spans(pile, top);
        wild.green(pile, (int) Math.round(water), near, (bx, bz) -> Math.abs((bx + 0.5 - x) * px + (bz + 0.5 - z) * pz) > 3, p -> true);
        return pile;
    }

    /** Two legs, slimmer as they rise and wide again under each storey, joined across by pointed arches. */
    private void pier(Masonry pile, Ground ground, double cx, double cz, int top) {
        int r = 9;
        for (int bz = (int) Math.floor(cz) - r; bz <= cz + r; bz++) for (int bx = (int) Math.floor(cx) - r; bx <= cx + r; bx++) {
            double ox = bx + 0.5 - cx, oz = bz + 0.5 - cz, s = ox * px + oz * pz, w = oz * px - ox * pz;
            int g = (int) Math.round(ground.at(bx, bz));
            double ragged = left < 1 ? 5 * noise.at(bx, bz, 3, 706) : 0;
            for (int y = g - 2; y <= top + (left < 1 ? 3 : 0); y++) {
                if (y > top + ragged) break;
                double up = Math.clamp((y - base) / (double) (high - base), 0, 1), wide = 2.3 - 0.75 * up;
                for (int storey : new int[]{low, high}) { double below = storey - y; if (below >= -1 && below < 5) wide += 0.9 * Math.pow(1 - Math.max(0, below) / 5, 2); }
                if (y < water + 1) wide += 0.9;
                double one = Math.pow(Math.abs(s) / wide, 2.6) + Math.pow(Math.abs(Math.abs(w) - LEG) / (wide * 0.92), 2.6);
                boolean in = one < 1;
                // A pointed arch between the legs, right under each storey.
                if (!in && Math.abs(w) < LEG && Math.abs(s) < 1.5) for (int storey : new int[]{low, high}) {
                    double rise = storey - 1.5 - 5.5 * Math.pow(Math.abs(w) / LEG, 1.7);
                    if (y <= storey && y > rise) in = true;
                }
                if (in) pile.put(bx, y, bz, stone(bx, y, bz));
            }
        }
    }

    /** The ribs to the next pier on both storeys, and road on the upper, each broken off where it was weakest. */
    private void spans(Masonry pile, int top) {
        double nx = -dz, nz = dx;
        for (int storey = 0; storey < 2; storey++) {
            int at = storey == 0 ? low : high;
            if (at > top + 1) continue;
            double here = reach(storey), half = run / 2;
            boolean whole = here > 1;
            // Only what this pier carries; a span that lasted is whole and rests on both.
            double end = whole ? run : here * half;
            for (double s = 0; s <= end + 1; s += 0.45) for (double w = -5.4; w <= 5.4; w += 0.45) {
                int bx = (int) Math.floor(x + s * dx + w * nx), bz = (int) Math.floor(z + s * dz + w * nz);
                if (!whole && s > end - 2.5 * (1 + noise.at(bx, bz, 2.5, 707 + storey))) continue;
                double off = Math.abs(2 * Math.min(s, run) / run - 1), rib = Math.abs(Math.abs(w) - LEG);
                double under = at - 1.6 - (storey == 0 ? 7 : 9) * Math.pow(off, 2.4);
                if (rib < 1.0) for (int y = (int) Math.ceil(under); y <= at; y++) {
                    // Openings in the spandrel, pointed like the rest.
                    double cell = Math.abs((s / 4.2) % 1 - 0.5), hollow = at - 1.8 - 3 * cell;
                    if (y > under + 1.7 && y < hollow && cell < 0.33) continue;
                    if (pile.get(bx, y, bz) == null) pile.put(bx, y, bz, stone(bx, y, bz));
                }
                if (storey == 0) { if (Math.abs(w) < LEG && Math.abs((s / 7.5) % 1 - 0.5) < 0.1 && pile.get(bx, at, bz) == null) pile.put(bx, at, bz, stone(bx, at, bz)); continue; }
                // Holes have come through the road, more towards its middle.
                if (rib >= 1.0 && noise.even(bx, bz, 5, 709) < 0.16 + 0.35 * (1 - cut)) continue;
                if (pile.get(bx, at, bz) == null) pile.put(bx, at, bz, Math.abs(w) < LEG && noise.even(bx, bz, 4, 710) < 0.6 ? ROAD : stone(bx, at, bz));
                if (Math.abs(w) > 4.9 && noise.even(s, key % 1000, 4, 711) < 0.55) pile.put(bx, at + 1, bz, stone(bx, at + 1, bz));
            }
        }
    }

    Masonry made(Ground ground, boolean near) {
        Masonry pile = build(ground, near);
        pile.sweep((bx, bz) -> (int) Math.round(ground.at(bx, bz)));
        Overgrown.flood(pile, (int) Math.round(water));
        return pile.sorted();
    }

    /** Its legs, for where blocks are too coarse. */
    void slim(int sunk, Slim.Out out) {
        double tall = left * (high - base);
        for (int side = -1; side <= 1; side += 2) out.add(Slim.post((int) Math.round(x - side * LEG * pz), base - sunk, (int) Math.round(z + side * LEG * px), 4, tall + sunk, Blocks.ANDESITE.defaultBlockState()));
    }

    String plan() { return String.format(java.util.Locale.ROOT, "pier %.0f %.0f, road at %d and %d, left %.2f", x, z, low, high, left); }
}
