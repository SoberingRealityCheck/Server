package dev.elysium.earth.gen;

import dev.elysium.earth.EarthTile;
import dev.elysium.earth.Patches;
import java.io.IOException;
import java.util.Arrays;

/**
 * Ground and water anywhere, from the tile pyramid. A question names the level it wants; where a tile of that level does
 * not exist the next coarser one answers, smoothly interpolated. Lakes and rivers whose bed is not known get one that
 * deepens away from the bank.
 */
public final class Land {
    private static final int SIZE = EarthTile.SIZE, LEVELS = 5;
    /** How far, in pixels, distance to the water's edge is measured. */
    static final int REACH = 60;
    private static final int KEPT = 160;

    /** What {@link #at} found. Metres; {@code water} is NaN on dry ground. */
    public static final class Sample {
        public double ground, water;
        /** Metres to the nearest bank: positive on land, negative on water; as far as it was measured. */
        public double bank;
        /** Level of the nearest water, or NaN where none is near. */
        public double nearest;
        /** In a stream bed that is dry for at least part of the year. */
        public boolean wash;
        /** On the bed of a pond that is dry here now: metres below its full height, 0 where the depth is not known. Else NaN. */
        public double bed;
        /** Under the raised sea, but land today: a drowned street or wood. */
        public boolean drowned;
        /** The surface as it is today, with the sea at 0: the ground, or the water where there is water today. */
        public double today;
        /** The level that answered. */
        public int level;
    }

    /** A tile with the distance to its water's edge. */
    private static final class Prepared {
        final EarthTile tile;
        /** Pixels to the edge, in quarters: positive on land, negative on water; null where no water is near. */
        final byte[][] bank;
        /** The nearest water's surface, as the tile stores it; null with {@code bank}. */
        final short[][] near;
        Prepared(EarthTile tile, byte[][] bank, short[][] near) { this.tile = tile; this.bank = bank; this.near = near; }
    }

    private final TileSource source;
    private final TileCache<EarthTile> tiles = new TileCache<>(KEPT * 2, this::read);
    private final TileCache<Prepared> prepared = new TileCache<>(KEPT, this::prepare);

    /** The sea's height in whole metres above today's. */
    public final int sea;

    private final Ponds ponds;

    /** @param climate how dry a place is, for its ponds; it must not ask this land anything */
    public Land(TileSource source, int sea, long seed, Ponds.Climate climate) {
        this.source = source;
        this.sea = sea;
        ponds = new Ponds(seed, climate, this::tile);
    }

    /** Ground and water at a block position, from tiles of {@code level} or coarser. */
    public void at(int level, double x, double z, Sample out) {
        Prepared here = null;
        double px = 0, pz = 0;
        int tx = 0, tz = 0;
        for (; level < LEVELS; level++) {
            double spacing = 1 << 2 * level;
            px = x / spacing; pz = z / spacing;
            tx = Math.floorDiv((int) Math.floor(px), SIZE); tz = Math.floorDiv((int) Math.floor(pz), SIZE);
            here = prepared(level, tx, tz);
            if (here != null) break;
        }
        out.level = level;
        out.wash = false;
        out.drowned = false;
        out.bed = Double.NaN;
        if (here == null) { out.ground = -4000; out.water = out.nearest = sea; out.bank = -1e6; out.today = 0; return; }
        int spacing = 1 << 2 * level;
        int col = (int) Math.floor(px) - tx * SIZE, row = (int) Math.floor(pz) - tz * SIZE;
        out.wash = here.tile.washAt(col, row);
        out.drowned = here.tile.drownedAt(col, row);
        out.water = Double.NaN;
        out.nearest = Double.NaN;
        out.bank = REACH * spacing;
        if (here.bank != null) {
            out.bank = Patches.at(here.bank, col, row) / 4.0 * spacing * (REACH / 31.0);
            short near = Patches.at(here.near, col, row);
            if (near != EarthTile.DRY) out.nearest = near * (double) here.tile.scale + here.tile.offset;
            if (level > 0 && here.tile.hasWater()) smoothBank(level, tx, tz, px, pz, here, out, spacing);
            if (out.bank < 0) out.water = out.nearest;
        }
        out.ground = ground(level, tx, tz, px, pz, level > 0);
        out.today = Double.isNaN(out.water) || out.drowned ? out.ground : out.water == sea ? Math.max(0, out.ground) : out.water;
        if (!Double.isNaN(out.water)) {
            // The bed: kept where it is surveyed, else sloping down from the bank, more gently in shallow edges.
            double away = -out.bank, depth = Math.min(0.6 + 0.22 * away, 6 + 0.12 * away);
            // Under a raised sea, today's water without surveyed depth would lie flat at its old surface.
            if (sea > 0 && out.water == sea && !out.drowned && out.ground > -1) out.ground -= Math.max(1, Math.min(depth, 45));
            // What was land has no bed to invent: it lies as it did, under at least one block of water.
            if (out.ground > out.water - 1) out.ground = out.water - (out.drowned ? 1 : Math.max(1, Math.min(depth, 45)));
        } else {
            // Banks hold their water in.
            if (!Double.isNaN(out.nearest) && out.bank < 1.6 * spacing && out.ground < out.nearest) out.ground = out.nearest;
            if (here.tile.wetAt(col, row) == EarthTile.POND) out.bed = here.tile.fullAt(col, row) - here.tile.groundAt(col, row);
        }
    }

