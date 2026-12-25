package dev.elysium.atlas.nether;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The shape of one great root: a crown that hangs from the roof round a hollow heart, ramps that run from the
 * heart down to the ground, side roots and bridges between them, aerial pillars with shelf-fungus stairs, and
 * amber pockets. All of it is drawn from the seed. No Minecraft classes, so it can be tested outside the game.
 *
 * Everything is chains of squashed spheres; a column is the union of the spheres that reach it.
 */
public final class RootSystem {
    public static final byte NONE = 0, BARK = 1, PALE = 2, RESIN = 3, AMBER = 4, SHELF = 5, AIR = 6,
            VINE = 7, VINE_LIT = 8, VINE_TIP = 9, VINE_TIP_LIT = 10, CHEST = 11;
    public static final int HEIGHT = 127;

    /** What the root stands in. */
    public interface Land {
        /** Ground weight 0..1 (0.5 is the shore), or -1 off the map. */
        double ground(int x, int z);
        /** Top of the ground, exclusive; under 32 it is the bed of the lava. */
        double floor(int x, int z);
    }

    /** Layers, painted in this order: side growth, headroom, the walkable wood, amber, hollows, shelves. */
    private static final int SIDE = 0, HEADROOM = 1, MAIN = 2, SAP = 3, HOLLOW = 4, LEDGE = 5, LAYERS = 6;

    private record Ball(float x, float y, float z, float r, float ry, float along) {}

    public final int x, z, radius, heartY;
    public final long seed;
    private final Land land;
    private final Map<Long, List<Ball>[]> buckets = new HashMap<>();
    /** Ends of the ramps: x, z. */
    public final List<int[]> feet = new ArrayList<>();

    public RootSystem(int x, int z, int radius, long seed, Land land) {
        this.x = x;
        this.z = z;
        this.radius = radius;
        this.seed = seed;
        this.land = land;
        Random r = new Random(seed);
        heartY = 74 + r.nextInt(11);
        build(r);
    }

    private static double between(Random r, double a, double b) { return a + (b - a) * r.nextDouble(); }

    private double surface(double px, double pz) {
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        double g = land.ground(bx, bz);
        return g < 0 ? 33 : Math.max(33, land.floor(bx, bz));
    }

    private void add(int layer, double px, double py, double pz, double r, double ry, double along) {
        Ball b = new Ball((float) px, (float) py, (float) pz, (float) r, (float) ry, (float) along);
        double reach = r * 1.15;
        for (int cz = (int) Math.floor(pz - reach) >> 4; cz <= (int) Math.floor(pz + reach) >> 4; cz++)
            for (int cx = (int) Math.floor(px - reach) >> 4; cx <= (int) Math.floor(px + reach) >> 4; cx++) {
                @SuppressWarnings("unchecked")
                List<Ball>[] l = buckets.computeIfAbsent(key(cx, cz), k -> new List[LAYERS]);
                if (l[layer] == null) l[layer] = new ArrayList<>();
                l[layer].add(b);
            }
    }

    private static long key(int cx, int cz) { return (long) cx << 32 ^ (cz & 0xffffffffL); }

