package dev.elysium.earth.gen;

import dev.elysium.earth.EarthTile;
import java.util.ArrayDeque;

/**
 * Water that is there only at times. The tiles say where ponds and playas lie and how high they stand when full; the world's
 * seed says how full each one is. Where the tiles only know that small ponds are likely, the seed places them too.
 */
final class Ponds {
    /** How dry a place is: the share of its ponds that hold no water, 0 to 1. */
    interface Climate { double dryness(double x, double z); }
    /** The tile of a level, or null. */
    interface Tiles { EarthTile get(int level, int tx, int tz); }

    private static final int SIZE = EarthTile.SIZE;
    private static final short DRY = EarthTile.DRY;
    /** Square metres from which a pond is a playa, dry but for a few days a year. */
    private static final double PLAYA = 1e6;
    /** Heights of one pond differ by a step between levels; two ponds this near in height are the same one. */
    private static final double SAME = 0.6;
    /** Metres that the lowest water stands below a full pond. */
    private static final double DROP = 1.3;
    /** Metres a side of the squares that hold one small pond at most, which keeps ponds apart. */
    private static final int CELL = 56;
    /** The coarsest level that shows small ponds, and the finest that a pond is measured on. */
    private static final int SMALL = 2, WHOLE = 2;

    private final Noise noise;
    private final Climate climate;
    private final Tiles tiles;

    Ponds(long seed, Climate climate, Tiles tiles) {
        noise = new Noise(seed ^ 0x504F4E44L);
        this.climate = climate;
        this.tiles = tiles;
    }

    /** Metres that a pond stands below its full height, or NaN where it is dry; {@code fill} is spread evenly over 0..1. */
    private static double drop(double fill, double dryness) {
        double wet = (fill - dryness) / Math.max(0.01, 1 - dryness);
        if (wet <= 0) return Double.NaN;
        double drop = DROP * Math.clamp(1 - 2 * wet, 0, 1);
        return drop < 0.25 ? 0 : drop;
    }