    /** Whether the water {@code bank} metres away is a pond that dries out at times. */
    public boolean pondBy(int level, double x, double z, double bank) {
        for (; level < LEVELS; level++) {
            int spacing = 1 << 2 * level;
            if (tile(level, (int) Math.floor(x / spacing / SIZE), (int) Math.floor(z / spacing / SIZE)) == null) continue;
            double reach = bank + 1.5 * spacing;
            for (int n = 0; n < 8; n++) {
                int col = (int) Math.floor((x + reach * Math.cos(n * Math.PI / 4)) / spacing), row = (int) Math.floor((z + reach * Math.sin(n * Math.PI / 4)) / spacing);
                EarthTile t = tile(level, Math.floorDiv(col, SIZE), Math.floorDiv(row, SIZE));
                int kind = t == null ? 0 : t.wetAt(Math.floorMod(col, SIZE), Math.floorMod(row, SIZE));
                if (kind == EarthTile.POND || kind == EarthTile.PONDS_LIKELY) return true;
            }
            return false;
        }
        return false;
    }

    /** Surface height alone, water or ground, straight between pixels: for slopes, which are asked for far more often. */
    public double surface(int level, double x, double z) {
        for (; level < LEVELS; level++) {
            double spacing = 1 << 2 * level, u = x / spacing - 0.5, v = z / spacing - 0.5;
            int i = (int) Math.floor(u), j = (int) Math.floor(v);
            EarthTile own = tile(level, Math.floorDiv(i, SIZE), Math.floorDiv(j, SIZE));
            if (own == null) continue;
            u -= i; v -= j;
            return (g(own, level, i, j) * (1 - u) + g(own, level, i + 1, j) * u) * (1 - v) + (g(own, level, i, j + 1) * (1 - u) + g(own, level, i + 1, j + 1) * u) * v;
        }
        return -4000;
    }

    /** Below the pixel size the water's edge follows the distance between pixels, so banks do not turn to steps. */
    private void smoothBank(int level, int tx, int tz, double px, double pz, Prepared here, Sample out, int spacing) {
        double u = px - 0.5, v = pz - 0.5;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double a = bankAt(level, i, j), b = bankAt(level, i + 1, j), c = bankAt(level, i, j + 1), d = bankAt(level, i + 1, j + 1);
        u -= i; v -= j;
        out.bank = (a * (1 - u) * (1 - v) + b * u * (1 - v) + c * (1 - u) * v + d * u * v) * spacing;
    }

    private double bankAt(int level, int col, int row) {
        Prepared p = prepared(level, Math.floorDiv(col, SIZE), Math.floorDiv(row, SIZE));
        if (p == null || p.bank == null) return REACH;
        return Patches.at(p.bank, Math.floorMod(col, SIZE), Math.floorMod(row, SIZE)) / 4.0 * (REACH / 31.0);
    }

