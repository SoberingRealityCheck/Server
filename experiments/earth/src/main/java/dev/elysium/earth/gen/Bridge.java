package dev.elysium.earth.gen;

import static dev.elysium.earth.gen.Masonry.AIR;

import dev.elysium.earth.town.Decay;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.world.level.block.state.BlockState;

/** A stone bridge that carries a lane over water or a gully: round arches on piers, a back that rises a little, worn parapets. */
final class Bridge extends Ruin {
    private final double ax, az, bx, bz, from, to, run, rise;
    private final int spans;

    /** From one end to the other, with the lane's height at each. */
    Bridge(double ax, double az, double from, double bx, double bz, double to, long seed, double gloom, boolean lived, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super((int) Math.floor((ax + bx) / 2), (int) Math.floor((az + bz) / 2), (int) Math.ceil(Math.hypot(bx - ax, bz - az) / 2) + 6, seed, gloom, lived, noise, decay, land);
        this.ax = ax; this.az = az; this.bx = bx; this.bz = bz; this.from = from; this.to = to;
        run = Math.hypot(bx - ax, bz - az);
        spans = Math.max(1, (int) Math.round(run / 13));
        rise = Math.min(3, run / 12);
    }

    @Override double ground(int px, int pz, double natural) { return natural; }
    @Override BlockState cover(int px, int pz) { return null; }
    @Override double trees(int px, int pz) { return over(px + 0.5, pz + 0.5) ? 0 : 1; }
    @Override boolean covers(int px, int pz) { return false; }
    @Override boolean claims(int px, int pz) { return false; }
    @Override int summit() { return (int) Math.max(from, to) + 8; }
    @Override String plan() { return "bridge at " + x + " " + (int) from + " " + z + " long " + (int) run + " arches " + spans; }
    @Override protected boolean black(int px, int y, int pz) { return gloom > 0.7 && noise.even(px, pz + y, 12, 751) > 1.6 - 0.85 * gloom; }

    private double along(double px, double pz) { return ((px - ax) * (bx - ax) + (pz - az) * (bz - az)) / run; }
    private double across(double px, double pz) { return (-(px - ax) * (bz - az) + (pz - az) * (bx - ax)) / run; }
    private boolean over(double px, double pz) { double u = along(px, pz); return u > -3 && u < run + 3 && Math.abs(across(px, pz)) < 6; }

    @Override int[] approach() { return new int[]{(int) Math.floor(ax), (int) Math.floor(az)}; }

    @Override protected Masonry build() {
        Masonry pile = new Masonry(base);
        for (int px = x - wide; px <= x + wide; px++) for (int pz = z - wide; pz <= z + wide; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = along(cx, cz), w = Math.abs(across(cx, cz));
            if (u < -1.5 || u > run + 1.5 || w > 4.2) continue;
            double t = Math.clamp(u / run, 0, 1), bay = t * spans, middle = Math.abs(bay - Math.floor(bay) - 0.5) * 2, half = run / spans / 2 - 1.2;
            int deck = (int) Math.round(from + (to - from) * t + rise * (1 - Math.pow(2 * t - 1, 2))), bed = (int) Math.floor(land.applyAsDouble(cx, cz)) - 9;
            double off = middle * run / spans / 2, arch = u < 0 || u > run ? -99 : deck - 2 - Math.max(1, Math.min(half, 7)) * (1 - Math.sqrt(Math.max(0, 1 - off * off / half / half)));
            boolean pier = off >= half || arch < -90;
            // A cutwater stands out from each pier.
            if (w > 3.2 && !(pier && w < 3.2 + 1 - Math.abs(off - run / spans / 2) * 0.5 && u > 1 && u < run - 1)) continue;
            // One edge has gone into the stream here and there, never the whole way across.
            double broken = noise.even(cx, cz, 7, 752) * (across(cx, cz) > 0 ? 1 : 0.55);
            int top = w > 2.3 && w <= 3.2 ? deck + 1 : w > 3.2 ? deck - 2 : deck;
            if (w > 1.4 && broken > 0.72) top = Math.min(top, deck - 1 - (int) (6 * (broken - 0.72)));
            else if (w > 2.3 && noise.hash(px, pz, 753) < 0.3) top = Math.min(top, deck);
            for (int y = bed; y <= top; y++) {
                if (!pier && y < arch) continue;
                pile.put(px, y, pz, y == deck && w < 2.3 ? paving(px, pz) : y == deck || !pier && y < arch + 1 && w > 2 ? trim(px, y, pz) : wall(px, y, pz, 10));
            }
            if (w < 2.3) for (int y = top + 1; y <= deck + 4; y++) if (y > deck) pile.put(px, y, pz, AIR);
        }
        return pile.finish((px, pz) -> (int) Math.floor(land.applyAsDouble(px + 0.5, pz + 0.5)));
    }
}
