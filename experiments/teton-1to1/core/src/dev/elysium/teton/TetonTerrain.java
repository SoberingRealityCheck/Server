package dev.elysium.teton;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns elevation plus detail into blocks. Thread safe and deterministic.
 *
 * <p>Block (x,z) samples the elevation at its centre. Every column is solid up to surfaceY, so there
 * are no holes; cover (snow, dirt) is made thicker than the drop to the lowest neighbour.
 */
public final class TetonTerrain {
    private static final int MAX_COLUMNS = 16384;
    private static final double TREELINE_M = Forest.TREELINE_M, SNOWLINE_M = 3200;
    private static final int[] SHORE_REACH = {4, 12, 32, 80};
    private static final int[] SHORE_DEPTH = {1, 3, 7, 14, 24};

    private static final byte AIR = (byte) Material.AIR.ordinal();
    private static final byte ROCK = (byte) Material.ROCK.ordinal();
    private static final byte SNOW = (byte) Material.SNOW.ordinal();
    private static final byte GRASS = (byte) Material.GRASS.ordinal();
    private static final byte DIRT = (byte) Material.DIRT.ordinal();
    private static final byte WATER = (byte) Material.WATER.ordinal();
    private static final byte LEAVES = (byte) Material.LEAVES.ordinal();
    private static final Material[] MATERIALS = Material.values();

    /** Cached 16x16 block column. */
    private static final class Column {
        final int[] surface = new int[256];
        final int[] water = new int[256];
        final byte[] cover = new byte[256];
        final int[] thickness = new int[256]; // blocks of cover, counted down from the surface
        final int[] canopy = new int[256]; // top tree block, or Integer.MIN_VALUE
        final int[] crown = new int[256]; // lowest height with foliage, or Integer.MAX_VALUE
        final int[] trunk = new int[256]; // top log of a trunk standing here, or Integer.MIN_VALUE
        List<Forest.Tree> trees = List.of();
        int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE, solidRockTop = Integer.MAX_VALUE;
    }

    private final Elevation elevation;
    private final Detail detail;
    private final ConcurrentHashMap<Long, Column> columns = new ConcurrentHashMap<>();

    private final Forest forest;

    public TetonTerrain(Elevation elevation, Detail detail) {
        this(elevation, detail, null);
    }

    /** With a seed, conifer forest grows on the ground; with null there are no trees. */
    public TetonTerrain(Elevation elevation, Detail detail, Long forestSeed) {
        this.forest = forestSeed == null ? null : new Forest(elevation, forestSeed);
        this.elevation = elevation;
        this.detail = detail;
    }

    public int surfaceY(int x, int z) {
        Column c = columns.get(key(x >> 4, z >> 4));
        if (c != null) return c.surface[(z & 15) << 4 | (x & 15)];
        return surfaceY(x, z, 1);
    }

    /**
     * Surface for a coarse cell whose north-west block is (x,z) and which is footprint blocks wide,
     * sampled at the cell centre. Not cached.
     */
    public int surfaceY(int x, int z, int footprint) {
        double px = x + footprint * 0.5, pz = z + footprint * 0.5;
        double h = elevation.height(px, pz);
        if (elevation.water(px, pz)) return floor(h) - waterDepth(px, pz);
        double dx = elevation.height(px + 2, pz) - elevation.height(px - 2, pz);
        double dz = elevation.height(px, pz + 2) - elevation.height(px, pz - 2);
        return floor(land(px, pz, h, Math.sqrt(dx * dx + dz * dz) / 4, footprint));
    }

    /** Top water block, or Integer.MIN_VALUE if dry. */
    public int waterY(int x, int z) {
        Column c = columns.get(key(x >> 4, z >> 4));
        if (c != null) return c.water[(z & 15) << 4 | (x & 15)];
        double px = x + 0.5, pz = z + 0.5;
        return elevation.water(px, pz) ? floor(elevation.height(px, pz)) : Integer.MIN_VALUE;
    }

    /** surfaceY must be this column's own {@link #surfaceY(int, int)} for consistent results. */
    public Material material(int x, int y, int z, int surfaceY) {
        Column c = column(x >> 4, z >> 4);
        int i = (z & 15) << 4 | (x & 15);
        return MATERIALS[block(y, surfaceY, c.water[i], c.cover[i], c.thickness[i])];
    }

    /** Highest tree block over (x,z), or Integer.MIN_VALUE where no tree covers it. */
    public int canopyY(int x, int z) {
        return forest == null ? Integer.MIN_VALUE : column(x >> 4, z >> 4).canopy[(z & 15) << 4 | (x & 15)];
    }

    /** Where a tree's foliage starts over (x,z), its trunk's column included, or Integer.MAX_VALUE where there is none. */
    public int crownY(int x, int z) {
        return forest == null ? Integer.MAX_VALUE : column(x >> 4, z >> 4).crown[(z & 15) << 4 | (x & 15)];
    }