    private double ground(int level, int tx, int tz, double px, double pz, boolean cubic) {
        double u = px - 0.5, v = pz - 0.5;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        u -= i; v -= j;
        EarthTile own = tile(level, tx, tz);
        if (!cubic) {
            double top = g(own, level, i, j) * (1 - u) + (u == 0 ? 0 : g(own, level, i + 1, j) * u);
            if (v == 0) return top;
            return top * (1 - v) + (g(own, level, i, j + 1) * (1 - u) + g(own, level, i + 1, j + 1) * u) * v;
        }
        double sum = 0;
        for (int b = -1; b <= 2; b++) {
            double w = weight(b, v);
            if (w == 0) continue;
            double line = 0;
            for (int a = -1; a <= 2; a++) line += weight(a, u) * g(own, level, i + a, j + b);
            sum += w * line;
        }
        return sum;
    }

    /** Catmull-Rom weight of the sample {@code n} (-1..2) for a point {@code t} past sample 0. */
    private static double weight(int n, double t) {
        return switch (n) {
            case -1 -> 0.5 * (-t + 2 * t * t - t * t * t);
            case 0 -> 0.5 * (2 - 5 * t * t + 3 * t * t * t);
            case 1 -> 0.5 * (t + 4 * t * t - 3 * t * t * t);
            default -> 0.5 * (-t * t + t * t * t);
        };
    }

    /** A pixel's ground by its index in the whole level; a neighbouring tile that is missing repeats this one's edge. */
    private double g(EarthTile own, int level, int col, int row) {
        int tx = Math.floorDiv(col, SIZE), tz = Math.floorDiv(row, SIZE);
        if (tx != own.tx || tz != own.tz) {
            EarthTile other = tile(level, tx, tz);
            if (other != null) return other.groundAt(col - tx * SIZE, row - tz * SIZE);
            col = Math.clamp(col, own.tx * SIZE, own.tx * SIZE + SIZE - 1);
            row = Math.clamp(row, own.tz * SIZE, own.tz * SIZE + SIZE - 1);
        }
        return own.groundAt(col - own.tx * SIZE, row - own.tz * SIZE);
    }

    /** Metres of real detail in the source about a position, interpolated between the cells that record it. */
    public double detail(int level, double x, double z) {
        EarthTile tile = null;
        double cell = 0;
        for (; level < LEVELS && tile == null; level++) {
            cell = (double) EarthTile.CELL * (1 << 2 * level);
            tile = tile(level, (int) Math.floor(x / cell / EarthTile.CELLS), (int) Math.floor(z / cell / EarthTile.CELLS));
        }
        if (tile == null) return 1000;
        level--;
        double u = x / cell - 0.5, v = z / cell - 0.5;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        u -= i; v -= j;
        double a = Math.max(1 << 2 * level, metres(level, i, j, tile)), b = metres(level, i + 1, j, tile), c = metres(level, i, j + 1, tile), d = metres(level, i + 1, j + 1, tile);
        return a * (1 - u) * (1 - v) + b * u * (1 - v) + c * (1 - u) * v + d * u * v;
    }

    private double metres(int level, int i, int j, EarthTile fallback) {
        EarthTile tile = tile(level, Math.floorDiv(i, EarthTile.CELLS), Math.floorDiv(j, EarthTile.CELLS));
        if (tile == null) tile = fallback;
        return tile.sourceMetres[Math.floorMod(j, EarthTile.CELLS) * EarthTile.CELLS + Math.floorMod(i, EarthTile.CELLS)];
    }

    /** Whether tiles of a level cover a position. */
    public boolean covers(int level, double x, double z) {
        double width = (double) SIZE * (1 << 2 * level);
        return tile(level, (int) Math.floor(x / width), (int) Math.floor(z / width)) != null;
    }

    /** Has the tiles of a level under a box at hand, and those about them that tell how far water is: before a lock is taken. */
    void fetch(int level, int x0, int z0, int x1, int z1) {
        int width = SIZE << 2 * level;
        for (int tz = Math.floorDiv(z0, width); tz <= Math.floorDiv(z1, width); tz++) for (int tx = Math.floorDiv(x0, width); tx <= Math.floorDiv(x1, width); tx++) prepared(level, tx, tz);
    }

    EarthTile tile(int level, int tx, int tz) { return tiles.get(level, tx, tz); }

    private EarthTile read(int level, int tx, int tz) {
        try {
            byte[] file = source.read(level, tx, tz);
            return file == null ? null : EarthTile.read(file, sea);
        } catch (IOException failure) {
            throw new TileSource.Missing("elevation tile " + level + "/" + tx + "_" + tz, failure);
        }
    }

    private Prepared prepared(int level, int tx, int tz) { return prepared.get(level, tx, tz); }

