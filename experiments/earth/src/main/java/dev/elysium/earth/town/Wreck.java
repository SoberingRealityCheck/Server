package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A tower that has failed, in one of a few ways. Most still stand somehow: against a neighbour, sunk askew into soft
 * ground, broken partway up with the top tilted or folded over, or slumped to one corner above a mound. Very few have gone
 * right over, and those lie on whatever they hit. What moved is the tower itself, turned as a whole or in lengths: a block
 * of it is looked up in the upright building (see {@link Ruins}), so its floors, walls and rooms come along.
 */
final class Wreck {
    enum How { LEANS, SUNK, SNAPPED, FOLDED, SLUMPED, FELL }
    /** How far rubble spreads beside what came down. */
    static final double SPILL = 8;

    final Building tower;
    final How how;
    /** Storeys still in place under the break: 0 where all of it moved. */
    final int stump;
    final Length[] lengths;
    /** The tower as it was, without the break. Set by {@link Towns}. */
    Building upright;
    private SoftReference<ConcurrentHashMap<Long, BlockState[]>> cubes = new SoftReference<>(null);

    private Wreck(Building tower, How how, int stump, List<Length> lengths) { this.tower = tower; this.how = how; this.stump = stump; this.lengths = lengths.toArray(Length[]::new); }

    /** Whether a building is this tower, as another map tile has drawn it. */
    boolean is(Building b) { return b.whole == b && Math.abs(b.height - tower.height) < 0.2 && Math.abs(b.cx - tower.cx) < 3 && Math.abs(b.cz - tower.cz) < 3; }

    /** What it came down through is gone from there up; a tower that only leans dents what it touches. */
    boolean swept() { return how == How.FELL || how == How.FOLDED; }

    /** A tower's surroundings: how high the tall building at a place stands, 0 for none. */
    interface Around { double height(double x, double z); }

    /** A rigid length of the tower, turned about a line across it. Coordinates in the upright tower: F towards the fall, S across, H up. */
    final class Length {
        /** Where the hinge is, and the rows that turn a place in the world into F, S and H. */
        final double hx, hy, hz, from, to;
        private final double fx, fy, fz, sx, sy, sz, ux, uy, uz, f0, s0;
        final double front, side, ax, az;
        /** Where its far end came to lie, on the lower side. */
        final double endX, endY, endZ;

        /** {@code tilt} is 0 for upright and 90 degrees for flat; {@code yaw} and {@code roll} are how it twisted on the way. */
        Length(double ax, double az, double front, double side, double hx, double hy, double hz, double from, double to, double tilt, double yaw, double roll) {
            this.ax = ax; this.az = az; this.front = front; this.side = side; this.hx = hx; this.hy = hy; this.hz = hz; this.from = from; this.to = to;
            double dx = ax * Math.cos(yaw) - az * Math.sin(yaw), dz = az * Math.cos(yaw) + ax * Math.sin(yaw), c = Math.cos(tilt), s = Math.sin(tilt), cr = Math.cos(roll), sr = Math.sin(roll);
            fx = cr * c * dx + sr * dz; fy = -cr * s; fz = cr * c * dz - sr * dx; f0 = cr * front;
            sx = sr * c * dx - cr * dz; sy = -sr * s; sz = sr * c * dz + cr * dx; s0 = sr * front;
            ux = s * dx; uy = c; uz = s * dz;
            double l = to - from;
            endX = hx + dx * s * l; endZ = hz + dz * s * l; endY = hy + c * l;
        }

        double f(double x, double y, double z) { return f0 + fx * (x - hx) + fy * (y - hy) + fz * (z - hz); }
        double s(double x, double y, double z) { return s0 + sx * (x - hx) + sy * (y - hy) + sz * (z - hz); }
        double h(double x, double y, double z) { return from + ux * (x - hx) + uy * (y - hy) + uz * (z - hz); }

