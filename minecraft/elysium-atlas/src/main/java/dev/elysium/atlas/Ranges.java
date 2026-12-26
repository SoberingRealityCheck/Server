package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Long mountain ranges at far-terrain size: one ridge a kilometre or two long with a ribbed front, a serrated crest
 * and a gentle apron, standing on a levelled plain. With a "gap", two such ridges face each other across a valley and
 * their inner sides are walls. Which ranges exist, where they run and how tall they are is drawn from the world seed.
 *
 * Off unless a region has a "range" block. A range belongs to the region its middle stands in.
 */
final class Ranges {
    private record Settings(int cell, double chance, double[] length, double[] height, double[] bearing, double[] front,
                            double[] back, double[] gap, double crag, double plain, double bare, double scrub, double strength, BlockState[] rock) {}
    /** A spine: middle, unit direction along it, and its drawn sizes. */
    private record Range(Settings s, double x, double z, double ax, double az, double half, double height, double front,
                         double back, double gap, int salt) {}
    private record Cell(Range range) {}

    private static final int LEVEL = 96, REACH_CELLS = 2;

    private final Atlas atlas;
    private final Massifs.RiverDistance river;
    private final Map<Integer, Settings> byIndex = new HashMap<>();
    private final List<Settings> kinds = new ArrayList<>();
    private final ConcurrentHashMap<Long, Cell>[] cells = newCells();
    private final ConcurrentHashMap<Long, double[]> levels = new ConcurrentHashMap<>();

    @SuppressWarnings("unchecked")
    private static ConcurrentHashMap<Long, Cell>[] newCells() {
        ConcurrentHashMap<Long, Cell>[] a = new ConcurrentHashMap[8];
        for (int i = 0; i < a.length; i++) a[i] = new ConcurrentHashMap<>();
        return a;
    }

    Ranges(Atlas atlas, Massifs.RiverDistance river) {
        this.atlas = atlas;
        this.river = river;
    }

    void add(int index, JsonObject region) {
        if (!region.has("range") || !region.get("range").isJsonObject() || kinds.size() >= cells.length) return;
        JsonObject o = region.getAsJsonObject("range");
        JsonArray names = o.getAsJsonArray("rock");
        BlockState[] rock = new BlockState[names == null ? 0 : names.size()];
        for (int i = 0; i < rock.length; i++)
            rock[i] = BuiltInRegistries.BLOCK.getValue(Identifier.parse(names.get(i).getAsString())).defaultBlockState();
        Settings s = new Settings(o.has("cell") ? o.get("cell").getAsInt() : 2400, num(o, "chance", 0.8),
                range(o, "length", 1200, 2200), range(o, "height", 150, 240), range(o, "bearing", 0, 180),
                range(o, "front", 220, 340), range(o, "back", 260, 420), range(o, "gap", 0, 0),
                num(o, "crag", 1), num(o, "plain", 0.9), num(o, "bare", 0.5), num(o, "scrub", 0), num(o, "strength", 1), rock);
        byIndex.put(index, s);
        kinds.add(s);
    }

    boolean isEmpty() { return byIndex.isEmpty(); }

    /** Whether small creeks give way here: their baked levels belong to the ground before it was levelled or raised. */
    boolean clearsCreeks(double x, double z) { return plain(x, z) > 0.5 && share(x, z) > 0.3 || rise(x, z) > 4; }

    private static double num(JsonObject o, String key, double d) { return o.has(key) ? o.get(key).getAsDouble() : d; }