    /** A chain from a to b through a sideways swing and a vertical bow, its thickness easing from r0 to r1. */
    private void chain(int layer, double[] a, double[] b, double r0, double r1, double squash,
                       double swing, double bow, double phase) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz), flat = Math.max(1e-3, Math.hypot(dx, dz));
        double nx = -dz / flat, nz = dx / flat;
        int steps = Math.max(2, (int) (len / Math.max(0.6, Math.min(r0, r1) * 0.45)));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps, env = Math.sin(Math.PI * t);
            double s = swing * env * Math.sin(phase + t * 7.0);
            double r = r0 + (r1 - r0) * t;
            add(layer, a[0] + dx * t + nx * s, a[1] + dy * t + bow * env, a[2] + dz * t + nz * s,
                    r, r * squash, t * len);
        }
    }

    private void build(Random r) {
        crown(r);
        int ramps = 4 + r.nextInt(4);
        double turn = between(r, 0, 2 * Math.PI);
        List<List<double[]>> paths = new ArrayList<>();
        for (int k = 0; k < ramps; k++) {
            double az = turn + 2 * Math.PI * k / ramps + between(r, -0.45, 0.45);
            paths.add(ramp(r, az, between(r, 0.65, 1.25)));
        }
        for (List<double[]> path : paths) sideRoots(r, path);
        bridges(r, paths);
        pillars(r);
        highRoots(r);
        rootlets(r);
        pockets(r, paths);
    }

    private void crown(Random r) {
        double top = between(r, 19, 27), waist = between(r, 11, 14), phase = between(r, 0, 6.3);
        for (double y = HEIGHT + 4; y >= heartY + 4; y -= 2) {
            double t = (y - heartY) / (HEIGHT - heartY);
            double w = waist + (top - waist) * t * t;
            add(MAIN, x + 2.5 * Math.sin(y / 11.0 + phase) * t, y, z + 2.5 * Math.cos(y / 13.0 + phase) * t, w, w * 0.6, HEIGHT - y);
        }
        add(MAIN, x, heartY + 1, z, waist + 1.5, 11, 0);
        // the heart: a room with a flat floor
        double room = waist - 5;
        for (int y = heartY - 3; y <= heartY + 4; y++) {
            double w = room * Math.sqrt(Math.max(0.15, 1 - Math.pow((y - heartY + 1) / 6.0, 2)));
            add(HOLLOW, x, y, z, w, 0.6, 0);
        }
    }

    /**
     * One walkable root. Its path is the top surface: flat out of the heart, then down to the ground at a slope a
     * player can climb, and on into the ground or the lava.
     */
    private List<double[]> ramp(Random r, double az, double girth) {
        double best = -1, ex = 0, ez = 0, reach = 0;
        for (int i = 0; i < 6; i++) {                        // prefer to come down on dry ground
            double a = az + between(r, -0.25, 0.25), d = radius * between(r, 0.5, 0.98);
            double px = x + d * Math.cos(a), pz = z + d * Math.sin(a);
            double g = land.ground((int) px, (int) pz);
            if (g > best) { best = g; ex = px; ez = pz; reach = d; }
            if (g > 0.75) break;
        }
        double start = heartY - 3, end = surface(ex, ez), a = Math.atan2(ez - z, ex - x);
        double swing = between(r, 7, 18), phase = between(r, 0, 6.3), waves = between(r, 4.5, 9);
        double wide = girth * between(r, 6.0, 8.5), thin = between(r, 3.0, 3.8), ease = between(r, 0.85, 1.2);
        // some roots arch up over the others before they come down, some sag
        double arch = between(r, -7, 13);
        double flatFor = 16;
        List<double[]> path = new ArrayList<>();
        for (double d = 5; d <= reach; d += 0.8) {
            double t = d / reach, fall = Math.max(0, (d - flatFor) / (reach - flatFor));
            double s = swing * Math.sin(Math.PI * t) * Math.sin(phase + t * waves);
            double top = start + (end - start) * Math.pow(fall, ease) + arch * Math.pow(Math.sin(Math.PI * fall), 2) + 1.4 * Math.sin(phase * 3 + d / 9.0) * Math.sin(Math.PI * fall);
            double px = x + d * Math.cos(a) - s * Math.sin(a), pz = z + d * Math.sin(a) + s * Math.cos(a);
            double w = (wide + (thin - wide) * t) * (1 + 0.12 * Math.sin(d / 6.3 + phase));
            add(MAIN, px, top - w * 0.75, pz, w, w * 0.75, d);
            add(HEADROOM, px, top + 2.2, pz, Math.min(3.0, w * 0.6), 2.2, d);
            path.add(new double[] {px, top, pz, w});
        }
        double[] foot = path.get(path.size() - 1);
        feet.add(new int[] {(int) foot[0], (int) foot[2]});
        double fx = foot[0] + 12 * Math.cos(a), fz = foot[2] + 12 * Math.sin(a);
        chain(MAIN, new double[] {foot[0], foot[1] - foot[3] * 0.75, foot[2]}, new double[] {fx, end - 14, fz}, foot[3], 1.5, 0.75, 2, 2, phase);
        // toes: the foot splits and grips
        for (int i = 0, n = 2 + r.nextInt(3); i < n; i++) {
            double ta = a + between(r, -1.6, 1.6), d = between(r, 7, 17);
            double tx = foot[0] + d * Math.cos(ta), tz = foot[2] + d * Math.sin(ta);
            chain(SIDE, new double[] {foot[0], foot[1] - 2, foot[2]}, new double[] {tx, surface(tx, tz) - 6, tz}, thin * 0.7, 0.9, 0.9, 3, 4, phase + i);
        }
        // the way from the heart out onto this root
        for (double d = 2; d <= 19; d += 1) {
            double px = x + d * Math.cos(a), pz = z + d * Math.sin(a);
            add(HOLLOW, px, heartY - 1, pz, 2.2, 2.4, 0);
        }
        return path;
    }

    private void sideRoots(Random r, List<double[]> path) {
        for (int i = 0, n = 1 + r.nextInt(3); i < n; i++) {
            double[] from = path.get((int) (path.size() * between(r, 0.2, 0.85)));
            double out = Math.atan2(from[2] - z, from[0] - x) + (r.nextBoolean() ? 1 : -1) * between(r, 0.5, 1.5);
            double len = between(r, 24, 68), ex = from[0] + len * Math.cos(out), ez = from[2] + len * Math.sin(out);
            double[] a = {from[0], from[1] - from[3], from[2]};
            boolean grounded = r.nextDouble() < 0.55;
            double ey = grounded ? surface(ex, ez) - 8 : Math.min(104, Math.max(46, from[1] + between(r, -14, 20)));
            chain(SIDE, a, new double[] {ex, ey, ez}, from[3] * 0.62, grounded ? 1.6 : 0.8, 0.85,
                    between(r, 3, 11), between(r, -4, 10), between(r, 0, 6.3));
            if (!grounded) sapAt(r, ex, ey, ez, between(r, 2.0, 3.2));       // a reward at the tip
        }
    }

    /** Great limbs overhead, out of the crown and back up into the roof. */
    private void highRoots(Random r) {
        for (int i = 0, n = 3 + r.nextInt(4); i < n; i++) {
            double az = between(r, 0, 2 * Math.PI), d = radius * between(r, 0.35, 0.85);
            double from = between(r, heartY + 14, 108);
            double[] a = {x + 9 * Math.cos(az), from, z + 9 * Math.sin(az)};
            double[] b = {x + d * Math.cos(az + between(r, -0.5, 0.5)), HEIGHT + 4, z + d * Math.sin(az + between(r, -0.5, 0.5))};
            chain(SIDE, a, b, between(r, 3.5, 7), between(r, 2, 4), 0.85, between(r, 5, 20), between(r, -30, -10), between(r, 0, 6.3));
        }
    }

    /** Sagging roots from one ramp to the next: the loops. */
    private void bridges(Random r, List<List<double[]>> paths) {
        for (int k = 0; k < paths.size(); k++) {
            if (r.nextDouble() > 0.65) continue;
            List<double[]> one = paths.get(k), two = paths.get((k + 1) % paths.size());
            double t = between(r, 0.25, 0.7);
            double[] a = one.get((int) (one.size() * t));
            double[] b = two.get((int) (two.size() * Math.min(0.95, Math.max(0.05, t + between(r, -0.15, 0.15)))));
            double d = Math.hypot(a[0] - b[0], a[2] - b[2]);
            if (d > 130 || Math.abs(a[1] - b[1]) > d * 0.45) continue;
            double w = between(r, 1.8, 2.6), sag = -between(r, 2, 6), swing = between(r, 1, 5), phase = between(r, 0, 6.3);
            double[] from = {a[0], a[1] - w, a[2]}, to = {b[0], b[1] - w, b[2]};
            chain(HEADROOM, new double[] {a[0], a[1] + 2.2, a[2]}, new double[] {b[0], b[1] + 2.2, b[2]}, 1.6, 1.6, 1.3, swing, sag, phase);
            chain(MAIN, from, to, w, w, 0.9, swing, sag, phase);
        }
    }

    /** Aerial roots, roof to floor. Some carry a spiral of shelf fungus that can be climbed like a stair. */
    private void pillars(Random r) {
        for (int i = 0, n = 10 + r.nextInt(8); i < n; i++) {
            double az = between(r, 0, 2 * Math.PI), d = radius * between(r, 0.28, 0.98);
            double px = x + d * Math.cos(az), pz = z + d * Math.sin(az);
            double base = surface(px, pz), w = between(r, 1.6, 4.6), phase = between(r, 0, 6.3);
            double lean = between(r, 0, 9), leanAz = between(r, 0, 6.3);
            boolean stair = w > 2.4 && r.nextDouble() < 0.55;
            double stairTop = between(r, base + 20, 100), angle = phase;
            for (double y = base - 14; y <= HEIGHT + 3; y += 0.8) {
                double t = Math.max(0, Math.min(1, (y - base) / (HEIGHT - base)));
                double flare = 1 + 1.1 * Math.pow(Math.max(0, 1 - t * 5), 2) + 0.5 * Math.pow(Math.max(0, t * 4 - 3), 2);
                double sx = px + lean * Math.cos(leanAz) * t + 2.6 * Math.sin(y / 9.0 + phase) * Math.sin(Math.PI * t);
                double sz = pz + lean * Math.sin(leanAz) * t + 2.6 * Math.cos(y / 12.0 + phase) * Math.sin(Math.PI * t);
                add(SIDE, sx, y, sz, w * flare, Math.max(1, w * 0.8), y);
                if (stair && y > base && y < stairTop) {
                    // 0.8 up per step, about 1.3 round: every ledge is a jump from the last
                    angle += 1.6 / (w * flare + 1.2);
                    double out = w * flare + 0.8;
                    add(LEDGE, sx + out * Math.cos(angle), Math.floor(y) + 0.5, sz + out * Math.sin(angle), 1.7, 0.5, 0);
                }
            }
        }
    }

    private void rootlets(Random r) {
        for (int i = 0, n = 70 + r.nextInt(50); i < n; i++) {
            double az = between(r, 0, 2 * Math.PI), d = radius * Math.sqrt(r.nextDouble());
            double px = x + d * Math.cos(az), pz = z + d * Math.sin(az);
            double drop = between(r, 12, 30) + (r.nextDouble() < 0.15 ? between(r, 15, 30) : 0);
            chain(SIDE, new double[] {px, HEIGHT - 6, pz},
                    new double[] {px + between(r, -7, 7), HEIGHT - 12 - drop, pz + between(r, -7, 7)},
                    between(r, 1.1, 2.0), 0.6, 1.0, between(r, 0, 3), 0, between(r, 0, 6.3));
        }
    }

    private void sapAt(Random r, double px, double py, double pz, double w) {
        add(SAP, px, py, pz, w, w * between(r, 0.8, 1.4), 0);
    }

    private void pockets(Random r, List<List<double[]>> paths) {
        for (List<double[]> path : paths)
            for (int i = 0, n = 2 + r.nextInt(4); i < n; i++) {
                double[] at = path.get((int) (path.size() * between(r, 0.1, 0.92)));
                double a = between(r, 0, 2 * Math.PI), w = between(r, 1.3, 2.9);
                // low on the flank, so the walkway stays clear
                sapAt(r, at[0] + at[3] * 0.85 * Math.cos(a), at[1] - at[3] * between(r, 0.7, 1.4), at[2] + at[3] * 0.85 * Math.sin(a), w);
            }
        for (int i = 0, n = 6 + r.nextInt(5); i < n; i++) {       // lamps under the crown
            double a = between(r, 0, 2 * Math.PI), d = between(r, 7, 15);
            sapAt(r, x + d * Math.cos(a), heartY - between(r, 4, 9), z + d * Math.sin(a), between(r, 1.6, 2.8));
        }
    }

    /** How far the cavern is opened at this column: 1 inside, falling to 0 over the outer fifth. */
    public double open(int bx, int bz) {
        double dx = bx - x, dz = bz - z, a = Math.atan2(dz, dx), p = (seed & 1023) / 163.0;
        double d = Math.sqrt(dx * dx + dz * dz) / (radius * (1 + 0.09 * Math.sin(3 * a + p) + 0.06 * Math.sin(7 * a - p)));
        return Math.max(0, Math.min(1, (1.08 - d) / 0.22));
    }

    /** First block of rock above the open cavern. */
    public double roof(int bx, int bz) {
        double p = (seed >>> 10 & 1023) / 163.0;
        return 112 + 5 * Math.sin(bx / 23.0 + p) * Math.sin(bz / 31.0 - p) + 3 * Math.sin((bx - bz) / 11.0 + p);
    }

    /** Fills {@code out} (length HEIGHT) with this column's blocks. NONE leaves what the world has. */
    public boolean column(int bx, int bz, byte[] out) {
        java.util.Arrays.fill(out, NONE);
        List<Ball>[] l = buckets.get(key(bx >> 4, bz >> 4));
        if (l == null) return false;
        double cx = bx + 0.5, cz = bz + 0.5;
        boolean any = false;
        for (int layer = 0; layer < LAYERS; layer++) {
            if (l[layer] == null) continue;
            for (Ball b : l[layer]) {
                double dx = cx - b.x, dz = cz - b.z, d2 = dx * dx + dz * dz, reach = b.r * 1.15;
                if (d2 >= reach * reach) continue;
                double r = b.r, ang = 0;
                if (layer == SIDE || layer == MAIN) {                 // bark ridges that run along the root
                    ang = Math.atan2(dz, dx);
                    r *= 1 + 0.09 * Math.sin(ang * 5 + b.along * 0.13) + 0.05 * Math.sin(ang * 11 - b.along * 0.21);
                }
                double q = d2 / (r * r);
                if (q >= 1) continue;
                double h = b.ry * Math.sqrt(1 - q);
                int y0 = Math.max(1, (int) Math.ceil(b.y - h - 0.5)), y1 = Math.min(HEIGHT - 1, (int) Math.floor(b.y + h - 0.5));
                for (int y = y0; y <= y1; y++) {
                    any = true;
                    switch (layer) {
                        case SIDE, MAIN -> {
                            double dy = (y + 0.5 - b.y) / b.ry;
                            if (q + dy * dy < 0.45) out[y] = PALE;
                            else if (out[y] != PALE) out[y] = Math.sin(ang * 3 + b.along * 0.025) > 0.93 ? PALE : BARK;
                        }
                        case HEADROOM, HOLLOW -> out[y] = AIR;
                        case SAP -> out[y] = q < 0.4 && Math.abs(y + 0.5 - b.y) < b.ry * 0.7 && b.r > 1.4 ? AMBER : RESIN;
                        case LEDGE -> { if (out[y] == NONE || out[y] == AIR) out[y] = SHELF; }
                        default -> {}
                    }
                }
            }
        }
        furnish(bx, bz, out);
        return any;
    }

    /** What depends on the finished column: the vines under the wood, and the heart's chest and lamps. */
    private void furnish(int bx, int bz, byte[] out) {
        // under the wood: curtains of vine with bare stretches between, and here and there a drop of amber
        double wx = bx + 4 * Math.sin(bz / 6.0), wz = bz + 4 * Math.sin(bx / 7.0);
        double clump = hash(Math.floorDiv((int) wx, 9), Math.floorDiv((int) wz, 9), 5);
        double roll = hash(bx, bz, 1);
        boolean drop = roll > 0.9965, vine = roll < (clump < 0.3 ? 0.09 : 0.003);
        if ((drop || vine) && (bx - x) * (bx - x) + (bz - z) * (bz - z) > 400) {
            int floor = (int) Math.ceil(surface(bx, bz));
            for (int y = 100; y > floor + 6; y--) {
                if (!wood(out[y]) || wood(out[y - 1]) || out[y - 1] == SHELF) continue;
                double k = hash(bx, bz, 2);
                if (drop) {
                    int len = 2 + (int) (k * 7);
                    for (int v = y - 1, n = 0; n < len && v > floor && (out[v] == NONE || out[v] == AIR); v--, n++)
                        out[v] = n >= len - 2 ? AMBER : BARK;
                    break;
                }
                // mostly short; a few reach the ground and can be climbed from it
                int len = k < 0.07 ? y - floor - 1 : 2 + (int) (Math.pow(hash(bx, bz, 3), 2) * 14);
                for (int v = y - 1, n = 0; n < len && v > floor && (out[v] == NONE || out[v] == AIR); v--, n++) {
                    boolean tip = n == len - 1 || v - 1 <= floor || !(out[v - 1] == NONE || out[v - 1] == AIR);
                    boolean lit = hash(bx + v, bz - v, 4) < 0.3;
                    out[v] = tip ? (lit ? VINE_TIP_LIT : VINE_TIP) : lit ? VINE_LIT : VINE;
                }
                break;
            }
        }
        int dx = bx - x, dz = bz - z;
        int floor = heartY - 4;
        // a seed of light hanging in the heart, and lamps in its walls
        if (dx * dx + dz * dz <= 2) for (int y = heartY + (dx == 0 && dz == 0 ? 2 : 3); y <= heartY + 4; y++) out[y] = AMBER;
        if (wood(out[heartY - 1]) && dx * dx + dz * dz < 144 && hash(bx, bz, 6) < 0.12) out[heartY - 1] = AMBER;
        if (dx * dx + dz * dz <= 36 && wood(out[floor])) {
            out[floor] = PALE;
            if (Math.abs(dx) == 4 && Math.abs(dz) == 4) out[floor] = AMBER;
            if (dx == 0 && dz == 0) {
                out[floor] = AMBER;
                out[floor + 1] = PALE;
                out[floor + 2] = CHEST;
            }
        }
    }

    public static boolean wood(byte m) { return m == BARK || m == PALE || m == RESIN || m == AMBER; }

    private double hash(int bx, int bz, int salt) {
        long h = bx * 0x9E3779B97F4A7C15L + bz * 0xC2B2AE3D27D4EB4FL + (salt * 0x165667B19E3779F9L ^ seed);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
    }
}