        /** Lowest and highest metre of a column inside this length, made wider by some metres; null where it passes by. */
        double[] span(double x, double z, double wider) {
            double[] t = {-1e9, 1e9};
            return cut(t, f(x, hy, z), fy, -front - wider, front + wider) && cut(t, s(x, hy, z), sy, -side - wider, side + wider) && cut(t, h(x, hy, z), uy, from - wider, to + wider)
                    ? new double[]{hy + t[0], hy + t[1]} : null;
        }

        private static boolean cut(double[] t, double at, double per, double low, double high) {
            if (Math.abs(per) < 1e-9) return at >= low && at <= high;
            double a = (low - at) / per, b = (high - at) / per;
            t[0] = Math.max(t[0], Math.min(a, b)); t[1] = Math.min(t[1], Math.max(a, b));
            return t[0] < t[1];
        }

        /** Farthest it reaches from the hinge, for a quick look. */
        double reach() { return Math.hypot(to - from, 2 * Math.max(front, side)) + SPILL; }
    }

    boolean near(double x, double z, double within) {
        for (Length l : lengths) if (Math.abs(l.hx - x) < l.reach() + within && Math.abs(l.hz - z) < l.reach() + within) return true;
        return false;
    }

    /** How the tower has failed, or null: then it stands as well as its age lets it. */
    static Wreck of(Building b, double toll, Towns.Land land, Around around) {
        if (b.state != Building.State.FRAME || b.height < 45 || b.height > 260 || b.wide < 13 || b.long_ > 75 || b.area < 0.6 * b.wide * b.long_) return null;
        // Tall and slender ones, gutted ones, and those in a hard climate go first.
        double risk = (0.5 + Math.min(1.5, (b.height - 45) / 80)) * Math.clamp(b.height / (3 * b.wide), 0.6, 1.6) * (0.7 + 0.6 * b.inside) * (1 + 2 * toll), r = b.roll(45) / risk;
        boolean slender = b.height > 2.2 * b.wide && b.height > 1.35 * b.long_;
        if (slender && (r -= 0.0022) < 0) return fell(b, land, around);
        if (slender && (r -= 0.0020) < 0) return folded(b, land);
        if ((r -= 0.0060) < 0) return snapped(b);
        if ((r -= 0.0045) < 0) return new Wreck(b, How.SLUMPED, 0, List.of());
        if ((r -= 0.0130) < 0) { Wreck w = b.height > 1.7 * b.wide ? leans(b, around) : null; if (w != null) return w; }
        return (r -= 0.0110) < 0 && soft(b, land) ? sunk(b) : null;
    }

    private static double[] way(int quarter, Building b) {
        double x = quarter % 2 == 0 ? b.cos : -b.sin, z = quarter % 2 == 0 ? b.sin : b.cos;
        return quarter > 1 ? new double[]{-x, -z} : new double[]{x, z};
    }
    /** Over one of its broad faces, as towers go. */
    private static int over(Building b) { return (b.alongU <= b.alongV ? 0 : 1) + (b.roll(47) < 0.5 ? 0 : 2); }
    private static double front(int quarter, Building b) { return (quarter % 2 == 0 ? b.alongU : b.alongV) / 2; }
    private static double side(int quarter, Building b) { return (quarter % 2 == 0 ? b.alongV : b.alongU) / 2; }

    private Length length(int quarter, double hx, double hy, double hz, double from, double to, double tilt, double yaw, double roll) {
        double[] a = way(quarter, tower);
        return new Length(a[0], a[1], front(quarter, tower), side(quarter, tower), hx, hy, hz, from, to, tilt, yaw, roll);
    }

    private static Wreck one(Building b, How how, int stump, int quarter, double low, double tilt, double yaw, double roll) {
        double[] a = way(quarter, b);
        double f = front(quarter, b), h = stump * b.storey;
        Wreck shape = new Wreck(b, how, stump, List.of());
        return new Wreck(shape, List.of(shape.length(quarter, b.cx + a[0] * f, b.base + h - low, b.cz + a[1] * f, h, b.height + 2, tilt, yaw, roll)));
    }
    private Wreck(Wreck shape, List<Length> lengths) { this(shape.tower, shape.how, shape.stump, lengths); }

