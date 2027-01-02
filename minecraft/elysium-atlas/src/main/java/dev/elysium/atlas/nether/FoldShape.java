package dev.elysium.atlas.nether;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntBinaryOperator;

/**
 * The shape of one patch of Folded Ground: a copied meadow whose sheets of turf and rock have rolled over
 * themselves. Plain Java with no game classes, so the same code draws previews outside the game.
 *
 * Everything is a pure function of the patch's seed and the column, so chunks join. A fold is a curve in a
 * vertical slice (across, height), swept sideways along its axis. The turf is always on the curve's left side,
 * so where the curve turns over, the turf faces the floor.
 */
public final class FoldShape {
    public static final int Y0 = 26, Y1 = HangingRoof.TOP;
    private static final int H = Y1 - Y0 + 1;

    // materials
    public static final byte AIR = 0, GRASS = 1, MOSS = 2, DIRT = 3, PATH = 4, STONE = 5, GRANITE = 6, CALCITE = 7,
            ANDESITE = 8, GOLD = 9, QUARTZ = 10, RAW_GOLD = 11, GLOWSTONE = 12,
            LOG_X = 13, LOG_Y = 14, LOG_Z = 15, BIRCH_X = 16, BIRCH_Y = 17, BIRCH_Z = 18,
            LEAVES = 19, BIRCH_LEAVES = 20, AZALEA = 21, FLOWERING = 22,
            PLANKS = 23, ROOF = 24, CHEST = 25, LAMP = 26, FENCE = 27,
            TUFT = 28, FERN = 29, DANDELION = 30, DAISY = 31, CORNFLOWER = 32, CARPET = 33, HANG_ROOTS = 34,
            CAVE_VINE = 35, CAVE_VINE_BERRIES = 36, CAVE_TIP = 37, CAVE_TIP_BERRIES = 38,
            VINE_NORTH = 39, VINE_SOUTH = 40, VINE_EAST = 41, VINE_WEST = 42, SPORE_BLOSSOM = 43, TUFF = 44, ROOTED = 45;

    /** Kinds of cross-section: {across, height} control points. The first and last lie at or near the ground. */
    private static final double[][][] KINDS = {
            // breaker: a long back slope that rises and curls over forward
            {{-44, -3}, {-28, 3}, {-13, 12}, {-4, 23}, {2, 34}, {14, 41}, {27, 37}, {31, 27}, {24, 20}},
            // stack: the ground turns back over itself twice, three storeys
            {{-52, -3}, {-28, 2}, {-2, 5}, {17, 10}, {23, 18}, {14, 26}, {-8, 27}, {-21, 32}, {-18, 42}, {0, 46}, {22, 44}, {38, 36}},
            // arch: an anticline with a passage under it
            {{-42, -3}, {-30, 7}, {-18, 21}, {-4, 30}, {10, 30}, {21, 20}, {27, 7}, {38, -3}},
            // tongue: a low overturned lip, the common small one
            {{-30, -3}, {-16, 3}, {-5, 11}, {4, 18}, {15, 19}, {22, 13}},
            // ribbon: a narrow strip that peels off the meadow and arcs a long way
            {{-8, -3}, {2, 9}, {16, 24}, {34, 33}, {54, 30}, {68, 20}, {82, 22}, {96, 12}, {106, -3}},
    };
    private static final int BREAKER = 0, STACK = 1, ARCH = 2, TONGUE = 3, RIBBON = 4;
    public static final String[] KIND_NAMES = {"breaker", "stack", "arch", "tongue", "ribbon"};
    private static final int SUB = 6;

    /** One fold: its axis runs along (-az, ax) through (cx, cz); (ax, az) points across, the way it leans. */
    public static final class Fold {
        public int kind;
        double cx, cz, ax, az, half, thick, scaleS, scaleH, phase, twist;
        boolean tornLow, tornHigh, hung;     // hung: a fold of the upper meadow, sagging from it
        double[] s, h;        // sampled curve
        boolean[] hinge;
        double reach, sMin, sMax;
    }

    /** Something built in its own frame on a surface: n points away from the ground it stands on. */
    private static final class Prop {
        int kind, ox, oy, oz;
        int[] n, t, b;        // unit axis vectors
        int size, x0, x1, y0, y1, z0, z1;
        long seed;
    }

    private static final int TREE = 0, HOUSE = 1;