    /** Top of the trunk standing at (x,z), or Integer.MIN_VALUE. */
    public int trunkY(int x, int z) {
        return forest == null ? Integer.MIN_VALUE : column(x >> 4, z >> 4).trunk[(z & 15) << 4 | (x & 15)];
    }

    /** Share of ground under forest around a point, for views too coarse to hold single trees. */
    public double forestDensity(double x, double z) {
        return forest == null ? 0 : forest.density(x, z);
    }

    /** Fills 4096 Material ordinals, index (y&lt;&lt;8)|(z&lt;&lt;4)|x. */
    public void fillCube(int cubeX, int cubeY, int cubeZ, byte[] out) {
        Column c = column(cubeX, cubeZ);
        int y0 = cubeY << 4;
        if (y0 > c.highest) {
            Arrays.fill(out, 0, 4096, AIR);
            return;
        }
        if (y0 + 15 <= c.solidRockTop) {
            Arrays.fill(out, 0, 4096, ROCK);
            return;
        }
        for (int i = 0; i < 256; i++) {
            int surface = c.surface[i], water = c.water[i], thickness = c.thickness[i];
            byte cover = c.cover[i];
            for (int dy = 0; dy < 16; dy++) {
                out[dy << 8 | i] = block(y0 + dy, surface, water, cover, thickness);
            }
        }
        for (Forest.Tree tree : c.trees) plant(tree, cubeX << 4, y0, cubeZ << 4, out);
    }

    /** Writes the part of a tree inside the cube, into air only; trunks replace other trees' leaves. */
    private static void plant(Forest.Tree tree, int x0, int y0, int z0, byte[] out) {
        int reach = Forest.REACH;
        for (int y = Math.max(y0, tree.base() + 1); y <= Math.min(y0 + 15, tree.top()); y++) {
            for (int z = Math.max(z0, tree.z() - reach); z <= Math.min(z0 + 15, tree.z() + reach); z++) {
                for (int x = Math.max(x0, tree.x() - reach); x <= Math.min(x0 + 15, tree.x() + reach); x++) {
                    Material m = tree.at(x, y, z);
                    if (m == null) continue;
                    int i = (y - y0) << 8 | (z - z0) << 4 | (x - x0);
                    if (out[i] == AIR || (m == Material.LOG && out[i] == LEAVES)) out[i] = (byte) m.ordinal();
                }
            }
        }
    }

    /** Lowest solid surface block in the cube column. */
    public int lowestSurface(int cubeX, int cubeZ) {
        return column(cubeX, cubeZ).lowest;
    }

    /** Highest non-air block in the cube column (ground or water). */
    public int highestSurface(int cubeX, int cubeZ) {
        return column(cubeX, cubeZ).highest;
    }

    private static byte block(int y, int surface, int water, byte cover, int thickness) {
        if (y > surface) return y <= water ? WATER : AIR;
        int depth = surface - y;
        if (depth >= thickness) return ROCK;
        return cover == GRASS && depth > 0 ? DIRT : cover;
    }

    private static long key(int cubeX, int cubeZ) {
        return (long) cubeX << 32 | (cubeZ & 0xffffffffL);
    }

    private Column column(int cubeX, int cubeZ) {
        long key = key(cubeX, cubeZ);
        Column c = columns.get(key);
        if (c != null) return c;
        c = build(cubeX << 4, cubeZ << 4);
        if (columns.size() >= MAX_COLUMNS) {
            int drop = MAX_COLUMNS / 4;
            for (var it = columns.keySet().iterator(); drop > 0 && it.hasNext(); drop--) {
                it.next();
                it.remove();
            }
        }
        Column raced = columns.putIfAbsent(key, c);
        return raced != null ? raced : c;
    }

