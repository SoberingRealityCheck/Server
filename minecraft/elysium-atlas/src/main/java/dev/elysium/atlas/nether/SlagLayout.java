package dev.elysium.atlas.nether;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The shape of one slag field, drawn from the world seed: which of three works it was, its heaps, benches,
 * slumps, pours, rail, ladle cars, stacks, vents and burnt-out hollows. No Minecraft types, so many seeds can be
 * drawn and compared outside the game. Columns are pure functions of this and their position.
 */
public final class SlagLayout {
    /** A tipping ridge, a cluster of conical bings, or a stepped casting pit. */
    public enum Plan { RIDGE, BINGS, PIT }
    public enum Fill { EMPTY, HOT, IRON, COPPER, GOLD }
    public enum Pose { UPRIGHT, TIPPED, SUNK }

    /** A column of the rail: bed height, whether the rail survives there, its bearing (true: runs along x) and trestle leg. */
    public record Rail(int x, int z, int y, boolean rail, boolean alongX, boolean leg) {}
    /** heading is the way a tipped pot's mouth faces: 0 +x, 1 +z, 2 -x, 3 -z. */
    public record Ladle(int x, int y, int z, int radius, Pose pose, int heading, Fill fill) {}
    public record Stack(int x, int base, int z, double radius, int height, double phase, boolean smoking, boolean lookout) {}
    /** A toppled stack lying along a bearing: a hollow tube to walk through, or over. */
    public record Fallen(double x, double z, double angle, int length, double radius, double phase) {}
    public record Vent(int x, int y, int z, int power) {}
    public record Hollow(int x, int y, int z, int radius, int depth) {}
    public record Slump(double x, double z, double dx, double dz, double length, double width) {}
    /** A casting yard: rows of moulds on flat ground, turned to lie along x or z. */
    public record Yard(int x, int y, int z, int halfX, int halfZ, int pitch) {}
    public record Point(int x, int y, int z) {}

    public static final int POUR_HOT = 1, POUR_COLD = 2;

    public final Plan plan;
    public final SlagFields.Field field;
    public final List<Rail> rails = new ArrayList<>();
    public final List<Ladle> ladles = new ArrayList<>();
    public final List<Stack> stacks = new ArrayList<>();
    public final List<Fallen> fallen = new ArrayList<>();
    public final List<Vent> vents = new ArrayList<>();
    public final List<Hollow> hollows = new ArrayList<>();
    public final List<Slump> slumps = new ArrayList<>();
    public final List<Point> spills = new ArrayList<>();
    public final Map<Long, Rail> railAt = new HashMap<>();
    public final Map<Long, Integer> pours = new HashMap<>();
    public Yard yard;
    /** What the works smelted, which colours its slag: 0 copper, 1 iron, 2 sulphurous ore. */
    public final int metal;
    /** The layer of the heap that never cooled. */
    public final int hotLayer;

    private final long salt;
    private final int[] benches;
    private final double[][] spine;
    private final double[][] cones;
    private final double[][] breaches;
    private final double slope, crest, pitR, rimR;

    public SlagLayout(long worldSeed, SlagFields.Field f) {
        this.field = f;
        this.salt = StarCaverns.mix(worldSeed ^ (f.x() * 0x9E3779B97F4A7C15L) ^ (f.z() * 0xC2B2AE3D27D4EB4FL));
        Random r = new Random(salt);
        plan = Plan.values()[r.nextInt(3)];
        metal = (int) ((salt >>> 20) % 3);
        hotLayer = (int) ((salt >>> 40) % 5);
        // bench heights: uneven risers from the toe up
        List<Integer> levels = new ArrayList<>();
        for (int y = 33; y < 110; y += 4 + r.nextInt(4)) levels.add(y);
        benches = levels.stream().mapToInt(Integer::intValue).toArray();

        double R = f.radius(), sea = f.sea(), ax = Math.cos(sea), az = Math.sin(sea);
        slope = 0.45 + 0.3 * r.nextDouble();
        crest = 66 + r.nextInt(13);
        pitR = R * (0.16 + 0.1 * r.nextDouble());
        rimR = R * (0.56 + 0.12 * r.nextDouble());

        // the ridge's spine runs from inland out toward the lava, kinked
        int n = 4 + r.nextInt(2);
        spine = new double[n][3];
        double bend = (r.nextDouble() - 0.5) * 0.9, reach = R * (0.45 + 0.15 * r.nextDouble());
        for (int i = 0; i < n; i++) {
            double t = i / (n - 1.0) * 2 - 1;                             // -1 inland .. 1 seaward
            double side = bend * R * 0.4 * (1 - t * t) + (r.nextDouble() - 0.5) * R * 0.2;
            spine[i][0] = f.x() + ax * t * reach - az * side;
            spine[i][1] = f.z() + az * t * reach + ax * side;
            spine[i][2] = crest - 5 * r.nextDouble();
        }
        int bings = 2 + r.nextInt(3);
        cones = new double[bings][4];
        double turn = r.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < bings; i++) {
            double a = turn + 2 * Math.PI * i / bings + (r.nextDouble() - 0.5), d = R * (0.22 + 0.25 * r.nextDouble());
            cones[i] = new double[]{f.x() + d * Math.cos(a), f.z() + d * Math.sin(a), 62 + r.nextInt(21), 0.55 + 0.35 * r.nextDouble()};
        }