    public final int cx, cz, radius;
    public final long seed;
    private final double phase, ax, az, roadV;
    private final IntBinaryOperator floor;   // first air y of the map's ground, under the lava too
    private final IntBinaryOperator sky;     // where the roof is over the whole land, this patch included
    /** How near the edge of the country this patch lies in is, 1 at the edge: the patch goes no further. */
    public interface Edge { double at(int x, int z); }
    private final Edge edge;
    /** The furthest its ragged outline reaches, in radii. */
    public static final double SPREAD = 1.65;
    public final List<Fold> folds = new ArrayList<>();
    private final List<Prop> props = new ArrayList<>();

    public FoldShape(int cx, int cz, int radius, long seed, IntBinaryOperator floor, IntBinaryOperator sky, Edge edge) {
        this.edge = edge;
        this.cx = cx;
        this.cz = cz;
        this.radius = radius;
        this.seed = seed;
        this.floor = floor;
        this.sky = sky;
        Random r = new Random(seed);
        phase = r.nextDouble() * Math.PI * 2;
        double strike = r.nextDouble() * Math.PI * 2;
        ax = Math.cos(strike);
        az = Math.sin(strike);
        roadV = (r.nextDouble() - 0.5) * radius * 0.6;
        layFolds(r);
        plant(r);
    }

    // ------------------------------------------------------------------ outline

    /** Distance from the centre, 1 at the outline: a shore with bays and headlands. */
    public double depth(int x, int z) {
        double d = Math.hypot(x - cx, z - cz) / radius;
        if (d > SPREAD) return d;
        d = d * (1 + 0.42 * noise(x / 71.0, z / 71.0, 40) + 0.2 * noise(x / 27.0, z / 27.0, 41)) + 0.05 * noise(x / 9.0, z / 9.0, 42) + 0.05;
        return d >= 1 ? d : Math.max(d, edge.at(x, z));
    }

    /** First y of the upper meadow, the copied ground that hangs where the sky was. */
    public int ceiling(int x, int z) { return sky.applyAsInt(x, z); }

    private int ground(int x, int z) {
        double fade = smooth((1 - depth(x, z)) / 0.25);
        double swell = 2.6 * noise(x / 38.0, z / 38.0, 3) + 1.2 * noise(x / 15.0, z / 15.0, 4) - 0.8;
        double bed = floor.applyAsInt(x, z), land = Math.max(bed, 37);
        return (int) Math.round(bed + (land - bed) * fade + swell * fade) - 1;
    }

    // ------------------------------------------------------------------ folds

    private void layFolds(Random r) {
        double lean = r.nextBoolean() ? 1 : -1;
        // each patch leans to its own mix, so one is mostly breakers and another mostly arches
        double[] mix = new double[4];
        double total = 0;
        for (int i = 0; i < 4; i++) total += mix[i] = 0.12 + Math.pow(r.nextDouble(), 2);
        for (double u = -radius * 0.85 + r.nextInt(30); u < radius * 0.85; u += 46 + r.nextInt(40)) {
            for (double v = -radius * 0.9 + r.nextInt(60); v < radius * 0.9; ) {
                double len = 50 + r.nextInt(120);
                double mu = u + r.nextInt(25) - 12, mv = v + len / 2;
                v += len + 8 + r.nextInt(46);
                if (Math.hypot(mu, mv) > radius * 0.82) continue;
                double roll = r.nextDouble() * total;
                int kind = 0;
                while (kind < TONGUE && roll >= mix[kind]) roll -= mix[kind++];
                double dir = r.nextInt(5) == 0 ? -lean : lean;
                add(r, kind, cx + ax * mu - az * mv, cz + az * mu + ax * mv, ax * dir, az * dir, len / 2,
                        5.2 + r.nextDouble() * 3.2);
            }
        }
        // the upper meadow has folded too: smaller lips and arches that sag out of it
        int hung = 3 + r.nextInt(8);
        for (int i = 0; i < hung; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * radius * 0.6, dir = r.nextInt(3) == 0 ? -1 : 1;
            add(r, r.nextBoolean() ? TONGUE : ARCH, cx + d * Math.cos(a), cz + d * Math.sin(a), ax * dir, az * dir,
                    14 + r.nextDouble() * 34, 4 + r.nextDouble() * 2.5);
            Fold f = folds.get(folds.size() - 1);
            f.hung = true;
            double low = 0.35 + r.nextDouble() * 0.4;                        // they stay well above the floor
            for (int k = 0; k < f.h.length; k++) f.h[k] *= low;
        }
        int ribbons = 4 + r.nextInt(6);
        for (int i = 0; i < ribbons; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * radius * 0.6, t = r.nextDouble() * Math.PI * 2;
            add(r, RIBBON, cx + d * Math.cos(a), cz + d * Math.sin(a), Math.cos(t), Math.sin(t), 2.5 + r.nextDouble() * 4,
                    3.0 + r.nextDouble() * 1.4);
        }
    }