    private static double[] range(JsonObject o, String key, double lo, double hi) {
        if (!o.has(key)) return new double[]{lo, hi};
        if (!o.get(key).isJsonArray()) return new double[]{o.get(key).getAsDouble(), o.get(key).getAsDouble()};
        JsonArray a = o.getAsJsonArray(key);
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble()};
    }

    /** h is the atlas ground, shaped is h with the other landforms on it, open is 0 where nothing may be raised. */
    double raise(double x, double z, double h, double shaped, double open) {
        if (byIndex.isEmpty() || open <= 0) return shaped;
        double share = share(x, z);
        double up = rise(x, z);
        if (share <= 0 && up <= 0) return shaped;
        double wet = smooth((river.at(x, z) - 20) / 120);
        double out = shaped;
        double plain = plain(x, z) * open * wet * Math.max(share, smooth(up / 20));
        if (plain > 0) {
            double flat = level(x, z) + 3 * noise(x, z, 260, 1) + 1.2 * noise(x, z, 37, 2);
            out += (flat - out) * plain;
        }
        out += up * open * wet;
        double knee = atlas.topY() - 60;
        if (out > knee) out = knee + 55 * Math.tanh((out - knee) / 55);
        return Math.max(out, atlas.seaLevelY + 1);
    }

    /** Blocks the ranges add at a column, before water and cities have their say. */
    double rise(double x, double z) {
        double best = 0;
        for (Settings s : kinds) {
            int cx = (int) Math.floor(x / s.cell), cz = (int) Math.floor(z / s.cell);
            for (int i = cx - REACH_CELLS; i <= cx + REACH_CELLS; i++)
                for (int j = cz - REACH_CELLS; j <= cz + REACH_CELLS; j++) {
                    Range r = cell(s, i, j);
                    if (r != null) best = Math.max(best, shape(r, x, z));
                }
        }
        return best;
    }

    private Range cell(Settings s, int i, int j) {
        int k = kinds.indexOf(s);
        return cells[k].computeIfAbsent((long) i << 32 ^ (j & 0xffffffffL), key -> {
            int salt = 40 + 20 * k;
            if (hash(i, j, salt) >= s.chance) return new Cell(null);
            double x = (i + 0.3 + 0.4 * hash(i, j, salt + 1)) * s.cell, z = (j + 0.3 + 0.4 * hash(i, j, salt + 2)) * s.cell;
            if (byIndex.get(atlas.regions.at((int) x, (int) z)) != s) return new Cell(null);
            double turn = Math.toRadians(draw(s.bearing, i, j, salt + 3));
            return new Cell(new Range(s, x, z, Math.sin(turn), -Math.cos(turn), draw(s.length, i, j, salt + 4) / 2,
                    draw(s.height, i, j, salt + 5) * s.strength, draw(s.front, i, j, salt + 6), draw(s.back, i, j, salt + 7),
                    draw(s.gap, i, j, salt + 8), (int) Math.floorMod(Atlas.worldSeed + i * 7919L + j * 104729L, 100000L)));
        }).range;
    }

    private double shape(Range r, double x, double z) {
        double dx = x - r.x, dz = z - r.z;
        double t = dx * r.ax + dz * r.az, u = dz * r.ax - dx * r.az;          // along and across the spine
        double reach = r.gap / 2 + 2 * (r.front + r.back);
        if (Math.abs(t) > r.half * 1.4 || Math.abs(u) > reach) return 0;
        u -= 130 * noise(t, r.salt, 900, 3) + 45 * noise(t, r.salt, 310, 4);  // the spine wanders
        if (r.gap <= 0) return ridge(r, t, u, r.salt, r.front, r.back);
        // two walls: each keeps its sheer side to the valley between them
        double gap = r.gap * (1 + 0.35 * noise(t, r.salt, 420, 5));
        double a = ridge(r, t, u - gap / 2, r.salt + 1, r.front, r.back);
        double b = ridge(r, t, -u - gap / 2, r.salt + 2, r.front, r.back);
        return Math.max(a, b);
    }

    /**
     * One ridge seen across: u is blocks from the foot line, growing away from the front. The front climbs over
     * "front" blocks to the crest, the back falls over "back".
     */
    private double ridge(Range r, double t, double u, int salt, double front, double back) {
        boolean walled = r.gap > 0;
        // the foot line is ragged in plan: spurs run out and re-entrants run in
        double w = t + 55 * noise(t, u, 210, 22) + 18 * noise(t, u, 70, 23);                // gullies wander down the face
        double spur = ridged(w, salt, 170, 6) * 0.65 + ridged(w, salt, 63, 7) * 0.35;       // 0 in a gully, 1 on a spur
        double v;
        // buttresses, alcoves and side clefts
        if (walled) v = u + r.s.crag * (55 * noise(t, u, 230, 8 + salt % 5) + 22 * noise(t, u, 80, 24) + 9 * noise(t, u, 27, 9) + 40 * (spur - 0.5));
        else v = u + front;                                                    // a lone ridge: u = 0 is the crest
        double top = walled ? front : front * (0.72 + 0.56 * spur);
        double q;                                                              // 0 at the foot, 1 at the crest
        boolean rising = walled ? v < front : u < 0;
        if (rising) q = clamp((walled ? v : u + top) / top);
        else q = clamp(1 - (walled ? v - front : u) / back);
        if (q <= 0) return apron(r, walled ? v : u + top);
        // the crest line: long rises and falls, then teeth and notches
        double end = 1 - smooth((Math.abs(t) - r.half * 0.62) / (r.half * 0.62));
        if (end <= 0) return 0;
        double crest = 0.84 + 0.16 * noise(t, salt, 520, 10) + 0.1 * noise(t, salt, 160, 11)
                + r.s.crag * (0.09 * (ridged(t, salt, 78, 12) - 0.5) + 0.05 * (ridged(t, salt, 29, 13) - 0.5));
        double prof;
        if (walled && rising) {
            // a wooded talus slope, then two leaning cliffs with a wooded ledge between, then the rim
            double a = 0.46 + 0.16 * noise(t, salt, 140, 14), b = 0.76 + 0.1 * noise(t, salt, 90, 25);
            prof = 0.3 * smooth(q / (a + 0.05)) + 0.42 * smooth((q - a) / 0.16) + 0.28 * smooth((q - b) / 0.14);
        } else {
            // concave foot, a steepening flank, and only a short cliff band under the crest
            prof = 0.55 * q * q + 0.31 * q + 0.14 * smooth((q - 0.82) / 0.12);
        }
        // gullies cut the flank, deepest half way up, leaving buttresses between
        double cut = r.s.crag * (1 - spur) * 4 * q * (1 - q) * (walled ? 0.24 : 0.42);
        // a lone range is higher toward one end and tails off in lower knobs at the other
        if (!walled) {
            double lean = (r.salt % 2 == 0 ? 1 : -1) * t / r.half;
            crest *= 0.8 + 0.28 * smooth((lean + 0.7) / 1.2);
            crest *= 1 - 0.45 * smooth((-lean - 0.35) / 0.3) * ridged(t, salt, 190, 21);
        }
        double h = r.height * end * crest * clamp(prof - cut);
        h += r.s.crag * 6 * q * noise(t, u, 17, 15);
        return Math.max(h, apron(r, walled ? v : u + top));
    }

    /** The fan of debris at the foot: v is blocks past the foot line, negative outside it. */
    private double apron(Range r, double v) {
        if (r.gap > 0) return 0;                                               // a valley floor stays level
        double w = r.front * 1.1, q = clamp(1 + v / w);
        return 0.1 * r.height * q * q;
    }

    /** The level the plain tends to: the atlas ground averaged over some 600 blocks, on a lattice. */
    private double level(double x, double z) {
        double u = x / LEVEL, v = z / LEVEL;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fu = u - i, fv = v - j;
        return lerp(lerp(node(i, j), node(i + 1, j), fu), lerp(node(i, j + 1), node(i + 1, j + 1), fu), fv);
    }

    private double node(int i, int j) {
        return levels.computeIfAbsent((long) i << 32 ^ (j & 0xffffffffL), key -> {
            double[] hs = new double[49];
            for (int a = 0; a < 7; a++)
                for (int b = 0; b < 7; b++)
                    hs[a * 7 + b] = Math.max(atlas.seaLevelY + 4, atlas.heightOrOcean((i + 0.0) * LEVEL + 130 * (a - 3), (j + 0.0) * LEVEL + 130 * (b - 3)));
            java.util.Arrays.sort(hs);
            return new double[]{hs[16]};                                       // lower third: the basin, not the peaks
        })[0];
    }

    private double share(double x, double z) {
        double n = 0;
        for (int a = -1; a <= 1; a++)
            for (int b = -1; b <= 1; b++)
                if (byIndex.containsKey(atlas.regions.at((int) x + 140 * a, (int) z + 140 * b))) n += 1.0 / 9;
        return n;
    }

    private double plain(double x, double z) {
        Settings s = byIndex.get(atlas.regions.at((int) x, (int) z));
        if (s != null) return s.plain;
        return kinds.isEmpty() ? 0 : kinds.get(0).plain;
    }

    /** Whether this column belongs to a range that paints itself. */
    boolean paints(int x, int z) {
        if (byIndex.isEmpty()) return false;
        Settings s = byIndex.get(atlas.regions.at(x, z));
        return s != null && s.rock.length > 0 && rise(x + 0.5, z + 0.5) >= 6;
    }

    /** Rock on the steep faces, and on the share "bare" of the rest of a range. Runs after the surface rules. */
    void paint(ChunkAccess chunk) {
        if (byIndex.isEmpty()) return;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int x = x0; x < x0 + 16; x++)
            for (int z = z0; z < z0 + 16; z++) {
                Settings s = byIndex.get(atlas.regions.at(x, z));
                if (s == null || s.rock.length == 0) continue;
                double up = rise(x + 0.5, z + 0.5);
                if (up < 6) continue;
                double h = atlas.column(x, z).height();
                double low = Math.min(Math.min(atlas.column(x - 2, z).height(), atlas.column(x + 2, z).height()),
                        Math.min(atlas.column(x, z - 2).height(), atlas.column(x, z + 2).height()));
                // a range is a height field: any gap under its surface is a cave breaking through the wall
                int base = (int) (h - up);
                for (int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15); y > base; y--) {
                    BlockState old = chunk.getBlockState(p.set(x, y, z));
                    if (old.isAir() || !old.getFluidState().isEmpty()) chunk.setBlockState(p, s.rock[0], 0);
                }
                boolean face = h - low >= (s.gap[1] > 0 ? 3.4 : 2.4);
                boolean bare = noise(x, z, 23, 16) * 0.5 + noise(x, z, 71, 17) * 0.5 + 0.5 < s.bare * smooth((up - 6) / 40);
                if (!face && !bare) continue;
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                int bottom = face ? (int) Math.min(low, h) - 1 : top - 1;
                // streaks run down the face and beds run across it
                double streak = noise(x, z, 9, 18) + 0.6 * noise(x, z, 31, 19);
                for (int y = top; y >= bottom; y--) {
                    BlockState old = chunk.getBlockState(p.set(x, y, z));
                    if (old.isAir() || !old.getFluidState().isEmpty()) continue;
                    double bed = noise(y * 7.0, (x + z) * 0.2, 41, 20);
                    int pick = (int) Math.floorMod((long) Math.floor((streak * 1.3 + bed + 3) * s.rock.length / 2.0), (long) s.rock.length);
                    chunk.setBlockState(p, scrub(s, x, y, z, (y - base) / s.height[s.height.length - 1]) ? Blocks.MOSS_BLOCK.defaultBlockState() : s.rock[pick], 0);
                }
                if (scrub(s, x, top, z, (top - base) / s.height[s.height.length - 1]) && noise(x, z, 3, 23) > 0.1) {
                    BlockState leaf = (noise(x, z, 37, 24) > 0 ? Blocks.OAK_LEAVES : Blocks.AZALEA_LEAVES).defaultBlockState()
                            .setValue(LeavesBlock.PERSISTENT, true);
                    int tall = noise(x, z, 5, 25) > 0.25 ? 2 : 1;
                    for (int y = top + 1; y <= top + tall; y++)
                        if (chunk.getBlockState(p.set(x, y, z)).isAir()) chunk.setBlockState(p, leaf, 0);
                }
            }
    }

    /** Patches of scrub clinging to a range: thick near the foot, thinning to nothing under the crest. */
    private boolean scrub(Settings s, int x, int y, int z, double up) {
        double v = 0.5 + 0.2 * noise(y * 1.7, x + z, 19, 21) + 0.2 * noise(x, z, 67, 22) + 0.35 * noise(y, x - z, 5, 26);
        return v < s.scrub * (1.2 - up);
    }

    // ---- seeded noise

    private static double draw(double[] r, int i, int j, int salt) { return r[0] + (r[r.length - 1] - r[0]) * hash(i, j, salt); }

    private static double hash(long i, long j, int salt) {
        long h = Atlas.worldSeed * 0x9E3779B97F4A7C15L + i * 0xC2B2AE3D27D4EB4FL + j * 0x165667B19E3779F9L + salt * 0x27D4EB2F165667C5L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
    }

    /** Value noise in -1..1 with features about "scale" blocks across. */
    private static double noise(double x, double z, double scale, int salt) {
        double u = x / scale, v = z / scale;
        long i = (long) Math.floor(u), j = (long) Math.floor(v);
        double fu = smooth(u - i), fv = smooth(v - j);
        return 2 * lerp(lerp(hash(i, j, salt), hash(i + 1, j, salt), fu), lerp(hash(i, j + 1, salt), hash(i + 1, j + 1, salt), fu), fv) - 1;
    }

    /** 0..1 along one axis, with sharp low creases: gullies and notches. */
    private static double ridged(double t, int line, double scale, int salt) {
        return Math.min(1, Math.abs(noise(t, line * 977.0, scale, salt)) * 2.2);
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    private static double clamp(double t) { return Math.max(0, Math.min(1, t)); }
    private static double smooth(double t) { t = clamp(t); return t * t * (3 - 2 * t); }
}