    private Prepared prepare(int level, int tx, int tz) {
        EarthTile tile = tile(level, tx, tz);
        return tile == null ? null : prepare(tile);
    }

    /** Measures the distance to the water's edge over the tile and a margin of its neighbours, so that tiles agree. */
    private Prepared prepare(EarthTile tile) {
        EarthTile[] around = new EarthTile[9];
        boolean wet = false;
        for (int n = 0; n < 9; n++) {
            around[n] = n == 4 ? tile : tile(tile.level, tile.tx + n % 3 - 1, tile.tz + n / 3 - 1);
            wet |= around[n] != null && (around[n].hasWater() || around[n].wetAtTimes());
        }
        if (!wet) return new Prepared(tile, null, null);
        int m = REACH + 2, w = SIZE + 2 * m;
        // Water levels in this tile's scale; far pixels of missing neighbours repeat the edge.
        short[] level = new short[w * w];
        boolean any = false, dry = false;
        for (int j = 0; j < w; j++) for (int i = 0; i < w; i++) {
            int col = i - m, row = j - m;
            int n = (row < 0 ? 0 : row < SIZE ? 3 : 6) + (col < 0 ? 0 : col < SIZE ? 1 : 2);
            EarthTile from = around[n];
            if (from == null) { from = tile; col = Math.clamp(col, 0, SIZE - 1); row = Math.clamp(row, 0, SIZE - 1); }
            else { col = Math.floorMod(col, SIZE); row = Math.floorMod(row, SIZE); }
            double metres = from.waterAt(col, row);
            boolean is = !Double.isNaN(metres);
            any |= is; dry |= !is;
            level[j * w + i] = is ? (short) Math.clamp(Math.round((metres - tile.offset) / tile.scale), -32767, 32767) : EarthTile.DRY;
        }
        if (any && tile.level < 2) RiverLevels.even(level, w, tile.scale, tile.offset, tile.spacing());
        any |= ponds.fill(tile, around, level, w, m);
        if (!any) return new Prepared(tile, null, null);
        float[] toWater = new float[w * w], toLand = new float[w * w];
        Arrays.fill(toWater, REACH); Arrays.fill(toLand, REACH);
        short[] near = level.clone();
        for (int i = 0; i < level.length; i++) if (level[i] == EarthTile.DRY) toLand[i] = 0; else toWater[i] = 0;
        chamfer(toWater, near, w);
        if (dry) chamfer(toLand, null, w);
        byte[] bank = new byte[SIZE * SIZE];
        short[] nearest = new short[SIZE * SIZE];
        for (int row = 0; row < SIZE; row++) for (int col = 0; col < SIZE; col++) {
            int at = (row + m) * w + col + m;
            // The edge runs half way between a wet and a dry pixel.
            double d = level[at] == EarthTile.DRY ? toWater[at] - 0.5 : 0.5 - toLand[at];
            int stored = (int) Math.round(d * 4 / (REACH / 31.0));
            if (stored == 0) stored = level[at] == EarthTile.DRY ? 1 : -1;
            bank[row * SIZE + col] = (byte) Math.clamp(stored, -127, 127);
            nearest[row * SIZE + col] = near[at];
        }
        return new Prepared(tile, Patches.of(bank), Patches.of(nearest));
    }

    /** Two-pass distance transform; {@code carry} takes along the value of the nearest source. */
    private static void chamfer(float[] d, short[] carry, int w) {
        float diagonal = 1.4142f;
        for (int pass = 0; pass < 2; pass++) for (int k = 0; k < w * w; k++) {
            int at = pass == 0 ? k : w * w - 1 - k, x = at % w, y = at / w, s = pass == 0 ? -1 : 1;
            relax(d, carry, at, x + s, y, w, 1);
            relax(d, carry, at, x, y + s, w, 1);
            relax(d, carry, at, x - 1, y + s, w, diagonal);
            relax(d, carry, at, x + 1, y + s, w, diagonal);
        }
    }

    private static void relax(float[] d, short[] carry, int at, int x, int y, int w, float step) {
        if (x < 0 || y < 0 || x >= w || y >= w) return;
        int from = y * w + x;
        if (d[from] + step < d[at]) {
            d[at] = d[from] + step;
            if (carry != null) carry[at] = carry[from];
        }
    }
}