    private void add(Random r, int kind, double x, double z, double fax, double faz, double half, double thick) {
        Fold f = new Fold();
        f.kind = kind;
        f.cx = x;
        f.cz = z;
        f.ax = fax;
        f.az = faz;
        f.half = half;
        f.thick = thick;
        f.scaleS = 0.75 + r.nextDouble() * 0.5;
        f.scaleH = (kind == TONGUE ? 0.7 : 0.8) + r.nextDouble() * (kind == STACK ? 0.45 : 0.6);
        f.phase = r.nextDouble() * 100;
        f.twist = kind == RIBBON ? (r.nextDouble() - 0.5) * 44 : 0;
        f.tornLow = r.nextInt(5) < 2;
        f.tornHigh = r.nextInt(5) < 2;
        double[][] pts = KINDS[kind].clone();
        for (int i = 0; i < pts.length; i++) {
            boolean end = i == 0 || i == pts.length - 1;
            pts[i] = new double[]{pts[i][0] * f.scaleS + (r.nextDouble() - 0.5) * 6,
                    end ? pts[i][1] : Math.min(62, pts[i][1] * f.scaleH + (r.nextDouble() - 0.5) * 5)};
        }
        sample(f, pts);
        f.reach = Math.max(Math.abs(f.sMin), Math.abs(f.sMax)) + half + Math.abs(f.twist) + 26;
        folds.add(f);
    }

    /** Catmull-Rom through the control points, and where the curve bends hard (the hinges, where ore gathers). */
    private static void sample(Fold f, double[][] p) {
        int n = (p.length - 1) * SUB + 1;
        f.s = new double[n];
        f.h = new double[n];
        for (int i = 0; i < n; i++) {
            int k = Math.min(p.length - 2, i / SUB);
            double t = (i - k * SUB) / (double) SUB;
            double[] a = p[Math.max(0, k - 1)], b = p[k], c = p[k + 1], d = p[Math.min(p.length - 1, k + 2)];
            f.s[i] = spline(a[0], b[0], c[0], d[0], t);
            f.h[i] = spline(a[1], b[1], c[1], d[1], t);
            f.sMin = Math.min(f.sMin, f.s[i]);
            f.sMax = Math.max(f.sMax, f.s[i]);
        }
        f.hinge = new boolean[n];
        for (int i = 4; i < n - 4; i++) {
            double a = Math.atan2(f.h[i] - f.h[i - 4], f.s[i] - f.s[i - 4]);
            double b = Math.atan2(f.h[i + 4] - f.h[i], f.s[i + 4] - f.s[i]);
            double turn = Math.abs(Math.IEEEremainder(b - a, Math.PI * 2));
            f.hinge[i] = turn > 0.8 && f.h[i] > 8;
        }
    }

    private static double spline(double a, double b, double c, double d, double t) {
        return 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
    }

    /** How far the fold stands at this point along its axis: 0 flat, about 1 full. Negative: it is not here. */
    private double rise(Fold f, double v) {
        double fromLow = v + f.half, fromHigh = f.half - v;
        if (fromLow < 0 && f.tornLow || fromHigh < 0 && f.tornHigh) return -1;
        double run = f.kind == RIBBON ? 3 : 30;
        double low = f.tornLow || f.kind == RIBBON ? 1 : smooth(fromLow / run);
        double high = f.tornHigh || f.kind == RIBBON ? 1 : smooth(fromHigh / run);
        if (f.kind == RIBBON && (fromLow < 0 || fromHigh < 0)) return -1;
        double e = low * high * (0.9 + 0.16 * noise(v / 29.0 + f.phase, 0.5, 5));
        return e <= 0.04 ? -1 : e;
    }

    // ------------------------------------------------------------------ props

