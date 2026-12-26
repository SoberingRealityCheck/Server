package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Big smooth mountains. At 15 m per block a real 600 m mountain is some 40 blocks, so a few real summits are picked
 * (one per grid cell at most, which ones by world seed) and each is raised into a mountain of its own: half the real
 * terrain around it widened "zoom" times, half a cone, stretched along a regional grain, with spurs. Near summits are
 * joined by sagging ridges. Rivers and creeks keep their beds: the mountain fades to nothing toward them.
 *
 * Off unless a region has a "massif" block. A mountain belongs to the region its summit stands in and runs on across
 * the border, so no seam shows where the settings end.
 */
final class Massifs {
    private record Settings(double zoomLo, double zoomHi, double radiusLo, double radiusHi, double heightLo, double heightHi,
                            double treeLo, double treeHi, double floorLo, double floorHi, double prominence, double spacing, double crags,
                            boolean meadows, boolean crest, double snow, BlockState[] rock) {}
    /** One mountain. "low" and "span" scale the real terrain around the summit to 0..1. */
    private record Summit(Settings s, double x, double z, double score, double zoom, double radius, double height,
                          double cos, double sin, double stretch, int big, int small, double phase1, double phase2,
                          double low, double span) {}
    private record Ridge(double x0, double z0, double h0, double x1, double z1, double h1, double width, boolean crest) {}
    private record Cell(Summit summit) {}

    /** Summit grid in blocks. The same for every region, so that neighbours at a border thin each other. */
    private static final int GRID = 640;
    private static final int SCAN = 32, RING = 320, CREEK_TILE = 128, CREEK_STEP = 4, CREEK_N = CREEK_TILE / CREEK_STEP + 1;
    private static final double CREEK_REACH = 320, REACH_RADII = 1.7;

    /** Blocks to the nearest river channel edge (capped by the caller at some hundreds). */
    interface RiverDistance { double at(double x, double z); }

    private final Atlas atlas;
    private final RiverDistance river, stream;
    private final Map<Integer, Settings> byIndex = new HashMap<>();
    private final ConcurrentHashMap<Long, Cell> cells = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Cell> chosen = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Ridge[]> ridges = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, float[]> creeks = new ConcurrentHashMap<>();
    // the slow fields, kept on coarse lattices and read back bilinearly: mountains every 4 blocks, the calmed
    // ground every 16. Both change over tens of blocks at the sharpest, and each is a pure function of position.
    private final ConcurrentHashMap<Long, float[]> mountains = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, float[]> grounds = new ConcurrentHashMap<>();
    private static final int TILE_CELLS = 16;
    private static final double BENCH = 7;
    // lakes are carved after the ground is raised, and would cut a mountain standing on one into a wall
    private final ConcurrentHashMap<Long, float[]> shores = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Boolean> wet = new ConcurrentHashMap<>();
    private static final int WET_STEP = 32, WET_REACH = 7;

    private int span = 3;

    Massifs(Atlas atlas, RiverDistance river, RiverDistance stream) {
        this.atlas = atlas;
        this.river = river;
        this.stream = stream;
    }

    /** Switches massifs on for a region index if its settings have a "massif" block. */
    void add(int index, JsonObject region) {
        if (!region.has("massif") || !region.get("massif").isJsonObject()) return;
        JsonObject o = region.getAsJsonObject("massif");
        double[] zoom = range(o, "zoom", 3, 4), radius = range(o, "radius", 230, 460), height = range(o, "height", 150, 300),
                tree = range(o, "tree_line", 160, 220), floor = range(o, "floor", 60, 150);
        // one knob for the size of the whole range, so it can be turned down if the base terrain gets taller
        double k = o.has("scale") ? o.get("scale").getAsDouble() : 1;
        for (int i = 0; i < 2; i++) { radius[i] *= k; height[i] *= k; tree[i] *= k; floor[i] *= k; }
        BlockState[] rock = new BlockState[0];
        if (o.has("rock")) {
            JsonArray names = o.getAsJsonArray("rock");
            rock = new BlockState[names.size()];
            for (int i = 0; i < rock.length; i++)
                rock[i] = BuiltInRegistries.BLOCK.getValue(Identifier.parse(names.get(i).getAsString())).defaultBlockState();
        }
        if (atlas.creeks != null) atlas.creeks.raised = (x, z) -> rise(x + 0.5, z + 0.5);
        span = Math.max(span, (int) Math.ceil(REACH_RADII * radius[1] * 1.9 / GRID));
        byIndex.put(index, new Settings(zoom[0], zoom[1], radius[0], radius[1], height[0], height[1], tree[0], tree[1],
                floor[0], floor[1], o.has("prominence") ? o.get("prominence").getAsDouble() : 4,
                o.has("spacing") ? k * o.get("spacing").getAsDouble() : 0.75 * GRID,
                o.has("crags") ? k * o.get("crags").getAsDouble() : 0,
                !o.has("meadows") || o.get("meadows").getAsBoolean(),
                o.has("crest") && o.get("crest").getAsBoolean(), o.has("snow_line") ? k * o.get("snow_line").getAsDouble() : 1e9, rock));
    }

