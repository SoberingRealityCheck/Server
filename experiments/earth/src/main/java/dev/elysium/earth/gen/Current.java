package dev.elysium.earth.gen;

import dev.elysium.earth.EarthTile;
import java.util.Arrays;

/**
 * Which way fresh water runs, worked out from the water surface in the tiles. The surface comes in steps (tiles store
 * quarter metres), so on a step water heads for the nearest place where the next lower one begins, measured along the
 * channel: the usual way of draining flat ground in terrain analysis (priority flood, then distances within each flat).
 * Lakes, the sea and water whose way out is not within reach stand still.
 */
final class Current {
    static final short STILL = Short.MIN_VALUE;
    private static final int SIZE = EarthTile.SIZE;
    /** How far past the tile water is followed, in pixels. Neighbouring tiles see the same water there and so agree. */
    private static final int MARGIN = 256, WIDTH = SIZE + 2 * MARGIN;
    /** Close up; and for rivers too level to show their fall within a kilometre, 16 m a pixel. */
    private static final int[] LEVELS = {0, 2};
    /** Falls gentler than this are taken for a lake's, in metres per metre. */
    private static final double[] GENTLEST = {3e-4, 4e-5};
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1}, DZ = {0, 0, 1, -1, 1, -1, 1, -1};
    private static final int FAR = Integer.MAX_VALUE;

    private final Land land;
    private final TileCache<short[]> headings = new TileCache<>(96);

    Current(Land land) { this.land = land; }

    /** Heading downstream at a column with water, in 1/32767 of half a turn from east towards south, or {@link #STILL}. */
    short at(int x, int z) {
        for (int level : LEVELS) {
            int px = Math.floorDiv(x, 1 << 2 * level), pz = Math.floorDiv(z, 1 << 2 * level);
            int tx = Math.floorDiv(px, SIZE), tz = Math.floorDiv(pz, SIZE);
            short[] tile;
            try {
                tile = headings.get(level, tx, tz, () -> work(level, tx, tz));
            } catch (TileSource.Missing later) {
                return STILL;   // asked again next time; land must not wait for it
            }
            if (tile == null) continue;
            short heading = tile[(pz - tz * SIZE) * SIZE + px - tx * SIZE];
            if (heading != STILL) return heading;
        }
        return STILL;
    }

    /** Headings of a tile, or null where nothing flows. */
    private short[] work(int index, int tx, int tz) {
        EarthTile[] around = new EarthTile[9];
        boolean wet = false;
        for (int n = 0; n < 9; n++) {
            around[n] = land.tile(index, tx + n % 3 - 1, tz + n / 3 - 1);
            if (n == 4 && (around[4] == null || around[4].water == null)) return null;
        }
        // Water levels in steps of an eighth of a metre; sea and dry pixels are left out.
        int[] step = new int[WIDTH * WIDTH];
        int[] wetPixels = new int[1 << 14];
        int count = 0;
        for (int row = 0; row < WIDTH; row++) for (int col = 0; col < WIDTH; col++) {
            int i = row * WIDTH + col, c = col - MARGIN, r = row - MARGIN;
            EarthTile from = around[(r < 0 ? 0 : r < SIZE ? 3 : 6) + (c < 0 ? 0 : c < SIZE ? 1 : 2)];
            double metres = from == null ? Double.NaN : from.waterAt(c & SIZE - 1, r & SIZE - 1);
            if (Double.isNaN(metres) || metres == land.sea) { step[i] = FAR; continue; }
            step[i] = (int) Math.round(metres * 8);
            if (count == wetPixels.length) wetPixels = Arrays.copyOf(wetPixels, count * 2);
            wetPixels[count++] = i;
            wet |= c >= 0 && r >= 0 && c < SIZE && r < SIZE;
        }
        if (!wet) return null;
        wetPixels = Arrays.copyOf(wetPixels, count);
        drain(step, wetPixels);

        // Within a step of the surface: how far to where it falls, and how far from where water comes in.
        int[] out = new int[WIDTH * WIDTH], in = new int[WIDTH * WIDTH];
        distances(step, wetPixels, out, -1);
        distances(step, wetPixels, in, 1);
        boolean[] lake = lakes(step, wetPixels, out, in);
        float[] east = new float[WIDTH * WIDTH], south = new float[WIDTH * WIDTH];
        double spacing = 1 << 2 * index, gentlest = GENTLEST[index == 0 ? 0 : 1];
        for (int i : wetPixels) {
            int col = i % WIDTH, row = i / WIDTH;
            if (lake[i]) continue;
            boolean leads = out[i] != FAR;
            // A stretch that ends within reach without falling still leads away from where its water comes in.
            if (!leads && (in[i] == FAR || in[i] > 60 || index > 0)) continue;
            double drop = 0.25, length = (leads ? out[i] : 60) + (in[i] == FAR ? out[i] : in[i]);
            if (drop / (length * spacing) < gentlest) continue;
            double e = 0, s = 0;
            for (int n = 0; n < 8; n++) {
                int c = col + DX[n], r = row + DZ[n];
                if (c < 0 || r < 0 || c >= WIDTH || r >= WIDTH) continue;
                int j = r * WIDTH + c;
                if (step[j] == FAR) continue;
                double toward;
                if (step[j] != step[i]) toward = Math.clamp(step[i] - step[j], -1, 1) * 2;
                else if (leads) toward = out[j] == FAR ? 0 : out[i] - out[j];
                else toward = in[j] == FAR ? 0 : in[j] - in[i];
                double unit = n < 4 ? 1 : 0.7071;
                e += toward * DX[n] * unit; s += toward * DZ[n] * unit;
            }
            double size = Math.hypot(e, s);
            if (size < 1e-6) continue;
            east[i] = (float) (e / size); south[i] = (float) (s / size);
        }
        alongBanks(step, wetPixels, out, in, east, south);
        smooth(step, east, south, 3);
        smooth(step, east, south, 4);

        short[] made = new short[SIZE * SIZE];
        boolean any = false;
        for (int row = 0; row < SIZE; row++) for (int col = 0; col < SIZE; col++) {
            int i = (row + MARGIN) * WIDTH + col + MARGIN;
            boolean flows = step[i] != FAR && Math.hypot(east[i], south[i]) > 0.15;
            made[row * SIZE + col] = flows ? (short) Math.round(Math.atan2(south[i], east[i]) / Math.PI * 32767) : STILL;
            any |= flows;
        }
        return any ? made : null;
    }

    /**
     * Raises hollows in the surface to the level they spill over at, so that all water has a way down to the lowest
     * place of its own body of water or out over the window's edge.
     */
    private static void drain(int[] step, int[] wetPixels) {
        boolean[] seen = new boolean[step.length];
        // A heap of level << 20 | pixel; the window has 2^20 pixels.
        java.util.PriorityQueue<Long> next = new java.util.PriorityQueue<>();
        int[] body = new int[wetPixels.length];
        boolean[] labelled = new boolean[step.length];
        for (int start : wetPixels) {
            if (labelled[start]) continue;
            int size = 0, lowest = start;
            body[size++] = start; labelled[start] = true;
            for (int k = 0; k < size; k++) {
                int i = body[k], col = i % WIDTH, row = i / WIDTH;
                if (step[i] < step[lowest]) lowest = i;
                for (int n = 0; n < 8; n++) {
                    int c = col + DX[n], r = row + DZ[n];
                    if (c < 0 || r < 0 || c >= WIDTH || r >= WIDTH) { if (n < 4 && !seen[i]) { seen[i] = true; next.add((long) step[i] << 20 | i); } continue; }
                    int j = r * WIDTH + c;
                    if (step[j] != FAR && !labelled[j]) { labelled[j] = true; body[size++] = j; }
                }
            }
            if (!seen[lowest]) { seen[lowest] = true; next.add((long) step[lowest] << 20 | lowest); }
        }
        int[] level = new int[wetPixels.length];
        while (!next.isEmpty()) {
            long top = next.poll();
            int i = (int) (top & (1 << 20) - 1), col = i % WIDTH, row = i / WIDTH, head = 0, tail = 0;
            // Pixels no higher than this one are done at once, without going through the heap.
            level[tail++] = i;
            while (head < tail) {
                i = level[head++]; col = i % WIDTH; row = i / WIDTH;
                for (int n = 0; n < 8; n++) {
                    int c = col + DX[n], r = row + DZ[n];
                    if (c < 0 || r < 0 || c >= WIDTH || r >= WIDTH) continue;
                    int j = r * WIDTH + c;
                    if (step[j] == FAR || seen[j]) continue;
                    seen[j] = true;
                    if (step[j] <= step[i]) { step[j] = step[i]; level[tail++] = j; }
                    else next.add((long) step[j] << 20 | j);
                }
            }
        }
    }

    /** Steps to the nearest pixel of the same level that touches a lower (sign -1) or higher (sign 1) one. */
    private static void distances(int[] step, int[] wetPixels, int[] away, int sign) {
        Arrays.fill(away, FAR);
        int[] queue = new int[wetPixels.length];
        int head = 0, tail = 0;
        for (int pass = 0; pass < 2; pass++) {
            int end = pass == 0 ? wetPixels.length : Integer.MAX_VALUE;
            for (int k = 0; pass == 0 ? k < end : head < tail; k++) {
                int i = pass == 0 ? wetPixels[k] : queue[head++], col = i % WIDTH, row = i / WIDTH;
                for (int n = 0; n < 8; n++) {
                    int c = col + DX[n], r = row + DZ[n];
                    if (c < 0 || r < 0 || c >= WIDTH || r >= WIDTH) continue;
                    int j = r * WIDTH + c;
                    if (step[j] == FAR) continue;
                    if (pass == 0) {
                        if ((step[j] - step[i]) * sign > 0) { away[i] = 1; queue[tail++] = i; break; }
                    } else if (step[j] == step[i] && away[j] == FAR) { away[j] = away[i] + 1; queue[tail++] = j; }
                }
            }
        }
    }

    /**
     * Pixels of steps that are lakes. A river's step ends over its whole width; a lake is far wider than its way out, so
     * its water hardly moves. Pools a few blocks across do not count.
     */
    private static boolean[] lakes(int[] step, int[] wetPixels, int[] out, int[] in) {
        boolean[] lake = new boolean[step.length], seen = new boolean[step.length];
        int[] flat = new int[wetPixels.length];
        for (int start : wetPixels) {
            if (seen[start]) continue;
            int size = 0, exit = 0, reach = 0, from = 0;
            flat[size++] = start; seen[start] = true;
            for (int k = 0; k < size; k++) {
                int i = flat[k], col = i % WIDTH, row = i / WIDTH;
                if (out[i] == 1) exit++;
                if (out[i] != FAR) reach = Math.max(reach, out[i]);
                if (in[i] != FAR) from = Math.max(from, in[i]);
                for (int n = 0; n < 8; n++) {
                    int c = col + DX[n], r = row + DZ[n];
                    if (c < 0 || r < 0 || c >= WIDTH || r >= WIDTH) continue;
                    int j = r * WIDTH + c;
                    if (step[j] == step[i] && !seen[j]) { seen[j] = true; flat[size++] = j; }
                }
            }
            if (size < 1200 || (double) exit * Math.max(reach, from) > 0.25 * size) continue;
            for (int k = 0; k < size; k++) lake[flat[k]] = true;
        }
        return lake;
    }

    /** Cells of {@link #alongBanks}, in pixels, and how many times their levels are evened out. */
    private static final int CELL = 4, CELLS = WIDTH / CELL, ROUNDS = 1200;

    /**
     * Wide rivers: surveys of their surface are rough, and distances counted in pixels favour some headings. So their
     * levels are evened out as heat spreads, never through a bank, which leaves a fall that runs along the banks.
     */
    private static void alongBanks(int[] step, int[] wetPixels, int[] out, int[] in, float[] east, float[] south) {
        float[] level = new float[CELLS * CELLS];
        byte[] wet = new byte[CELLS * CELLS];
        for (int i : wetPixels) {
            int cell = i / WIDTH / CELL * CELLS + i % WIDTH / CELL;
            // Between two edges of a step the surface falls evenly.
            float part = out[i] == FAR || in[i] == FAR ? 0.5f : out[i] / (float) (out[i] + in[i]);
            level[cell] += step[i] + 2 * part;
            wet[cell]++;
        }
        int[] cells = new int[CELLS * CELLS], around = new int[4 * CELLS * CELLS];
        boolean[] wide = new boolean[CELLS * CELLS];
        int count = 0;
        for (int row = 1; row < CELLS - 1; row++) for (int col = 1; col < CELLS - 1; col++) {
            int c = row * CELLS + col;
            if (wet[c] < CELL * CELL / 2) continue;
            boolean open = true;
            for (int n = 0; n < 8; n++) open &= wet[c + DZ[n] * CELLS + DX[n]] >= CELL * CELL / 2;
            if (open) for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
                int r = row + dz, q = col + dx;
                if (r >= 0 && q >= 0 && r < CELLS && q < CELLS) wide[r * CELLS + q] = true;
            }
            cells[count++] = c;
        }
        for (int c = 0; c < level.length; c++) if (wet[c] > 0) level[c] /= wet[c];
        for (int k = 0; k < count; k++) for (int n = 0; n < 4; n++) {
            int j = cells[k] + DZ[n] * CELLS + DX[n];
            around[k * 4 + n] = wet[j] >= CELL * CELL / 2 ? j : cells[k];
        }
        lowerHumps(level, cells, count, around);
        float[] next = level.clone();
        for (int round = 0; round < ROUNDS; round++) {
            for (int k = 0; k < count; k++) {
                int a = k * 4;
                next[cells[k]] = 0.2f * (level[cells[k]] + level[around[a]] + level[around[a + 1]] + level[around[a + 2]] + level[around[a + 3]]);
            }
            float[] swap = level; level = next; next = swap;
        }
        float[] e = new float[CELLS * CELLS], s = new float[CELLS * CELLS];
        for (int k = 0; k < count; k++) {
            int c = cells[k], a = k * 4;
            if (!wide[c]) continue;
            // One-sided at a bank, where the missing neighbour stands in for the cell itself.
            e[c] = (level[around[a + 1]] - level[around[a]]) / Math.max(1, (around[a] != c ? 1 : 0) + (around[a + 1] != c ? 1 : 0));
            s[c] = (level[around[a + 3]] - level[around[a + 2]]) / Math.max(1, (around[a + 2] != c ? 1 : 0) + (around[a + 3] != c ? 1 : 0));
        }
        for (int i : wetPixels) {
            int c = i / WIDTH / CELL * CELLS + i % WIDTH / CELL;
            double size = Math.hypot(e[c], s[c]);
            if (east[i] == 0 && south[i] == 0 || size < 1e-5) continue;
            east[i] = (float) (e[c] / size); south[i] = (float) (s[c] / size);
        }
    }

    /**
     * Humps in the survey, such as what is left of a bridge, would send water both ways. Every top is taken down by
     * {@link #HUMP}, or as far as the way over to higher water: real slopes stay as they are, and small humps go flat.
     */
    private static void lowerHumps(float[] level, int[] cells, int count, int[] around) {
        record Cell(float level, int k) {}
        int[] index = new int[level.length];
        float[] low = level.clone();
        java.util.PriorityQueue<Cell> next = new java.util.PriorityQueue<>((a, b) -> Float.compare(b.level, a.level));
        for (int k = 0; k < count; k++) {
            int c = cells[k], col = c % CELLS, row = c / CELLS;
            index[c] = k;
            // Water may come in over the window's edge.
            if (col > 1 && row > 1 && col < CELLS - 2 && row < CELLS - 2) low[c] -= HUMP;
            next.add(new Cell(low[c], k));
        }
        while (!next.isEmpty()) {
            Cell top = next.poll();
            if (top.level < low[cells[top.k]]) continue;
            for (int n = 0; n < 4; n++) {
                int j = around[top.k * 4 + n];
                float over = Math.min(level[j], top.level);
                if (over > low[j]) { low[j] = over; next.add(new Cell(over, index[j])); }
            }
        }
        System.arraycopy(low, 0, level, 0, low.length);
    }
    /** In eighths of a metre. */
    private static final float HUMP = 12;

    /** Mean of the headings over a (2 * reach + 1) square of water. */
    private static void smooth(int[] step, float[] east, float[] south, int reach) {
        for (float[] part : new float[][]{east, south}) {
            float[] line = new float[part.length];
            for (int pass = 0; pass < 2; pass++) {
                int along = pass == 0 ? 1 : WIDTH, across = pass == 0 ? WIDTH : 1;
                float[] from = pass == 0 ? part : line, to = pass == 0 ? line : part;
                for (int a = 0; a < WIDTH; a++) {
                    float sum = 0;
                    for (int b = -reach; b < WIDTH; b++) {
                        int add = b + reach, drop = b - reach - 1;
                        if (add < WIDTH) sum += from[a * across + add * along];
                        if (drop >= 0) sum -= from[a * across + drop * along];
                        if (b >= 0) to[a * across + b * along] = sum;
                    }
                }
            }
        }
        for (int i = 0; i < step.length; i++) {
            double size = Math.hypot(east[i], south[i]);
            if (step[i] == FAR || size < 0.3) { east[i] = south[i] = 0; continue; }
            east[i] /= (float) size; south[i] /= (float) size;
        }
    }
}