        breaches = new double[1 + r.nextInt(3)][];
        double first = r.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < breaches.length; i++)
            breaches[i] = new double[]{first + 2 * Math.PI * i / breaches.length + (r.nextDouble() - 0.5), 0.14 + 0.2 * r.nextDouble()};

        slumps(r);
        pourStreams(r);
        rail(r);
        yard(r);
        ladles(r);
        stacks(r);
        hollows(r);
        vents(r);
    }

    // ----- ground -----

    /** The heap as tipped, before benching and slumping: a smooth surface. */
    public double smooth(double x, double z) {
        double wx = x + 13 * (noise(x / 41.0, z / 41.0, 1) - 0.5) + 5 * (noise(x / 12.0, z / 12.0, 2) - 0.5);
        double wz = z + 13 * (noise(x / 41.0, z / 41.0, 3) - 0.5) + 5 * (noise(x / 12.0, z / 12.0, 4) - 0.5);
        double toe = 36;
        switch (plan) {
            case RIDGE -> {
                double best = toe;
                for (int i = 0; i + 1 < spine.length; i++) {
                    double vx = spine[i + 1][0] - spine[i][0], vz = spine[i + 1][1] - spine[i][1];
                    double t = clamp(((wx - spine[i][0]) * vx + (wz - spine[i][1]) * vz) / (vx * vx + vz * vz));
                    double d = Math.hypot(wx - spine[i][0] - t * vx, wz - spine[i][1] - t * vz);
                    best = Math.max(best, spine[i][2] + (spine[i + 1][2] - spine[i][2]) * t - Math.max(0, d - 4) * slope);
                }
                return best;
            }
            case BINGS -> {
                double best = toe;
                for (double[] c : cones) best = Math.max(best, c[2] - Math.max(0, Math.hypot(wx - c[0], wz - c[1]) - 4) * c[3]);
                return best;
            }
            default -> {
                double d = Math.hypot(wx - field.x(), wz - field.z()), a = Math.atan2(wz - field.z(), wx - field.x());
                if (d < pitR) return toe;
                // the rim wanders in and out, rises and falls, and is broken through in places
                double rim = rimR * (1 + 0.3 * (noise(a * 2.1 + 9, 0.5, 14) - 0.5)), high = crest + 16 * (noise(a * 3.3 + 9, 0.5, 15) - 0.5);
                for (double[] b : breaches) {
                    double off = Math.abs(Math.IEEEremainder(a - b[0], 2 * Math.PI));
                    if (off < b[1] * 1.7) high = toe + (high - toe) * clamp((off - b[1]) / (b[1] * 0.7));
                }
                if (d < rim) return Math.min(high, toe + (d - pitR) * (high - toe) / Math.max(8, rim - pitR - 7));
                return Math.max(toe, high - (d - rim) * slope * 1.4);
            }
        }
    }

    /** The bench at or below a height, at a place: levels sag and rise by a few blocks across the field. */
    private double bench(double h, double x, double z) {
        double sag = 5 * (noise(x / 57.0, z / 57.0, 5) - 0.5);
        double v = h + sag + 2.4 * (noise(x / 6.0, z / 6.0, 6) - 0.5);
        int i = 0;
        while (i + 1 < benches.length && benches[i + 1] <= v) i++;
        return benches[i] - sag;
    }

    /** How far inside a slump a column is, 0 outside; positive values walk down it from head (near 0) to toe (1). */
    public double slump(double x, double z) {
        for (Slump s : slumps) {
            double t = (x - s.x) * s.dx + (z - s.z) * s.dz;
            if (t < 0 || t > s.length) continue;
            double side = Math.abs((x - s.x) * -s.dz + (z - s.z) * s.dx);
            double half = s.width * (0.35 + 0.65 * t / s.length) * (0.75 + 0.5 * noise(x / 9.0, z / 9.0, 7));
            if (side < half) return 0.001 + t / s.length;
        }
        return 0;
    }

    /** Ground height (first air block) the heap wants here, ignoring the land under it. */
    public double heap(double x, double z) {
        double h = smooth(x, z), t = slump(x, z);
        if (t > 0) return h - 3.5 * (1 - t) + 1.0 * t + 1.6 * (noise(x / 4.0, z / 4.0, 8) - 0.5);
        double b = bench(h, x, z);
        return b + 1.4 * Math.max(0, noise(x / 15.0, z / 15.0, 9) - 0.6) * 4;   // drifts of loose slag on the treads
    }

    /** Ground height once the field has faded into the land around it. natural is the Nether's own floor. */
    public int top(int x, int z, double natural) {
        double edge = clamp((1 - field.depth(x, z)) / 0.22);
        edge = edge * edge * (3 - 2 * edge);
        double h = heap(x, z);
        // only the casting pit is dug into the ground; everything else is tipped on top of it
        if (plan != Plan.PIT || Math.hypot(x - field.x(), z - field.z()) > rimR * 0.75) h = Math.max(h, natural);
        if (yard != null && Math.abs(x - yard.x) <= yard.halfX + 3 && Math.abs(z - yard.z) <= yard.halfZ + 3) h = yard.y;
        return (int) Math.floor(natural + (h - natural) * edge);
    }

    // ----- what was there -----

    private void slumps(Random r) {
        int n = 6 + r.nextInt(6);
        for (int i = 0; i < n * 3 && slumps.size() < n; i++) {
            double a = r.nextDouble() * 2 * Math.PI, d = field.radius() * (0.12 + 0.6 * r.nextDouble());
            double x = field.x() + d * Math.cos(a), z = field.z() + d * Math.sin(a), h = smooth(x, z);
            if (h < 45) continue;
            double gx = smooth(x + 4, z) - smooth(x - 4, z), gz = smooth(x, z + 4) - smooth(x, z - 4), g = Math.hypot(gx, gz);
            if (g < 1) continue;
            slumps.add(new Slump(x, z, -gx / g, -gz / g, Math.min(70, (h - 36) / (g / 8) + 8), 5 + 8 * r.nextDouble()));
        }
    }

    /** Where slag was poured off the top it ran downhill: follow the slope from each tipping point. */
    private void pourStreams(Random r) {
        int n = 5 + r.nextInt(6);
        for (int i = 0; i < n; i++) {
            double[] tip = tipPoint(r);
            double x = tip[0], z = tip[1], a = r.nextDouble() * 2 * Math.PI, vx = Math.cos(a), vz = Math.sin(a);
            boolean hot = r.nextDouble() < 0.55;
            int length = 30 + r.nextInt(70);
            double width = 0.7 + r.nextDouble() * 1.3;
            for (int s = 0; s < length; s++) {
                double gx = smooth(x + 2, z) - smooth(x - 2, z), gz = smooth(x, z + 2) - smooth(x, z - 2), g = Math.hypot(gx, gz);
                if (g > 0.3) { vx = 0.6 * vx - 0.4 * gx / g; vz = 0.6 * vz - 0.4 * gz / g; }
                double m = Math.max(0.2, Math.hypot(vx, vz));
                double wobble = (noise(x / 5.0, z / 5.0, 10) - 0.5) * 1.6;
                x += vx / m - vz / m * wobble; z += vz / m + vx / m * wobble;
                double w = width * (s > length - 8 ? 1 + (s - length + 8) * 0.35 : 1);   // spreads into a fan at the foot
                if (field.depth(x, z) > 0.9) break;
                for (int dz = (int) -w - 1; dz <= w + 1; dz++)
                    for (int dx = (int) -w - 1; dx <= w + 1; dx++) {
                        double d = Math.hypot(dx, dz);
                        if (d > w) continue;
                        int kind = hot && d <= w * 0.6 && s < length * 0.85 ? POUR_HOT : POUR_COLD;
                        pours.merge(key((int) Math.floor(x) + dx, (int) Math.floor(z) + dz), kind, Math::min);
                    }
            }
            if (hot && spills.size() < 3 && r.nextDouble() < 0.6)
                spills.add(new Point((int) tip[0], (int) Math.floor(heap(tip[0], tip[1])), (int) tip[1]));
        }
    }

    private double[] tipPoint(Random r) {
        return switch (plan) {
            case RIDGE -> {
                int i = r.nextInt(spine.length - 1);
                double t = r.nextDouble();
                yield new double[]{spine[i][0] + (spine[i + 1][0] - spine[i][0]) * t, spine[i][1] + (spine[i + 1][1] - spine[i][1]) * t};
            }
            case BINGS -> {
                double[] c = cones[r.nextInt(cones.length)];
                yield new double[]{c[0], c[1]};
            }
            case PIT -> {
                double a = r.nextDouble() * 2 * Math.PI;
                yield new double[]{field.x() + (rimR - 4) * Math.cos(a), field.z() + (rimR - 4) * Math.sin(a)};
            }
        };
    }

    /** The tipping line: along the ridge and out over the lava on a trestle, up the bings, or round the pit's rim. */
    private void rail(Random r) {
        List<double[]> path = new ArrayList<>();   // x, z, y
        switch (plan) {
            case RIDGE -> {
                for (double[] p : spine) path.add(new double[]{p[0], p[1], Math.floor(p[2]) + 1});
                double[] e = spine[spine.length - 1];
                double len = 35 + r.nextInt(40), a = field.sea() + (r.nextDouble() - 0.5) * 0.5;
                path.add(new double[]{e[0] + len * Math.cos(a), e[1] + len * Math.sin(a), Math.floor(e[2]) - r.nextInt(4)});
            }
            case BINGS -> {
                // an incline from the flat up to the tallest bing, then across to the next
                double[] top = cones[0];
                for (double[] c : cones) if (c[2] > top[2]) top = c;
                double a = field.sea() + Math.PI + (r.nextDouble() - 0.5) * 2, len = (top[2] - 37) * (2.2 + r.nextDouble());
                path.add(new double[]{top[0] + len * Math.cos(a), top[1] + len * Math.sin(a), 38});
                path.add(new double[]{top[0], top[1], Math.floor(top[2]) + 1});
                double[] next = cones[cones[0] == top ? 1 : 0];
                path.add(new double[]{next[0], next[1], Math.floor(next[2]) + 1});
            }
            case PIT -> {
                double start = r.nextDouble() * 2 * Math.PI, sweep = Math.PI * (1.2 + 0.6 * r.nextDouble());
                for (int i = 0; i <= 12; i++) {
                    double a = start + sweep * i / 12;
                    path.add(new double[]{field.x() + (rimR + 1) * Math.cos(a), field.z() + (rimR + 1) * Math.sin(a), Math.floor(crest) + 1});
                }
            }
        }
        int step = 0;
        for (int i = 0; i + 1 < path.size(); i++) {
            double[] p = path.get(i), q = path.get(i + 1);
            double len = Math.hypot(q[0] - p[0], q[1] - p[1]);
            boolean alongX = Math.abs(q[0] - p[0]) > Math.abs(q[1] - p[1]);
            for (int s = 0; s < len; s++, step++) {
                double t = s / len, cx = p[0] + (q[0] - p[0]) * t, cz = p[1] + (q[1] - p[1]) * t;
                double broken = noise(step / 9.0, i, 11);
                if (broken > 0.77) continue;                                                   // a span has fallen
                int sag = (int) Math.round(Math.max(0, broken - 0.6) * 14);
                int y = (int) Math.round(p[2] + (q[2] - p[2]) * t) - sag;
                for (int side = -1; side <= 1; side++) {
                    int x = (int) Math.floor(cx + (alongX ? 0 : side)), z = (int) Math.floor(cz + (alongX ? side : 0));
                    if (field.depth(x, z) > 0.97) continue;
                    if (side != 0 && noise(x / 2.0, z / 2.0, 12) > 0.72) continue;             // missing planks
                    Rail rail = new Rail(x, z, y, side == 0 && noise(step / 4.0, i, 13) < 0.66, alongX, side != 0 && step % 7 == 0);
                    rails.add(rail);
                    railAt.put(key(x, z), rail);
                }
            }
        }
    }

    private void yard(Random r) {
        int x, z;
        if (plan == Plan.PIT) { x = field.x(); z = field.z(); }
        else {
            x = z = 0;
            double best = 1e9;
            for (int i = 0; i < 24; i++) {
                double a = r.nextDouble() * 2 * Math.PI, d = field.radius() * (0.35 + 0.3 * r.nextDouble());
                int cx = field.x() + (int) (d * Math.cos(a)), cz = field.z() + (int) (d * Math.sin(a));
                double h = smooth(cx, cz) + smooth(cx + 12, cz + 8) + smooth(cx - 12, cz - 8) + Math.max(0, Math.cos(a - field.sea())) * 40;
                if (h < best) { best = h; x = cx; z = cz; }
            }
        }
        int hx = 7 + r.nextInt(9), hz = 7 + r.nextInt(9);
        yard = new Yard(x, plan == Plan.PIT ? 36 : 39, z, hx, hz, 4 + r.nextInt(2));
    }

    private void ladles(Random r) {
        int n = 5 + r.nextInt(7);
        for (int i = 0; i < n * 4 && ladles.size() < n; i++) {
            int x, y, z;
            Pose pose;
            if (i % 3 != 0 && !rails.isEmpty()) {          // standing on the line, or tipped off it
                Rail at = rails.get(r.nextInt(rails.size()));
                boolean off = r.nextDouble() < 0.55;
                x = at.x + (off ? (at.alongX ? 0 : 1) * (r.nextBoolean() ? 8 : -8) : 0);
                z = at.z + (off ? (at.alongX ? 1 : 0) * (r.nextBoolean() ? 8 : -8) : 0);
                pose = off ? (r.nextBoolean() ? Pose.TIPPED : Pose.SUNK) : Pose.UPRIGHT;
                y = off ? (int) Math.floor(heap(x, z)) : at.y + 1;
            } else {                                      // abandoned at the foot
                double a = r.nextDouble() * 2 * Math.PI, d = field.radius() * (0.2 + 0.55 * r.nextDouble());
                x = field.x() + (int) (d * Math.cos(a)); z = field.z() + (int) (d * Math.sin(a));
                pose = r.nextBoolean() ? Pose.TIPPED : Pose.SUNK;
                y = (int) Math.floor(heap(x, z));
            }
            if (y < 34 || field.depth(x, z) > 0.75 || crowded(x, z, 12)) continue;
            double roll = r.nextDouble();
            Fill fill = roll < 0.25 ? Fill.EMPTY : roll < 0.5 ? Fill.HOT : roll < 0.74 ? Fill.IRON : roll < 0.92 ? Fill.COPPER : Fill.GOLD;
            ladles.add(new Ladle(x, y, z, 3 + r.nextInt(2), pose, r.nextInt(4), fill));
        }
    }

    private boolean crowded(int x, int z, int gap) {
        for (Ladle l : ladles) if (Math.hypot(x - l.x, z - l.z) < gap) return true;
        for (Stack s : stacks) if (Math.hypot(x - s.x, z - s.z) < gap + s.radius) return true;
        return yard != null && Math.abs(x - yard.x) < yard.halfX + gap / 2 && Math.abs(z - yard.z) < yard.halfZ + gap / 2;
    }

    private void stacks(Random r) {
        int n = 2 + r.nextInt(4);
        boolean lookout = false;
        for (int i = 0; i < 60 && stacks.size() < n; i++) {
            double a = r.nextDouble() * 2 * Math.PI, d = field.radius() * (0.15 + 0.55 * r.nextDouble());
            int x = field.x() + (int) (d * Math.cos(a)), z = field.z() + (int) (d * Math.sin(a));
            int base = (int) Math.floor(heap(x, z));
            if (base < 36 || base > 58 || crowded(x, z, 16) || railNear(x, z, 8)) continue;
            double radius = 3.2 + r.nextDouble() * 2.2;
            boolean whole = r.nextDouble() < 0.6;
            int height = Math.min(Math.min(112 - base, lookout ? 58 : 45), whole ? 30 + r.nextInt(24) : 12 + r.nextInt(18));
            boolean climbable = !lookout && height >= 30;
            if (climbable) height = Math.min(height, 46);
            lookout |= climbable;
            stacks.add(new Stack(x, base, z, radius, height, r.nextDouble() * 2 * Math.PI, whole && !climbable, climbable));
        }
        int down = 1 + r.nextInt(2);
        for (int i = 0; i < 20 && fallen.size() < down; i++) {
            double a = r.nextDouble() * 2 * Math.PI, d = field.radius() * (0.1 + 0.45 * r.nextDouble());
            int x = field.x() + (int) (d * Math.cos(a)), z = field.z() + (int) (d * Math.sin(a));
            if (crowded(x, z, 10)) continue;
            fallen.add(new Fallen(x, z, r.nextDouble() * 2 * Math.PI, 26 + r.nextInt(26), 3.0 + r.nextDouble() * 1.2, r.nextDouble() * 7));
        }
    }

    private boolean railNear(int x, int z, int d) {
        for (Rail p : rails) if (Math.abs(p.x - x) < d && Math.abs(p.z - z) < d) return true;
        return false;
    }

    /** A flat piece of tread: every column within reach at the same height, clear of rail and works. */
    private int tread(int x, int z, int reach) {
        if (field.depth(x, z) > 0.68 || slump(x, z) > 0 || railNear(x, z, reach + 2) || crowded(x, z, reach + 4)) return -1;
        int y = (int) Math.floor(heap(x, z));
        for (int dx = -reach; dx <= reach; dx += reach)
            for (int dz = -reach; dz <= reach; dz += reach)
                if (Math.abs((int) Math.floor(heap(x + dx, z + dz)) - y) > 1) return -1;
        return y;
    }

    private void hollows(Random r) {
        int n = 3 + r.nextInt(4);
        for (int i = 0; i < 400 && hollows.size() < n; i++) {
            double a = r.nextDouble() * 2 * Math.PI, d = field.radius() * (0.1 + 0.55 * r.nextDouble());
            int x = field.x() + (int) (d * Math.cos(a)), z = field.z() + (int) (d * Math.sin(a));
            int radius = 3 + r.nextInt(3), y = tread(x, z, radius);
            if (y < 40 || hollows.stream().anyMatch(h -> Math.hypot(x - h.x, z - h.z) < 20)) continue;
            hollows.add(new Hollow(x, y, z, radius, 5 + r.nextInt(3)));
        }
    }

    private void vents(Random r) {
        int n = 9 + r.nextInt(10);
        for (int i = 0; i < 600 && vents.size() < n; i++) {
            double a = r.nextDouble() * 2 * Math.PI, d = field.radius() * (0.1 + 0.55 * r.nextDouble());
            int x = field.x() + (int) (d * Math.cos(a)), z = field.z() + (int) (d * Math.sin(a));
            int y = tread(x, z, 2);
            if (y < 36 || vents.stream().anyMatch(v -> Math.hypot(x - v.x, z - v.z) < 14)
                    || hollows.stream().anyMatch(h -> Math.hypot(x - h.x, z - h.z) < h.radius + 4)) continue;
            vents.add(new Vent(x, y - 1, z, 1 + r.nextInt(3)));
        }
    }

    // ----- noise -----

    static long key(int x, int z) { return (long) x << 32 ^ (z & 0xffffffffL); }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }

    /** Value noise in 0..1, a different pattern for each channel and field. */
    public double noise(double x, double z, int channel) {
        int i = (int) Math.floor(x), j = (int) Math.floor(z);
        double fx = x - i, fz = z - j;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        return (value(i, j, channel) * (1 - fx) + value(i + 1, j, channel) * fx) * (1 - fz)
                + (value(i, j + 1, channel) * (1 - fx) + value(i + 1, j + 1, channel) * fx) * fz;
    }

    public double value(int i, int j, int channel) {
        return (StarCaverns.mix(salt + channel * 0x632BE59BD9B4E019L + i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL) >>> 11) * 0x1.0p-53;
    }
}