    /** A point of the upper face of a fold: where it is and which way is away from the ground. */
    private boolean surface(Fold f, int i, double v, double[] out) {
        double e = rise(f, v);
        if (e < 0.5 || i < 1 || i >= f.s.length - 1) return false;
        double wide = 0.55 + 0.45 * e, t = i / (double) (f.s.length - 1);
        double ds = (f.s[i + 1] - f.s[i - 1]) * wide, dh = (f.h[i + 1] - f.h[i - 1]) * e, len = Math.hypot(ds, dh);
        if (len < 1e-6) return false;
        double ns = -dh / len, nh = ds / len;
        double off = f.thick / 2 + 0.4;
        double s = f.s[i] * wide + ns * off + meander(f, v), shift = f.twist * (t - 0.5);
        double x = f.cx + f.ax * s - f.az * (v + shift), z = f.cz + f.az * s + f.ax * (v + shift);
        out[0] = x;
        out[2] = z;
        out[1] = ground((int) Math.floor(x), (int) Math.floor(z)) + f.h[i] * e + nh * off;
        out[3] = ns * f.ax;
        out[4] = nh;
        out[5] = ns * f.az;
        return true;
    }

    private double meander(Fold f, double v) {
        return f.kind == RIBBON ? 0 : 9 * noise(v / 44.0 + f.phase, 2.5, 6) + 3 * noise(v / 15.0 + f.phase, 7.5, 7);
    }

    private static int[] axis(double x, double y, double z) {
        if (Math.abs(y) >= Math.abs(x) && Math.abs(y) >= Math.abs(z)) return new int[]{0, y > 0 ? 1 : -1, 0};
        return Math.abs(x) > Math.abs(z) ? new int[]{x > 0 ? 1 : -1, 0, 0} : new int[]{0, 0, z > 0 ? 1 : -1};
    }

    private void plant(Random r) {
        double[] p = new double[6];
        // houses first, on whatever way up the ground is there
        int houses = 5 + r.nextInt(7), placed = 0;
        for (int tries = 0; tries < 600 && placed < houses && !folds.isEmpty(); tries++) {
            Fold f = folds.get(r.nextInt(folds.size()));
            if (f.kind == RIBBON || f.hung || f.half < 18) continue;
            double v = (r.nextDouble() - 0.5) * (f.half * 2 - 20);
            if (!surface(f, 2 + r.nextInt(f.s.length - 4), v, p)) continue;
            if (Math.max(Math.abs(p[4]), Math.hypot(p[3], p[5])) < 0.88) continue;      // flat, upright or upside down
            if (prop(HOUSE, p, 3, r)) placed++;
        }
        // woods on the folds, in clumps
        for (Fold f : folds) {
            if (f.kind == RIBBON || f.hung) continue;
            int count = (int) (f.half * 2 * (f.kind == STACK ? 0.9 : 0.6));
            for (int i = 0; i < count; i++) {
                double v = (r.nextDouble() - 0.5) * f.half * 2;
                int at = 1 + r.nextInt(f.s.length - 2);
                if (!surface(f, at, v, p) || noise(p[0] / 27.0, p[2] / 27.0 + p[1] / 27.0, 8) < -0.1) continue;
                prop(TREE, p, 4 + r.nextInt(6), r);
            }
        }
        // and on the meadow below, and hanging from the meadow above
        for (int i = 0, n = radius * radius / 260; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * radius * 0.95;
            boolean up = r.nextInt(5) < 2;
            p[0] = cx + d * Math.cos(a);
            p[2] = cz + d * Math.sin(a);
            int x = (int) Math.floor(p[0]), z = (int) Math.floor(p[2]);
            if (noise(x / 41.0, z / 41.0, up ? 9 : 10) < 0.05 || depth(x, z) > 0.86) continue;
            p[1] = up ? ceiling(x, z) - 0.5 : ground(x, z) + 1.5;
            p[3] = 0;
            p[4] = up ? -1 : 1;
            p[5] = 0;
            prop(TREE, p, up ? 3 + r.nextInt(7) : 4 + r.nextInt(5), r);
        }
    }