    /** Against the first tall neighbour near enough to hold it. */
    private static Wreck leans(Building b, Around around) {
        int first = (int) (4 * b.roll(47));
        for (int n = 0; n < 4; n++) {
            int quarter = (first + n) % 4;
            double[] a = way(quarter, b);
            double f = front(quarter, b);
            for (int gap = 4; gap <= 32; gap++) {
                double tall = around.height(b.cx + a[0] * (f + gap), b.cz + a[1] * (f + gap));
                if (tall == 0) continue;
                // A little more than touching: both have given way, and the neighbour has lost its top floors.
                double tilt = Math.atan2(gap, Math.min(0.78 * tall, 0.9 * b.height)) + 0.02;
                if (tall < 0.3 * b.height || tilt < 0.07 || tilt > 0.3) break;
                return one(b, How.LEANS, 0, quarter, 1.4 * f * Math.sin(tilt), tilt, 0.06 * (b.roll(171) - 0.5), 0);
            }
        }
        return null;
    }

    /** Under water, at the water's edge, or on ground that thaws. */
    private static boolean soft(Building b, Towns.Land land) {
        if (b.tide != Integer.MIN_VALUE && b.tide >= b.base || b.decay.cold() > 0.45) return true;
        for (int n = 0; n < 8; n++) if (land.wet(b.cx + 90 * Math.cos(n * Math.PI / 4), b.cz + 90 * Math.sin(n * Math.PI / 4))) return true;
        return false;
    }

    private static Wreck sunk(Building b) {
        int quarter = (int) (4 * b.roll(47));
        double tilt = 0.05 + 0.12 * b.roll(48) * Math.min(1, 40 / b.long_);
        return one(b, How.SUNK, 0, quarter, 2 * front(quarter, b) * Math.sin(tilt) + 1 + 7 * b.roll(49), tilt, 0, 0.08 * (b.roll(171) - 0.5));
    }

    /** The top sits askew on the break, or hangs off its edge where it is short. */
    private static Wreck snapped(Building b) {
        int quarter = (int) (4 * b.roll(47)), stump = (int) (b.storeys * (0.4 + 0.42 * b.roll(46)));
        double left = b.height - stump * b.storey;
        boolean hangs = left < 0.35 * b.height && b.roll(48) < 0.5;
        return one(b, How.SNAPPED, stump, quarter, hangs ? 0 : 2 + 3 * b.roll(50), hangs ? 1.75 + 0.7 * b.roll(49) : 0.14 + 0.36 * b.roll(49), 0.3 * (b.roll(171) - 0.5), 0.16 * (b.roll(172) - 0.5));
    }

    /** Broken low down and folded over, so that its head rests on the ground beside it. */
    private static Wreck folded(Building b, Towns.Land land) {
        int quarter = over(b), stump = (int) (b.storeys * (0.24 + 0.2 * b.roll(46)));
        double[] a = way(quarter, b);
        double h = stump * b.storey, l = b.height - h, f = front(quarter, b), out = Math.sqrt(Math.max(0, l * l - h * h)), ground = land.ground(1, b.cx + a[0] * (f + out), b.cz + a[1] * (f + out));
        double drop = Math.clamp((b.base + h - ground - 2) / l, 0.05, 0.92);
        return one(b, How.FOLDED, stump, quarter, 0, Math.acos(-drop), 0.2 * (b.roll(171) - 0.5), 0.2 * (b.roll(172) - 0.5));
    }