    private static double[] range(JsonObject o, String key, double lo, double hi) {
        if (!o.has(key)) return new double[]{lo, hi};
        if (!o.get(key).isJsonArray()) return new double[]{o.get(key).getAsDouble(), o.get(key).getAsDouble()};
        JsonArray a = o.getAsJsonArray(key);
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble()};
    }

    /**
     * The ground at a column. h is the atlas ground, shaped is h with the region's smaller landforms on it, and open is
     * 0 where nothing may be raised (cities, sites).
     */
    double raise(double x, double z, double h, double shaped, double open) {
        if (byIndex.isEmpty() || open <= 0) return shaped;
        double up = mountain(x, z)[0] * open;
        // the ground between mountains is calmed: real small relief and the region's small hills mostly give way, so
        // that basins read wide and flat. Never toward water, whose baked levels the ground has to keep meeting.
        double[] ground = read(grounds, x, z, 16, 2, this::ground);
        double calm = ground[0] * open;
        if (calm > 0) calm *= smooth((river.at(x, z) - 15) / 90) * smooth((creek(x, z) - 4) / 40)
                * smooth((read(shores, x, z, 16, 1, this::shore)[0] - 40) / 90);
        if (up <= 0 && calm <= 0) return shaped;
        double flat = ground[1];
        double out = h + (flat - h) * 0.9 * calm + (shaped - h) * (1 - 0.7 * Math.max(calm, smooth(up / 60))) + up;
        // Gentle ground stepping a block at a time draws its own contour lines. Basin floors are gathered into broad
        // level benches with a short bank between, their edges wandering; the mountain's foot gets a block of roughness.
        double level = calm * (1 - smooth(up / 25));
        if (level > 0) {
            double u = (out + 2 * noise(x, z, 240, 118)) / BENCH, step = Math.floor(u);
            double benched = BENCH * (step + smooth((u - step - 0.7) / 0.3)) + 0.5;
            out += (benched - out) * level;
        }
        out += 0.6 * noise(x, z, 6, 123) * smooth(up / 40);
        double knee = atlas.topY() - 60;
        if (out > knee) out = knee + 55 * Math.tanh((out - knee) / 55);
        return out;
    }

    /** {share of mountain regions around, level the basin floor tends to} */
    private double[] ground(double x, double z) {
        // the level is found even where the share is nothing: these are interpolated, and a zero there once cut a
        // straight trench 30 blocks deep along the edge of mountain country
        double flat = 0;
        for (int k = 0; k < 12; k++) {
            double d = k < 6 ? 70 : 150, t = k * Math.PI / 3 + (k < 6 ? 0 : Math.PI / 6);
            flat += atlas.heightOrOcean(x + d * Math.cos(t), z + d * Math.sin(t)) / 12;
        }
        return new double[]{share(x, z), Math.max(atlas.seaLevelY + 2, flat)};
    }

    /** Blocks to the nearest open water, to the nearest 32-block sample, capped at 224. */
    private double[] shore(double x, double z) {
        int cx = Math.floorDiv((int) Math.floor(x), WET_STEP), cz = Math.floorDiv((int) Math.floor(z), WET_STEP);
        double best = WET_STEP * WET_REACH;
        for (int i = cx - WET_REACH; i <= cx + WET_REACH; i++)
            for (int j = cz - WET_REACH; j <= cz + WET_REACH; j++) {
                double d = Math.hypot(x - i * (double) WET_STEP, z - j * (double) WET_STEP);
                if (d < best && wetAt(i, j)) best = d;
            }
        return new double[]{best};
    }

    private boolean wetAt(int i, int j) {
        Boolean known = wet.get(key(i, j));
        if (known != null) return known;
        double x = i * (double) WET_STEP + 0.5, z = j * (double) WET_STEP + 0.5;
        boolean is = atlas.water != null && atlas.water.column(x, z, atlas.ground(x, z)).wet();
        if (wet.size() > 400_000) wet.clear();
        wet.put(key(i, j), is);
        return is;
    }

    private interface Field { double[] at(double x, double z); }

    /** A field read bilinearly from a lattice that is filled a tile at a time. */
    private static double[] read(ConcurrentHashMap<Long, float[]> tiles, double x, double z, int step, int channels, Field field) {
        int size = TILE_CELLS * step, n = TILE_CELLS + 1;
        int tx = Math.floorDiv((int) Math.floor(x), size), tz = Math.floorDiv((int) Math.floor(z), size);
        long key = key(tx, tz);
        float[] t = tiles.get(key);
        if (t == null) {
            t = new float[n * n * channels];
            for (int j = 0; j < n; j++)
                for (int i = 0; i < n; i++) {
                    double[] v = field.at(tx * (double) size + i * step, tz * (double) size + j * step);
                    for (int c = 0; c < channels; c++) t[(j * n + i) * channels + c] = (float) v[c];
                }
            if (tiles.size() > 4096) tiles.clear();
            tiles.put(key, t);
        }
        double u = (x - tx * (double) size) / step, v = (z - tz * (double) size) / step;
        int i = Math.min(TILE_CELLS - 1, (int) u), j = Math.min(TILE_CELLS - 1, (int) v);
        double fu = u - i, fv = v - j;
        double[] out = new double[channels];
        for (int c = 0; c < channels; c++) {
            int k = (j * n + i) * channels + c;
            out[c] = lerp(lerp(t[k], t[k + channels], fu), lerp(t[k + n * channels], t[k + (n + 1) * channels], fu), fv);
        }
        return out;
    }

    /** Blocks of a column's height that are mountain raised here, and so say nothing about its real altitude. */
    double rise(double x, double z) { return byIndex.isEmpty() ? 0 : mountain(x, z)[0]; }

    /** How much of the ground around a column belongs to regions with mountains, 0..1, changing over 200 blocks. */
    private double share(double x, double z) {
        double n = 0;
        for (int a = -1; a <= 1; a++)
            for (int b = -1; b <= 1; b++)
                if (byIndex.containsKey(atlas.regions.at((int) x + 90 * a, (int) z + 90 * b))) n += 1.0 / 9;
        return n;
    }

    /** {height the mountains add here, after water has had its say; tree line; floor half-width} */
    private double[] mountain(double x, double z) {
        return read(mountains, x, z, 4, 3, this::mountainExact);
    }

    private double[] mountainExact(double x, double z) {
        double best = 0, top = 0, tree = 0;
        Settings s = null;
        int cx = Math.floorDiv((int) Math.floor(x), GRID), cz = Math.floorDiv((int) Math.floor(z), GRID);
        for (int i = cx - span; i <= cx + span; i++)
            for (int j = cz - span; j <= cz + span; j++) {
                Summit p = summit(i, j);
                if (p != null) {
                    double v = massif(p, x, z);
                    if (v > top) { top = v; s = p.s; }
                    best = join(best, v);
                }
                for (Ridge r : ridges(i, j)) {
                    double v = ridge(r, x, z);
                    if (v > top) { top = v; Summit q = summit(i, j); s = q.s; }
                    best = join(best, v);
                }
            }
        if (best <= 0) return new double[]{0, 190, 100};
        // broad buttresses and gullies across the whole flank, so that no face is one plane
        best *= 1 + (0.06 * noise(x, z, 300, 103) + 0.02 * noise(x, z, 140, 104)) * smooth(best / 90);
        tree = lerp(s.treeLo, s.treeHi, unit(x, z, 260, 90));
        // ribs and gullies high up, where no forest hides the face: a summit is never one smooth sheet
        double high = smooth((best - 70) / 60);
        if (high > 0) best += high * (22 * (0.45 - Math.abs(noise(x, z, 85, 120))) + 7 * noise(x, z, 31, 121));
        // a broad range needs big crests too, or its skyline is one dome: ridged noise, sharp along its zero lines
        if (s.crags > 0) {
            double crest = 0.5 - Math.abs(noise(x, z, 330, 124)) + 0.35 * (0.5 - Math.abs(noise(x, z, 140, 125)));
            best += smooth((best - 90) / 150) * s.crags * crest;
        }
        // the basin floor: rivers keep a wide flat, creeks a narrow one, and the sides climb away from both
        double floor = lerp(s.floorLo, s.floorHi, unit(x, z, 300, 91));
        double warp = 45 * noise(x, z, 350, 92) + 20 * noise(x, z, 130, 93);
        double dr = river.at(x, z) + warp;
        double cut = smooth((dr - floor) / (s.crest ? 90 + 0.5 * best : 170));
        double dc = creek(x, z);
        cut = Math.min(cut, smooth((dc - 6) / (30 + (s.crest ? 0.6 : 0.3) * best)));
        // small streams too: their carving would otherwise leave a slot through the mountain
        cut = Math.min(cut, smooth((stream.at(x, z) - 8 + 0.3 * warp) / (30 + (s.crest ? 0.6 : 0.4) * best)));
        double lake = read(shores, x, z, 16, 1, this::shore)[0];
        cut = Math.min(cut, smooth((lake - 40 + 0.4 * warp) / (60 + 0.5 * best)));
        return new double[]{best * cut, tree, floor};
    }

    /** The larger of two heights, rounded over where they are close. */
    private static double join(double a, double b) {
        double k = 0.5 * Math.min(Math.min(a, b), 60);
        if (k <= 0) return Math.max(a, b);
        double near = Math.max(0, k - Math.abs(a - b));
        return Math.max(a, b) + near * near / (4 * k);
    }

    private double massif(Summit p, double x, double z) {
        double far = REACH_RADII * p.radius * p.stretch;
        if (Math.abs(x - p.x) >= far || Math.abs(z - p.z) >= far) return 0;
        // one gentle warp bends the whole mountain; anything sharper folds its contours into thin lips
        double dx = x - p.x + 26 * noise(x, z, 420, 94) + 6 * noise(x, z, 170, 95);
        double dz = z - p.z + 26 * noise(x, z, 420, 105) + 6 * noise(x, z, 170, 106);
        double a = dx * p.cos + dz * p.sin, b = -dx * p.sin + dz * p.cos;
        if (p.s.crest) return crest(p, x, z, a, b);
        double plain = Math.hypot(a / p.stretch, b) / p.radius;
        if (plain >= REACH_RADII) return 0;
        double th = Math.atan2(b, a / p.stretch);
        double spur = 0.2 * Math.sin(p.big * th + p.phase1) + 0.07 * Math.sin(p.small * th + p.phase2);
        double r = Math.hypot(a / p.stretch, b * Math.pow(p.stretch, 0.4)) / p.radius * (1 - spur * smooth(Math.hypot(a, b) / (0.5 * p.radius)));
        if (r >= 1) return 0;
        double cone = Math.pow(1 - Math.max(0, Math.sqrt(r * r + 0.03) - 0.17), 1.35), dome = smooth(1 - r);
        // soft at both ends: a hard clamp leaves a crease along a real contour
        double t = Math.max(0, (atlas.heightOrOcean(p.x + dx / p.zoom, p.z + dz / p.zoom) - p.low) / p.span);
        double real = 1.1 * Math.tanh(t * t / (t + 0.2) / 1.1);
        double shape = 0.7 * (0.45 * cone + 0.55 * dome) + 0.3 * real * smooth((1 - r) / 0.6);
        // a broken summit block standing off centre, so the top is a peak and never a table
        double hx = a / p.radius - 0.09 * Math.cos(p.phase1), hz = b / p.radius - 0.09 * Math.sin(p.phase1);
        double horn = Math.max(0, 1 - Math.hypot(hx, hz) / 0.34);
        shape += 0.2 * Math.pow(horn, 1.5) * (1 + 0.3 * noise(x, z, 45, 119));
        return shape * p.height * smooth((REACH_RADII - plain) / 0.5);
    }

    /**
     * An alpine range in place of a single mountain: a long sharp crest broken into horns and notches, flanks that
     * steepen all the way up, and spurs running down them with a gully between each pair. a and b are blocks along
     * and across the crest.
     */
    private double crest(Summit p, double x, double z, double a, double b) {
        double along = Math.abs(a) / (p.radius * p.stretch);
        if (along >= 1) return 0;
        // spurs: the flank reaches further out on a spur than in a gully, more so lower down
        double spur = 0.75 * (0.5 - Math.abs(noise(a, 0.25 * b, 210, 130))) + 0.3 * (0.5 - Math.abs(noise(a, 0.3 * b, 70, 131)));
        double across = Math.abs(b + 30 * noise(a, b, 260, 132)) / (0.95 * p.radius);
        double v = across * (1 - 1.15 * spur * smooth(across / 0.3));
        if (v >= 1) return 0;
        // concave: a forest apron low down that steepens into bare rock under the crest
        double flank = 0.9 * Math.pow(1 - Math.max(0, v), 2.4) + 0.1 * (1 - smooth(v));
        // peaks and cols: folded noise is sharp at its maxima, so the skyline is points with saddles between them
        double peaks = Math.max(0, 1 - Math.abs(noise(a, 0.2 * b, 340, 133)) / 1.2);
        double points = Math.max(0, 1 - Math.abs(noise(a, 0.4 * b, 95, 134)) / 1.2);
        double top = 0.6 + 0.4 * peaks + 0.22 * (points - 0.4) * smooth((flank - 0.3) / 0.5);
        return p.height * flank * top * smooth((1 - along) / 0.55);
    }

    private double ridge(Ridge r, double x, double z) {
        double dx = r.x1 - r.x0, dz = r.z1 - r.z0;
        if (Math.abs(x - (r.x0 + r.x1) / 2) > Math.abs(dx) / 2 + r.width + 200 || Math.abs(z - (r.z0 + r.z1) / 2) > Math.abs(dz) / 2 + r.width + 200) return 0;
        double px = x + 36 * noise(x, z, 500, 97) + 8 * noise(x, z, 180, 107), pz = z + 36 * noise(x, z, 500, 98) + 8 * noise(x, z, 180, 108);
        double t = clamp(((px - r.x0) * dx + (pz - r.z0) * dz) / (dx * dx + dz * dz));
        double d = Math.hypot(px - r.x0 - t * dx, pz - r.z0 - t * dz);
        if (d >= r.width) return 0;
        double q = 1 - d / r.width;
        if (r.crest) q = Math.min(1, q * (1 + 0.8 * (0.45 - Math.abs(noise(x, z, 90, 135)))));
        return lerp(r.h0, r.h1, t) * (1 - 0.45 * Math.sin(Math.PI * t)) * (0.5 * q * q + 0.5 * smooth(q) * q);
    }

    /** The ridge from a cell's summit to its nearest neighbour, if that is close. */
    private Ridge[] ridges(int i, int j) {
        long key = key(i, j);
        Ridge[] known = ridges.get(key);
        if (known != null) return known;
        Ridge[] out = new Ridge[0];
        Summit p = summit(i, j);
        if (p != null) {
            Summit near = null;
            double nearest = Math.max(1.5 * GRID, 1.7 * p.s.spacing);
            int cells = (int) Math.ceil(nearest / GRID);
            for (int a = -cells; a <= cells; a++)
                for (int b = -cells; b <= cells; b++) {
                    if (a == 0 && b == 0) continue;
                    Summit q = summit(i + a, j + b);
                    if (q == null) continue;
                    double d = Math.hypot(q.x - p.x, q.z - p.z);
                    if (d < nearest) { nearest = d; near = q; }
                }
            if (near != null)
                out = new Ridge[]{new Ridge(p.x, p.z, p.height, near.x, near.z, near.height, 0.39 * (p.radius + near.radius), p.s.crest)};
        }
        if (ridges.size() > 100_000) ridges.clear();
        ridges.put(key, out);
        return out;
    }

    /**
     * The mountain of a grid cell: at its most prominent real point, unless a neighbour's is within three quarters of
     * a cell and stands out more. The score is jittered by seed, so the seed decides which real summits grow.
     */
    private Summit summit(int i, int j) {
        long key = key(i, j);
        Cell known = chosen.get(key);
        if (known != null) return known.summit;
        Summit p = thinned(i, j);
        if (chosen.size() > 100_000) chosen.clear();
        chosen.put(key, new Cell(p));
        return p;
    }

    private Summit thinned(int i, int j) {
        Summit p = candidate(i, j);
        if (p == null) return null;
        int near = (int) Math.ceil(p.s.spacing / GRID);
        for (int a = -near; a <= near; a++)
            for (int b = -near; b <= near; b++) {
                if (a == 0 && b == 0) continue;
                Summit q = candidate(i + a, j + b);
                if (q != null && q.score > p.score && Math.hypot(q.x - p.x, q.z - p.z) < p.s.spacing) return null;
            }
        return p;
    }

    private Summit candidate(int i, int j) {
        long key = key(i, j);
        Cell known = cells.get(key);
        if (known != null) return known.summit;
        if (cells.size() > 100_000) cells.clear();
        // one thread finds it while others wait: it reads thousands of atlas heights, and chunk threads all ask at once
        return cells.computeIfAbsent(key, k -> new Cell(findCandidate(i, j))).summit;
    }

    private Summit findCandidate(int i, int j) {
        if (!nearMassifRegion(i, j)) return null;
        double bx = 0, bz = 0, best = Double.NEGATIVE_INFINITY;
        for (int a = SCAN / 2; a < GRID; a += SCAN)
            for (int b = SCAN / 2; b < GRID; b += SCAN) {
                double x = i * (double) GRID + a, z = j * (double) GRID + b;
                double h = atlas.heightOrOcean(x, z), around = 0;
                for (int k = 0; k < 8; k++)
                    around += atlas.heightOrOcean(x + RING * Math.cos(k * Math.PI / 4), z + RING * Math.sin(k * Math.PI / 4)) / 8;
                if (h - around > best) { best = h - around; bx = x; bz = z; }
            }
        Summit out = null;
        Settings s = byIndex.get(atlas.regions.at((int) bx, (int) bz));
        if (s != null && best >= s.prominence && atlas.heightOrOcean(bx, bz) > atlas.seaLevelY + 8 && river.at(bx, bz) > 150 && shore(bx, bz)[0] >= WET_STEP * WET_REACH) {
            double zoom = lerp(s.zoomLo, s.zoomHi, hash(i, j, 70)), radius = lerp(s.radiusLo, s.radiusHi, hash(i, j, 71));
            // the grain turns slowly over the map, so neighbouring mountains line up into ranges
            double bearing = 3 * unit(bx, bz, 6000, 72) + 0.6 * (hash(i, j, 73) - 0.5);
            double[] ring = new double[64];
            for (int k = 0; k < ring.length; k++) {
                double a = k * 2.399963, d = radius / zoom * Math.sqrt((k + 0.5) / ring.length);
                ring[k] = atlas.heightOrOcean(bx + d * Math.cos(a), bz + d * Math.sin(a));
            }
            java.util.Arrays.sort(ring);
            double low = ring[ring.length / 12], span = Math.max(30, atlas.heightOrOcean(bx, bz) - low);
            out = new Summit(s, bx, bz, best * (0.7 + 0.6 * hash(i, j, 74)), zoom, radius, lerp(s.heightLo, s.heightHi, hash(i, j, 75)),
                    Math.cos(bearing), Math.sin(bearing), s.crest ? lerp(1.8, 2.8, hash(i, j, 76)) : lerp(1.2, 1.9, hash(i, j, 76)),
                    2 + (int) (hash(i, j, 77) * 2.999), 5 + (int) (hash(i, j, 78) * 3.999),
                    hash(i, j, 79) * 2 * Math.PI, hash(i, j, 80) * 2 * Math.PI, low, span);
        }
        return out;
    }

    /** Whether any point a cell's summit could stand on is in a region with mountains. */
    private boolean nearMassifRegion(int i, int j) {
        for (int a = SCAN / 2; a < GRID; a += SCAN)
            for (int b = SCAN / 2; b < GRID; b += SCAN)
                if (byIndex.containsKey(atlas.regions.at((int) (i * (double) GRID + a), (int) (j * (double) GRID + b)))) return true;
        return false;
    }

    /** Blocks to the nearest creek edge, capped at CREEK_REACH. */
    private double creek(double x, double z) {
        if (atlas.creeks == null) return CREEK_REACH;
        int tx = Math.floorDiv((int) Math.floor(x), CREEK_TILE), tz = Math.floorDiv((int) Math.floor(z), CREEK_TILE);
        long key = key(tx, tz);
        float[] f = creeks.get(key);
        if (f == null) {
            if (creeks.size() > 8192) creeks.clear();
            creeks.put(key, f = creekField(tx * (double) CREEK_TILE, tz * (double) CREEK_TILE));
        }
        double u = (x - tx * (double) CREEK_TILE) / CREEK_STEP, v = (z - tz * (double) CREEK_TILE) / CREEK_STEP;
        int i = Math.min(CREEK_N - 2, (int) u), j = Math.min(CREEK_N - 2, (int) v), k = j * CREEK_N + i;
        double fu = u - i, fv = v - j;
        return lerp(lerp(f[k], f[k + 1], fu), lerp(f[k + CREEK_N], f[k + CREEK_N + 1], fu), fv);
    }

    private float[] creekField(double x0, double z0) {
        float[] out = new float[CREEK_N * CREEK_N];
        java.util.Arrays.fill(out, (float) CREEK_REACH);
        for (int tx = (int) Math.floor((x0 - CREEK_REACH) / Creeks.TILE); tx * (double) Creeks.TILE <= x0 + CREEK_TILE + CREEK_REACH; tx++)
            for (int tz = (int) Math.floor((z0 - CREEK_REACH) / Creeks.TILE); tz * (double) Creeks.TILE <= z0 + CREEK_TILE + CREEK_REACH; tz++) {
                float[] seg = atlas.creeks.tile(tx, tz);
                for (int o = 0; o < seg.length; o += Creeks.SEG) {
                    double ax = seg[o], az = seg[o + 1], dx = seg[o + 2] - ax, dz = seg[o + 3] - az, len2 = dx * dx + dz * dz;
                    double half = Math.max(seg[o + 4], seg[o + 5]);
                    if (half < Creeks.MAIN) continue;   // small creeks give way to the mountain (Creeks.carve drops them)
                    // skip segments that cannot reach this tile
                    double mx = ax + dx / 2 - x0 - CREEK_TILE / 2.0, mz = az + dz / 2 - z0 - CREEK_TILE / 2.0;
                    if (Math.hypot(mx, mz) - Math.sqrt(len2) / 2 > CREEK_REACH + CREEK_TILE) continue;
                    for (int j = 0; j < CREEK_N; j++)
                        for (int i = 0; i < CREEK_N; i++) {
                            double px = x0 + i * CREEK_STEP, pz = z0 + j * CREEK_STEP;
                            double t = len2 > 0 ? clamp(((px - ax) * dx + (pz - az) * dz) / len2) : 0;
                            float d = (float) (Math.hypot(px - ax - t * dx, pz - az - t * dz) - half);
                            int k = j * CREEK_N + i;
                            if (d < out[k]) out[k] = d;
                        }
                }
            }
        return out;
    }

    /** Ground over 48 blocks, as fall per block: steepness of the whole face, not of one step. */
    private double steepness(int x, int z) {
        return Math.hypot(atlas.column(x + 12, z).height() - atlas.column(x - 12, z).height(),
                atlas.column(x, z + 12).height() - atlas.column(x, z - 12).height()) / 24;
    }

    /**
     * Whether no tree may take here: the open floor of a basin (flat, no mountain on it, a few groves kept), and the
     * mountain above its tree line (a few stragglers kept).
     */
    boolean noTree(int x, int z) {
        if (byIndex.isEmpty()) return false;
        Settings s = byIndex.get(atlas.regions.at(x, z));
        if (s == null) return false;
        double[] m = mountain(x + 0.5, z + 0.5);
        double rise = m[0];
        if (rise < 14 + 6 * noise(x, z, 70, 109))
            return s.meadows && steepness(x, z) < 0.34 + 0.08 * noise(x, z, 90, 110) && noise(x, z, 75, 111) < 1.0;
        double line = m[1] > 0 ? m[1] : 125;
        return rise > line - 15 + 18 * noise(x, z, 30, 99) && (s.crest || noise(x, z, 14, 112) < 1.1);
    }

    /**
     * Above the tree line the mountain is rock with grass left on its ledges; in the 50 blocks below it, scree comes
     * through the soil in patches; lower, only faces that are steep over 24 blocks are bare. Runs after the surface
     * rules.
     */
    void paint(ChunkAccess chunk) {
        if (byIndex.isEmpty()) return;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int x = x0; x < x0 + 16; x++)
            for (int z = z0; z < z0 + 16; z++) {
                Settings s = byIndex.get(atlas.regions.at(x, z));
                if (s == null || s.rock.length == 0) continue;
                double[] m = mountain(x + 0.5, z + 0.5);
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                double slope = steepness(x, z), line = m[1] + 16 * noise(x, z, 45, 99);
                // alpine sides hold forest and soil on far steeper ground, up to the tree line
                boolean face = slope > (s.crest && m[0] < line ? 2.3 : 1.0) + 0.15 * noise(x, z, 60, 100);
                // above the line the granite is whole but for a few broad grassy shelves
                boolean shelf = slope < 0.5 && noise(x, z, 60, 114) > 0.8;
                boolean rock = m[0] >= 40 && (face || (m[0] >= line && !shelf));
                boolean scree = !rock && m[0] >= line - 22 + 14 * noise(x, z, 30, 113) && m[0] >= 40;
                if (rock || scree) {
                    int depth = scree ? 1 : 4 + (int) Math.min(8, slope * 3);
                    for (int y = top; y > top - depth; y--) {
                        BlockState old = chunk.getBlockState(p.set(x, y, z));
                        if (old.isAir() || !old.getFluidState().isEmpty()) continue;
                        // broad blotches, not level beds or speckle: the list's middle is the common colour
                        double blot = unit(x + 0.8 * y, z - 0.8 * y, 70, 101);
                        int pick = (int) (clamp(blot) * (s.rock.length - 1e-6));
                        chunk.setBlockState(p, scree ? Blocks.ANDESITE.defaultBlockState() : s.rock[pick], 0);
                    }
                }
                // snowfields: above the line wherever the face is not too steep to hold them, ragged at the lower edge
                double high = m[0] - s.snow - 30 * noise(x, z, 90, 136) - 12 * noise(x, z, 23, 137);
                if (high > 0 && slope < 0.85 + Math.min(0.5, high / 160) + 0.45 * noise(x, z, 40, 138)) {
                    BlockState old = chunk.getBlockState(p.set(x, top, z));
                    if (!old.isAir() && old.getFluidState().isEmpty()) chunk.setBlockState(p, Blocks.SNOW_BLOCK.defaultBlockState(), 0);
                } else if (!rock && !scree) {
                    // whole meadow: the region's scattered patches of rock and bare soil give way
                    BlockState old = chunk.getBlockState(p.set(x, top, z));
                    if (old.is(Blocks.COARSE_DIRT) || old.is(Blocks.GRAVEL) || old.is(Blocks.DIORITE) || old.is(Blocks.ANDESITE)
                            || old.is(Blocks.STONE) || old.is(Blocks.PODZOL))
                        chunk.setBlockState(p, Blocks.GRASS_BLOCK.defaultBlockState(), 0);
                }
            }
    }

    private static long key(int i, int j) { return (long) i << 32 ^ (j & 0xffffffffL); }

    private static double noise(double x, double z, double wavelength, int salt) {
        return (AtlasLevel.noise(x / wavelength, z / wavelength, seed(salt)) - 0.5) * 4.2;
    }

    private static double unit(double x, double z, double wavelength, int salt) { return clamp(0.5 + 0.3 * noise(x, z, wavelength, salt)); }

    private static double hash(int i, int j, int salt) { return AtlasLevel.noise(i, j, seed(salt)); }

    private static int seed(int salt) { return (int) ((Atlas.worldSeed + salt) * 0x9E3779B97F4A7C15L >>> 32); }

    private static double clamp(double t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
    private static double smooth(double t) { t = clamp(t); return t * t * (3 - 2 * t); }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
}