    private boolean prop(int kind, double[] p, int size, Random r) {
        Prop q = new Prop();
        q.kind = kind;
        q.ox = (int) Math.floor(p[0]);
        q.oy = (int) Math.floor(p[1]);
        q.oz = (int) Math.floor(p[2]);
        q.n = axis(p[3], p[4], p[5]);
        q.size = size;
        q.seed = r.nextLong();
        if (q.n[1] != 0) {
            q.t = r.nextBoolean() ? new int[]{1, 0, 0} : new int[]{0, 0, 1};
        } else {
            q.t = q.n[0] != 0 ? new int[]{0, 0, 1} : new int[]{1, 0, 0};     // house ridge runs level
        }
        q.b = new int[]{q.n[1] * q.t[2] - q.n[2] * q.t[1], q.n[2] * q.t[0] - q.n[0] * q.t[2], q.n[0] * q.t[1] - q.n[1] * q.t[0]};
        int reach = kind == HOUSE ? 9 : size + 5;
        q.x0 = q.ox - reach;
        q.x1 = q.ox + reach;
        q.y0 = q.oy - reach;
        q.y1 = q.oy + reach;
        q.z0 = q.oz - reach;
        q.z1 = q.oz + reach;
        for (Prop o : props) {
            double min = o.kind == HOUSE ? 11 : kind == HOUSE ? 11 : 4.5;
            double dx = o.ox - q.ox, dy = o.oy - q.oy, dz = o.oz - q.oz;
            if (dx * dx + dy * dy + dz * dz < min * min) return false;
        }
        props.add(q);
        return true;
    }

    /** Block of a prop at local coordinates: a out from the ground, t and b along it. -1: nothing. */
    private int voxel(Prop q, int x, int y, int z) {
        int dx = x - q.ox, dy = y - q.oy, dz = z - q.oz;
        int a = dx * q.n[0] + dy * q.n[1] + dz * q.n[2];
        int t = dx * q.t[0] + dy * q.t[1] + dz * q.t[2];
        int b = dx * q.b[0] + dy * q.b[1] + dz * q.b[2];
        return q.kind == TREE ? tree(q, x, y, z, a, t, b) : house(q, a, t, b);
    }

    private int tree(Prop q, int x, int y, int z, int a, int t, int b) {
        boolean birch = (q.seed & 3) == 0, side = q.n[1] == 0;
        int len = q.size;
        // a trunk that leaves a wall turns up toward where the sky was, as trees on a slope do
        int bend = side ? Math.max(0, len / 2) : 0;
        int upT = side ? q.t[1] : 0, upB = side ? q.b[1] : 0;
        int out = side ? Math.min(len, bend + 1) : len;
        int climb = side ? len - out + 2 : 0;
        int tipT = upT * climb, tipB = upB * climb;
        if (t == 0 && b == 0 && a >= -1 && a < out) return log(birch, q.n);
        if (side && a == out - 1) {
            int along = t * upT + b * upB;
            if (along > 0 && along <= climb && t == tipT * along / Math.max(1, climb) && b == tipB * along / Math.max(1, climb))
                return log(birch, new int[]{0, 1, 0});
        }
        double ca = a - (side ? out - 0.5 : len - 0.5), ct = t - tipT, cb = b - tipB;
        double rad = 1.8 + len * 0.17 + ((q.seed >>> 8) & 1) * 0.5;
        double d = (ca * ca * 1.5 + ct * ct + cb * cb) / (rad * rad);
        if (d < 1 && (d < 0.55 || hash(x, y, z, 11) < 0.72)) {
            if (birch) return BIRCH_LEAVES;
            if ((q.seed >>> 12 & 7) == 0) return hash(x, y, z, 12) < 0.25 ? FLOWERING : AZALEA;
            return LEAVES;
        }
        return -1;
    }

    private static int log(boolean birch, int[] n) {
        int k = n[0] != 0 ? 0 : n[1] != 0 ? 1 : 2;
        return (birch ? BIRCH_X : LOG_X) + k;
    }

    /** A copied cottage: right shape, nothing in it. 7 by 9, walls 4 high, a gable roof. */
    private int house(Prop q, int a, int t, int b) {
        int at = Math.abs(t), ab = Math.abs(b);
        if (a < -2 || at > 4 || ab > 5) return -1;
        if (at <= 3 && ab <= 4 && a <= 0) return a == 0 ? PLANKS : STONE;               // footing
        int top = 4, ridge = top + 5 - at;
        double hole = hash(q.ox + t, q.oy + a, q.oz + b, 13);
        if (a > top - 1 && a == ridge && ab <= 5) return hole < 0.13 ? -1 : ROOF;
        if (at > 3 || ab > 4) return -1;
        if (a <= top && (at == 3 || ab == 4)) {
            if (at == 3 && ab == 4) return log(false, q.n);
            if (b == -4 && at <= 0 && a <= 2) return AIR;                               // door
            if ((a == 2 || a == 3) && (at == 3 && ab == 2 || ab == 4 && at == 2)) return AIR;   // windows
            return a == top ? log(false, q.t) : hole < 0.05 ? -1 : PLANKS;
        }
        if (ab == 4 && a > top && a < ridge) return PLANKS;                              // gable ends
        if (a == 1 && t == 2 && b == 3) return (q.seed & 1) == 0 ? CHEST : AIR;
        return a <= ridge ? AIR : -1;
    }