    /** Right over, from low down. It lies on its stump and on what it struck, broken where that is. */
    private static Wreck fell(Building b, Towns.Land land, Around around) {
        int first = over(b), stump = 2 + (int) (b.storeys * (0.08 + 0.16 * b.roll(46)));
        for (int n = 0; n < 4; n++) {
            int quarter = (first + (n < 2 ? 2 * n : 2 * n - 3)) % 4;
            double[] a = way(quarter, b);
            double f = front(quarter, b), s = side(quarter, b), h = stump * b.storey, end = b.height + 1;
            if (2 * s > 0.85 * (end - h)) continue;
            Wreck shape = new Wreck(b, How.FELL, stump, List.of());
            List<Length> lengths = new ArrayList<>();
            double x = b.cx + a[0] * f, y = b.base + h, z = b.cz + a[1] * f;
            while (h < end - 4 && lengths.size() < 3) {
                double left = end - h, best = -1e9, at = left;
                if (lengths.isEmpty()) {
                    // The highest thing in its way, seen from the break, holds it up and breaks its back.
                    boolean held = false;
                    for (double d = 16; d < left; d += 3) for (int k = -1; k <= 1; k++) {
                        double px = x + a[0] * d - a[1] * k * 0.7 * s, pz = z + a[1] * d + a[0] * k * 0.7 * s, tall = around.height(px, pz), up = Math.atan2(land.ground(1, px, pz) + 0.7 * tall - y, d);
                        if (up > best + 0.01) { best = up; at = d / Math.cos(up); held = tall > 0; }
                    }
                    // On open ground it breaks somewhere all the same.
                    if (!held || at > 0.75 * left) { at = left * (0.45 + 0.25 * b.roll(160)); if (!held) best = down(land, x + a[0] * at, y, z + a[1] * at, at); }
                    // One held up level would look like a low hall: it goes another way.
                    if (best > 0.35 || best < -1.1 || best > -0.22 && best < 0.13) break;
                } else best = down(land, x + a[0] * left, y, z + a[1] * left, left);
                if (left - at < 9) at = left;
                int m = lengths.size();
                Length l = shape.length(quarter, x, y, z, h, h + at, Math.PI / 2 - best, 0.22 * (b.roll(170 + m) - 0.5), (b.roll(49) < 0.5 ? -1 : 1) * (0.1 + 0.25 * b.roll(180 + m)));
                lengths.add(l);
                x = l.endX; y = l.endY; z = l.endZ; h += at;
            }
            if (!lengths.isEmpty()) return new Wreck(shape, lengths);
        }
        return folded(b, land);
    }

    /** The slope on which a length comes down to the ground from its near end, through anything in between. */
    private static double down(Towns.Land land, double x, double y, double z, double length) { return -Math.asin(Math.clamp((y - land.ground(1, x, z)) / length, -0.2, 0.85)); }

    /** How much is left of a length there, from its lower side up in metres: it has crumbled towards the far end. */
    double left(double f, double s, double h, Length l, Noise noise) {
        double whole = 2 * l.front;
        if (!swept()) return whole + 4;
        double far = (h - stump * tower.storey) / (tower.height - stump * tower.storey);
        return (0.85 * whole + 3) * Math.clamp(1.3 - 1.15 * far * far + 0.5 * noise.at(h, s + (tower.key & 1023), 14, 204), 0.12, 1.3);
    }

    /** Blocks of the upright tower by cubes from its ground floor up, drawn when first asked for. */
    BlockState block(double f, double s, double h, Length l, int wide, java.util.function.BiConsumer<int[], BlockState[]> draw) {
        int x = (int) Math.floor(tower.cx + l.ax * f - l.az * s), z = (int) Math.floor(tower.cz + l.az * f + l.ax * s), y = (int) Math.floor(h);
        if (y < 0 || y > tower.height + 8) return null;
        ConcurrentHashMap<Long, BlockState[]> all = cubes.get();
        if (all == null) cubes = new SoftReference<>(all = new ConcurrentHashMap<>());
        int cx = x >> 4, cy = y >> 4, cz = z >> 4;
        long key = ((long) wide << 60) ^ (cx & 0xFFFFFFL) << 32 ^ (cz & 0xFFFFFFL) << 8 ^ cy;
        BlockState[] cube = all.get(key);
        if (cube == null) {
            cube = new BlockState[4096];
            draw.accept(new int[]{cx, cy, cz}, cube);
            all.put(key, cube);
        }
        return cube[((y & 15) << 4 | z & 15) << 4 | x & 15];
    }
}