    private Column build(int x0, int z0) {
        // Raw heights with a margin of 3: 1 for neighbours, 2 for the slope stencil.
        final int n = 22;
        double[] raw = new double[n * n];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                raw[j * n + i] = elevation.height(x0 + i - 3 + 0.5, z0 + j - 3 + 0.5);
            }
        }
        // Final ground for the column plus a 1 block ring.
        double[] ground = new double[18 * 18];
        for (int j = 0; j < 18; j++) {
            for (int i = 0; i < 18; i++) {
                int r = (j + 2) * n + i + 2;
                double px = x0 + i - 1 + 0.5, pz = z0 + j - 1 + 0.5;
                if (elevation.water(px, pz)) {
                    ground[j * 18 + i] = floor(raw[r]) - waterDepth(px, pz);
                } else {
                    double dx = raw[r + 2] - raw[r - 2], dz = raw[r + 2 * n] - raw[r - 2 * n];
                    ground[j * 18 + i] = land(px, pz, raw[r], Math.sqrt(dx * dx + dz * dz) / 4, 1);
                }
            }
        }
        Column c = new Column();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = z << 4 | x, g = (z + 1) * 18 + x + 1;
                double px = x0 + x + 0.5, pz = z0 + z + 0.5;
                int surface = floor(ground[g]);
                double low = Math.min(Math.min(ground[g - 1], ground[g + 1]), Math.min(ground[g - 18], ground[g + 18]));
                int drop = Math.max(0, surface - floor(low));
                int water = elevation.water(px, pz) ? floor(raw[(z + 3) * n + x + 3]) : Integer.MIN_VALUE;
                c.surface[i] = surface;
                c.water[i] = water;
                if (water != Integer.MIN_VALUE) {
                    c.cover[i] = DIRT;
                    c.thickness[i] = drop + 3;
                } else {
                    cover(c, i, px, pz, ground[g], (ground[g + 1] - ground[g - 1]) / 2,
                            (ground[g + 18] - ground[g - 18]) / 2, drop);
                }
                c.lowest = Math.min(c.lowest, surface);
                c.highest = Math.max(c.highest, Math.max(surface, water));
                c.solidRockTop = Math.min(c.solidRockTop, surface - c.thickness[i]);
            }
        }
        if (forest != null) grow(c, x0, z0);
        return c;
    }

    private void grow(Column c, int x0, int z0) {
        Arrays.fill(c.canopy, Integer.MIN_VALUE);
        Arrays.fill(c.crown, Integer.MAX_VALUE);
        Arrays.fill(c.trunk, Integer.MIN_VALUE);
        c.trees = forest.near(x0, z0, (x, z) -> surfaceY(x, z, 1));
        for (Forest.Tree tree : c.trees) {
            for (int z = Math.max(z0, tree.z() - Forest.REACH); z <= Math.min(z0 + 15, tree.z() + Forest.REACH); z++) {
                for (int x = Math.max(x0, tree.x() - Forest.REACH); x <= Math.min(x0 + 15, tree.x() + Forest.REACH); x++) {
                    int i = (z - z0) << 4 | (x - x0);
                    if (x == tree.x() && z == tree.z()) {
                        c.trunk[i] = tree.top();
                        if (!tree.snag()) c.crown[i] = Math.min(c.crown[i], tree.base() + tree.crownBase());
                    } else {
                        for (int y = tree.base() + tree.crownBase(); y < Math.min(tree.top() + 1, c.crown[i]); y++) {
                            if (tree.at(x, y, z) != null) c.crown[i] = y;
                        }
                    }
                    for (int y = tree.top(); y > Math.max(tree.base(), c.canopy[i]); y--) {
                        if (tree.at(x, y, z) == null) continue;
                        c.canopy[i] = y;
                        c.highest = Math.max(c.highest, y);
                        break;
                    }
                }
            }
        }
    }

    private static void cover(Column c, int i, double x, double z, double h, double dx, double dz, int drop) {
        double slope = Math.sqrt(dx * dx + dz * dz);
        double patch = TerrainNoise.value(x / 9, z / 9, 101);
        double broad = TerrainNoise.value(x / 170, z / 170, 102);
        // z grows southward, so height rising with z means the face looks north and holds snow lower.
        double north = slope > 0 ? dz / slope * Math.min(1, slope) : 0;
        double snowLine = SNOWLINE_M + 140 * broad + 35 * patch - 130 * north;
        if (h > snowLine && slope < 1.15 + 0.25 * patch) {
            c.cover[i] = SNOW;
            c.thickness[i] = Math.max(slope < 0.6 ? 4 : 3, drop + 2);
        } else if (h < TREELINE_M + 80 * broad + 30 * patch && slope < 0.8 + 0.15 * patch) {
            c.cover[i] = GRASS;
            c.thickness[i] = Math.max(4, drop + 2);
        } else {
            c.cover[i] = ROCK;
            c.thickness[i] = 0;
        }
    }

    /** Dry ground height: elevation plus detail, never spilling below adjacent water. */
    private double land(double px, double pz, double h, double slope, int footprint) {
        double y = h + detail.offset(px, pz, slope, h, footprint);
        int reach = Math.max(6, footprint);
        for (int k = 0; k < 4; k++) {
            double nx = px + (k == 0 ? reach : k == 1 ? -reach : 0);
            double nz = pz + (k == 2 ? reach : k == 3 ? -reach : 0);
            if (elevation.water(nx, nz)) {
                double level = floor(elevation.height(nx, nz));
                if (h >= level - 1) y = Math.max(y, level);
            }
        }
        return y;
    }

    /** Invented bathymetry: deeper the farther the nearest shore is. */
    private int waterDepth(double px, double pz) {
        for (int i = 0; i < SHORE_REACH.length; i++) {
            int r = SHORE_REACH[i];
            if (!elevation.water(px + r, pz) || !elevation.water(px - r, pz)
                    || !elevation.water(px, pz + r) || !elevation.water(px, pz - r)) {
                return SHORE_DEPTH[i];
            }
        }
        return SHORE_DEPTH[SHORE_REACH.length];
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