    // ------------------------------------------------------------------ columns

    /** Columns of solid sheet and props, without the small plants. out is indexed y - Y0. */
    private void solid(int x, int z, byte[] out, byte[] deep, List<Fold> near, List<Prop> nearProps) {
        java.util.Arrays.fill(out, AIR);
        java.util.Arrays.fill(deep, (byte) -1);
        double du = (x + 0.5 - cx) * ax + (z + 0.5 - cz) * az, dv = -(x + 0.5 - cx) * az + (z + 0.5 - cz) * ax;
        double road = Math.abs(dv - roadV - 9 * noise(du / 37.0, 1.5, 14));
        boolean onRoad = road < 1.6 && hash(x, 0, z, 15) < 0.86;
        int g = ground(x, z), ceil = ceiling(x, z);
        for (int y = Y0; y <= g; y++) put(out, deep, x, y, z, g - y, onRoad, false);
        for (int y = Math.min(Y1, ceil); y <= Math.min(Y1, ceil + 9); y++) put(out, deep, x, y, z, y - ceil, onRoad, false);
        if (ceil >= Y0 && ceil <= Y1 && sun(x, z)) out[ceil - Y0] = LAMP;
        for (Fold f : near) {
            double s = (x + 0.5 - f.cx) * f.ax + (z + 0.5 - f.cz) * f.az;
            double v = -(x + 0.5 - f.cx) * f.az + (z + 0.5 - f.cz) * f.ax;
            if (f.kind == RIBBON) {
                double t = Math.max(0, Math.min(1, (s - f.sMin) / Math.max(1, f.sMax - f.sMin)));
                v -= f.twist * (t - 0.5);
            }
            if (Math.abs(v) > f.half + 6) continue;
            int base = f.hung ? ceil : g, turn = f.hung ? -1 : 1;
            double torn = 3.2 * noise(s / 7.0 + f.phase, v / 9.0, 16);
            double e = rise(f, v + (f.tornLow && v < 0 ? torn : f.tornHigh && v > 0 ? -torn : 0));
            if (e < 0) continue;
            s -= meander(f, v);
            double wide = 0.55 + 0.45 * e, r = f.thick / 2 * (f.kind == RIBBON ? 1 : 0.6 + 0.4 * Math.min(1, e));
            if (s < f.sMin * wide - r - 1 || s > f.sMax * wide + r + 1) continue;
            int n = f.s.length;
            for (int i = 0; i < n - 1; i++) {
                double as = f.s[i] * wide, bs = f.s[i + 1] * wide;
                double rr = i > n - 10 ? r * (0.55 + 0.05 * (n - 1 - i)) : r;          // the free end thins
                if (s < Math.min(as, bs) - rr || s > Math.max(as, bs) + rr) continue;
                double ah = turn * f.h[i] * e, bh = turn * f.h[i + 1] * e, ds = bs - as, dh = bh - ah, l2 = ds * ds + dh * dh;
                int lo = Math.max(f.hung ? g + 8 : Y0, (int) Math.floor(base + Math.min(ah, bh) - rr));
                int hi = Math.min(Y1, (int) Math.ceil(base + Math.max(ah, bh) + rr));
                for (int y = lo; y <= hi; y++) {
                    double ps = s - as, ph = y + 0.5 - base - 0.5 - ah;
                    double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, (ps * ds + ph * dh) / l2));
                    double qs = ps - ds * t, qh = ph - dh * t, dist = Math.sqrt(qs * qs + qh * qh);
                    if (dist > rr) continue;
                    double side = turn * (ds * qh - dh * qs) >= 0 ? 1 : -1;      // mirrored folds keep their turf out
                    int below = (int) Math.floor(rr - side * dist);                     // blocks under the turf face
                    boolean ore = f.hinge[i] && dist < rr * 0.6 && noise(x / 5.0 + y / 7.0, z / 5.0 - y / 6.0, 17) > 0.0;
                    // the bare under face: the meadow's own roots, showing through the rock in patches
                    boolean under = side < 0 && dist > rr - 1.3 && noise(x / 8.0, z / 8.0 + y / 11.0, 31) > -0.2;
                    put(out, deep, x, y, z, below, onRoad, ore);
                    if (under && !ore && deep[y - Y0] == (byte) Math.max(0, below)) out[y - Y0] = ROOTED;
                }
            }
        }
        for (Prop q : nearProps) {
            if (x < q.x0 || x > q.x1 || z < q.z0 || z > q.z1) continue;
            for (int y = Math.max(Y0, q.y0); y <= Math.min(Y1, q.y1); y++) {
                int m = voxel(q, x, y, z);
                if (m < 0) continue;
                int k = y - Y0;
                boolean leaf = m >= LEAVES && m <= FLOWERING;
                if (leaf && out[k] != AIR) continue;
                if (q.kind == TREE && !leaf && deep[k] > 0) continue;
                out[k] = (byte) m;
                deep[k] = (byte) (leaf ? -1 : 0);
            }
        }
    }

    /** The copy set lamps in its upper meadow where it took the sun to be: round clusters, unevenly spread. */
    private boolean sun(int x, int z) {
        int i = Math.floorDiv(x, 30), j = Math.floorDiv(z, 30);
        for (int b = j - 1; b <= j + 1; b++)
            for (int a = i - 1; a <= i + 1; a++) {
                if (hash(a, 1, b, 30) > 0.7) continue;
                double dx = x - (a + hash(a, 2, b, 30)) * 30, dz = z - (b + hash(a, 3, b, 30)) * 30;
                double r = 1.5 + 4 * hash(a, 4, b, 30);
                if (dx * dx + dz * dz < r * r) return true;
            }
        return false;
    }

    private void put(byte[] out, byte[] deep, int x, int y, int z, int below, boolean onRoad, boolean ore) {
        int k = y - Y0;
        below = Math.max(0, Math.min(100, below));
        if (below <= deep[k] && !ore) return;          // where sheets cross, the inside wins and they weld
        deep[k] = (byte) below;
        byte m;
        if (ore && below > 0) {
            double pick = hash(x, y, z, 18);
            m = pick < 0.34 ? GOLD : pick < 0.66 ? QUARTZ : pick < 0.675 ? RAW_GOLD : pick < 0.72 ? GLOWSTONE : CALCITE;
        } else if (below == 0) {
            m = onRoad ? PATH : noise(x / 9.0, z / 9.0 + y / 9.0, 19) > 0.22 ? MOSS : GRASS;
        } else if (below <= 2) {
            m = DIRT;
        } else {
            // strata follow the sheet, so a torn end shows how the ground was rolled
            int band = (int) Math.floor((below + 1.4 * noise(x / 23.0, z / 23.0, 20)) / 1.0);
            m = band <= 3 ? STONE : band == 4 ? CALCITE : band <= 6 ? GRANITE : band == 7 ? TUFF : ANDESITE;
        }
        out[k] = m;
    }

    private static boolean turf(byte m) { return m == GRASS || m == MOSS; }

    /**
     * The finished columns of the 16 by 16 chunk at x0, z0: out[(z - z0) * 16 + (x - x0)][y - Y0]. Columns
     * outside the patch are null.
     */
    public byte[][] chunk(int x0, int z0) {
        List<Fold> near = new ArrayList<>();
        for (Fold f : folds)
            if (Math.abs(f.cx - x0 - 8) < f.reach && Math.abs(f.cz - z0 - 8) < f.reach) near.add(f);
        List<Prop> nearProps = new ArrayList<>();
        for (Prop q : props)
            if (q.x1 >= x0 - 1 && q.x0 <= x0 + 16 && q.z1 >= z0 - 1 && q.z0 <= z0 + 16) nearProps.add(q);
        byte[][] raw = new byte[18 * 18][H];
        byte[] deep = new byte[H];
        for (int j = 0; j < 18; j++)
            for (int i = 0; i < 18; i++) solid(x0 + i - 1, z0 + j - 1, raw[j * 18 + i], deep, near, nearProps);
        byte[][] out = new byte[256][];
        for (int j = 0; j < 16; j++)
            for (int i = 0; i < 16; i++) {
                int x = x0 + i, z = z0 + j;
                if (depth(x, z) >= 1) continue;
                byte[] col = raw[(j + 1) * 18 + i + 1].clone();
                decorate(x, z, col, raw, (j + 1) * 18 + i + 1);
                out[j * 16 + i] = col;
            }
        return out;
    }

    private void decorate(int x, int z, byte[] col, byte[][] raw, int at) {
        byte[] me = raw[at];
        double du = (x + 0.5 - cx) * ax + (z + 0.5 - cz) * az, dv = -(x + 0.5 - cx) * az + (z + 0.5 - cz) * ax;
        double fence = dv - roadV - 9 * noise(du / 37.0, 1.5, 14) - 3.2;
        double lush = noise(x / 21.0, z / 21.0, 21);
        for (int k = 1; k < H - 1; k++) {
            if (me[k] != AIR) continue;
            double roll = hash(x, k, z, 22);
            byte below = me[k - 1], above = me[k + 1];
            if (turf(below)) {                                   // things that stand on the turf
                // the copied road kept its lamp posts, wherever the road now goes
                if (Math.abs(fence) < 0.7 && Math.floorMod((int) Math.floor(du), 15) == 0 && k + 2 < H
                        && me[k + 1] == AIR && me[k + 2] == AIR && hash(x, k, z, 32) < 0.8) {
                    col[k] = col[k + 1] = FENCE;
                    col[k + 2] = LAMP;
                    k += 2;
                    continue;
                }
                if (Math.abs(fence) < 0.5 && hash(x, k, z, 23) < 0.8) col[k] = FENCE;
                else if (roll < 0.10 + 0.14 * Math.max(0, lush)) col[k] = TUFT;
                else if (roll < 0.14 + 0.16 * Math.max(0, lush)) col[k] = FERN;
                else if (roll > 0.955 - 0.08 * Math.max(0, noise(x / 8.0, z / 8.0, 24))) {
                    double which = noise(x / 29.0, z / 29.0, 25);
                    col[k] = which < -0.15 ? CORNFLOWER : which > 0.15 ? DANDELION : DAISY;
                }
                continue;
            }
            if (below == PATH) continue;
            if (turf(above) || above == DIRT || above == ROOTED) {                  // things that hang from an underside
                double clump = Math.max(0, noise(x / 17.0, z / 17.0, 33) + 0.15);     // thickets, and bare stretches
                if (roll < 0.04 * clump * clump) {
                    int len = 2 + (int) (hash(x, k, z, 26) * 11);
                    for (int d = 0; d < len && k - d > 0 && me[k - d] == AIR && me[k - d - 1] == AIR; d++) {
                        boolean tip = d == len - 1 || k - d - 2 < 0 || me[k - d - 2] != AIR;
                        boolean fruit = hash(x, k - d, z, 27) < 0.3;
                        col[k - d] = tip ? (fruit ? CAVE_TIP_BERRIES : CAVE_TIP) : fruit ? CAVE_VINE_BERRIES : CAVE_VINE;
                        if (tip) break;
                    }
                } else if (roll < (k + Y0 < ceiling(x, z) - 3 ? 0.016 : 0.003) && col[k] == AIR) col[k] = LAMP;      // under folds, rarely above
                else if (roll < 0.16 && col[k] == AIR) col[k] = HANG_ROOTS;
                else if (roll > 0.9975 && col[k] == AIR) col[k] = SPORE_BLOSSOM;
                continue;
            }
            // vines down the walls, in streaks: the way up
            if (col[k] == AIR) {
                int[] step = {-18, 18, 1, -1};                   // north, south, east, west neighbours
                for (int d = 0; d < 4; d++) {
                    byte m = raw[at + step[d]][k];
                    if (m != MOSS && m != GRASS && m != DIRT) continue;
                    int along = d < 2 ? x : z;
                    if (noise(along / 3.1, (d < 2 ? z : x) / 19.0, 28) > 0.12) col[k] = (byte) (VINE_NORTH + d);
                    break;
                }
            }
        }
        // let vine streaks hang a little past the wall
        for (int k = H - 2; k > 0; k--)
            if (col[k] == AIR && col[k + 1] >= VINE_NORTH && col[k + 1] <= VINE_WEST && hash(x, k, z, 29) < 0.7) col[k] = col[k + 1];
    }

    // ------------------------------------------------------------------ noise

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private double hash(int x, int y, int z, int salt) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xD1B54A32D192ED03L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x2545F4914F6CDD1DL;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
    }

    /** Value noise in about -1..1. */
    private double noise(double x, double z, int salt) {
        int i = (int) Math.floor(x), j = (int) Math.floor(z);
        double fx = smooth(x - i), fz = smooth(z - j);
        double a = hash(i, 0, j, salt), b = hash(i + 1, 0, j, salt), c = hash(i, 0, j + 1, salt), d = hash(i + 1, 0, j + 1, salt);
        return ((a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + d * fx) * fz) * 2 - 1;
    }
}