    /**
     * Adds the ponds to a window of water levels: {@code w} pixels a side, {@code m} more than the tile on each side, in the
     * tile's own scale. Returns whether there are any.
     */
    boolean fill(EarthTile tile, EarthTile[] around, short[] level, int w, int m) {
        boolean ponds = false, likely = false;
        for (EarthTile t : around) {
            if (t == null || !t.wetAtTimes()) continue;
            ponds = true;
            likely |= tile.level <= SMALL;
        }
        if (!ponds) return false;
        View view = new View(tile, around);
        boolean any = false;
        boolean[] seen = new boolean[w * w];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int start = 0; start < level.length; start++) {
            if (seen[start] || level[start] != DRY || view.wet(start % w - m, start / w - m) != EarthTile.POND) continue;
            int count = 0;
            int[] all = new int[64];
            seen[start] = true;
            open.add(start);
            while (!open.isEmpty()) {
                int at = open.poll(), x = at % w, y = at / w;
                if (count == all.length) all = java.util.Arrays.copyOf(all, count * 2);
                all[count++] = at;
                for (int n = 0; n < 4; n++) {
                    int a = x + (n == 0 ? 1 : n == 1 ? -1 : 0), b = y + (n == 2 ? 1 : n == 3 ? -1 : 0);
                    if (a < 0 || b < 0 || a >= w || b >= w || seen[b * w + a]) continue;
                    if (level[b * w + a] != DRY || view.wet(a - m, b - m) != EarthTile.POND) continue;
                    seen[b * w + a] = true;
                    open.add(b * w + a);
                }
            }
            double full = view.full(start % w - m, start / w - m);
            Whole pond = whole(view, all, count, w, m, full);
            if (pond.playa) continue;
            // Smooth over space, so that a middle some metres off, as another level has it, gives nearly the same water.
            double fill = 1 / (1 + Math.exp(-5 * noise.at(pond.x, pond.z, 350, 1)));
            double drop = drop(fill, climate.dryness(pond.x, pond.z));
            if (Double.isNaN(drop)) continue;
            double surface = full - drop;
            short stored = (short) Math.round((surface - tile.offset) / tile.scale);
            for (int i = 0; i < count; i++) {
                double ground = view.ground(all[i] % w - m, all[i] / w - m);
                // Full, a pond covers all its ground, whose depth is not always known. Lower, it draws back from its shores.
                if (drop > 0 && ground >= surface) continue;
                level[all[i]] = stored;
                any = true;
            }
        }
        if (likely) any |= small(view, level, w, m);
        return any;
    }

    /** A pond beyond the edges of a window: its middle, and whether it is too wide to hold its water. */
    private record Whole(double x, double z, boolean playa) {}

    /** Looked up on a coarser level, where it is a few pixels, so that every tile that shows a part finds the same. */
    private Whole whole(View view, int[] all, int count, int w, int m, double full) {
        int level = Math.max(WHOLE, view.tile.level), spacing = 1 << 2 * level;
        for (int n = 0; n < Math.min(count, 12); n++) {
            int at = all[(int) ((long) n * count / Math.min(count, 12))];
            int col = (int) Math.floor(view.x(at % w - m) / spacing), row = (int) Math.floor(view.z(at / w - m) / spacing);
            if (same(level, col, row, full)) return walk(level, col, row, full, (int) Math.ceil(PLAYA / ((double) spacing * spacing)));
        }
        // Too small to show there.
        double x = 0, z = 0;
        for (int n = 0; n < count; n++) { x += view.x(all[n] % w - m); z += view.z(all[n] / w - m); }
        return new Whole(x / count, z / count, false);
    }

    /** Walks over a pond's pixels until they are {@code enough} for a playa. */
    private Whole walk(int level, int col, int row, double full, int enough) {
        LongSet seen = new LongSet(enough * 2);
        long[] open = new long[enough + 4];
        int head = 0, tail = 0;
        double x = 0, z = 0, spacing = 1 << 2 * level;
        open[tail++] = pack(col, row);
        seen.add(open[0]);
        while (head < tail && tail < enough) {
            long at = open[head++];
            int i = (int) (at >> 32), j = (int) at;
            x += i; z += j;
            for (int n = 0; n < 4; n++) {
                int a = i + (n == 0 ? 1 : n == 1 ? -1 : 0), b = j + (n == 2 ? 1 : n == 3 ? -1 : 0);
                if (same(level, a, b, full) && seen.add(pack(a, b))) open[tail++] = pack(a, b);
            }
        }
        return new Whole((x / head + 0.5) * spacing, (z / head + 0.5) * spacing, tail >= enough);
    }

    private static long pack(int x, int y) { return (long) x << 32 | y & 0xFFFFFFFFL; }

    /** A small set of pixels, open addressed. */
    private static final class LongSet {
        private final long[] slots;
        private final boolean[] used;
        LongSet(int size) { int n = Integer.highestOneBit(Math.max(16, size)) * 2; slots = new long[n]; used = new boolean[n]; }
        boolean add(long key) {
            int i = (int) ((key * 0x9E3779B97F4A7C15L) >>> 40) & slots.length - 1;
            while (used[i]) { if (slots[i] == key) return false; i = i + 1 & slots.length - 1; }
            used[i] = true; slots[i] = key;
            return true;
        }
    }

    private boolean same(int level, int col, int row, double full) {
        EarthTile t = tiles.get(level, Math.floorDiv(col, SIZE), Math.floorDiv(row, SIZE));
        if (t == null) return false;
        col = Math.floorMod(col, SIZE); row = Math.floorMod(row, SIZE);
        return t.wetAt(col, row) == EarthTile.POND && Math.abs(t.fullAt(col, row) - full) <= SAME;
    }

    /** One pond in each square, or none: round, ragged and level, on ground that is level enough to hold it. */
    private boolean small(View view, short[] level, int w, int m) {
        int spacing = view.tile.spacing();
        short[] mapped = level.clone();
        boolean any = false;
        int left = (int) view.x(-m), top = (int) view.z(-m), reach = w * spacing;
        for (int j = Math.floorDiv(top, CELL); j <= Math.floorDiv(top + reach, CELL); j++) for (int i = Math.floorDiv(left, CELL) - 1; i <= Math.floorDiv(left + reach, CELL); i++) {
            // Each row of squares starts elsewhere, or the ponds would line up.
            double west = (i + noise.hash(j, 0, 8)) * CELL, north = j * (double) CELL;
            // The middle of the square says how much water there is, on every level.
            double share = view.share(west + CELL / 2.0, north + CELL / 2.0);
            if (share <= 0) continue;
            // Crowded here, few there.
            share *= 2 * noise.even(west, north, 230, 9);
            // Mostly small ones, and larger ones where the ground is half water.
            double size = noise.hash(i, j, 2), wide = 5 + 15 * size * size, area = 0.72 * Math.PI * 100;
            double chance = share * CELL * CELL / area;
            if (chance > 1) wide *= Math.sqrt(chance);
            wide = Math.min(wide, CELL / 2.0 - 2);
            if (noise.hash(i, j, 3) >= chance) continue;
            double room = CELL / 2.0 - 1 - wide;
            double x = west + CELL / 2.0 + room * (2 * noise.hash(i, j, 4) - 1), z = north + CELL / 2.0 + room * (2 * noise.hash(i, j, 5) - 1);
            double middle = view.ground(x, z), low = middle, high = middle;
            boolean clear = !Double.isNaN(middle) && !view.water(x, z);
            for (int n = 0; n < 8 && clear; n++) {
                double turn = n * Math.PI / 4, a = x + wide * Math.cos(turn), b = z + wide * Math.sin(turn), h = view.ground(a, b);
                clear = !Double.isNaN(h) && !view.water(a, b);
                low = Math.min(low, h); high = Math.max(high, h);
            }
            if (!clear || high - low > 1.2) continue;
            double drop = drop(noise.hash(i, j, 6), climate.dryness(x, z));
            if (Double.isNaN(drop)) continue;
            short stored = (short) Math.round((low - view.tile.offset) / view.tile.scale);
            double radius = wide * (1 - 0.3 * drop / DROP);
            int c0 = (int) Math.floor((x - radius - left) / spacing), c1 = (int) Math.ceil((x + radius - left) / spacing);
            int r0 = (int) Math.floor((z - radius - top) / spacing), r1 = (int) Math.ceil((z + radius - top) / spacing);
            for (int r = Math.max(2, r0); r <= Math.min(w - 3, r1); r++) for (int c = Math.max(2, c0); c <= Math.min(w - 3, c1); c++) {
                double px = left + (c + 0.5) * spacing, pz = top + (r + 0.5) * spacing;
                double edge = radius * (0.7 + 0.3 * noise.even(px, pz, 13, 7));
                if (Math.hypot(px - x, pz - z) > edge || near(mapped, w, c, r)) continue;
                level[r * w + c] = stored;
                any = true;
            }
        }
        return any;
    }

    /** Water of another height would stand as a wall beside this. */
    private static boolean near(short[] mapped, int w, int c, int r) {
        for (int b = -2; b <= 2; b++) for (int a = -2; a <= 2; a++) if (mapped[(r + b) * w + c + a] != DRY) return true;
        return false;
    }

    /** A tile and its neighbours as one, by pixels from the tile's corner or by blocks. */
    private record View(EarthTile tile, EarthTile[] around) {
        double x(int col) { return (tile.tx * (double) SIZE + col + 0.5) * tile.spacing(); }
        double z(int row) { return (tile.tz * (double) SIZE + row + 0.5) * tile.spacing(); }
        private EarthTile from(int col, int row) {
            int i = Math.floorDiv(col, SIZE) + 1, j = Math.floorDiv(row, SIZE) + 1;
            return i < 0 || j < 0 || i > 2 || j > 2 ? null : around[j * 3 + i];
        }
        int wet(int col, int row) { EarthTile t = from(col, row); return t == null ? 0 : t.wetAt(Math.floorMod(col, SIZE), Math.floorMod(row, SIZE)); }
        double full(int col, int row) { return from(col, row).fullAt(Math.floorMod(col, SIZE), Math.floorMod(row, SIZE)); }
        double ground(int col, int row) { EarthTile t = from(col, row); return t == null ? Double.NaN : t.groundAt(Math.floorMod(col, SIZE), Math.floorMod(row, SIZE)); }
        private int col(double x) { return (int) Math.floor(x / tile.spacing()) - tile.tx * SIZE; }
        private int row(double z) { return (int) Math.floor(z / tile.spacing()) - tile.tz * SIZE; }
        double ground(double x, double z) { return ground(col(x), row(z)); }
        double share(double x, double z) {
            int col = col(x), row = row(z);
            EarthTile t = from(col, row);
            return t == null ? 0 : t.pondShareAt(Math.floorMod(col, SIZE), Math.floorMod(row, SIZE));
        }
        boolean water(double x, double z) {
            int col = col(x), row = row(z);
            EarthTile t = from(col, row);
            return t != null && (!Double.isNaN(t.waterAt(Math.floorMod(col, SIZE), Math.floorMod(row, SIZE))) || wet(col, row) == EarthTile.POND);
        }
    }
}
