package dev.elysium.earth.gen;

import dev.elysium.earth.EarthTile;

/**
 * Evens out the surveyed surface of rivers from bank to bank. Surveys tilt a little across the channel, and where that
 * passes a half metre the water of one side would stand a block above the other for hundreds of metres. Levels spread
 * within the water as heat does, never through a bank: what is left falls along the river, so its steps run across.
 */
final class RiverLevels {
    /** Pixels along the side of a cell, and the rounds of spreading at a metre a pixel: enough for rivers up to about 100 m wide. */
    private static final int CELL = 4, ROUNDS = 400;
    /** A larger fall between two cells, in metres, is a dam or a waterfall, and stays. Banks caught by the survey are gentler. */
    private static final double FALL = 1.5;

    private RiverLevels() {}

    /**
     * @param level water surface of a square of {@code w} by {@code w} pixels as a tile stores it, or {@link EarthTile#DRY}; changed in place
     * @param metres of a stored unit
     * @param offset of the stored values
     * @param spacing metres a pixel
     */
    static void even(short[] level, int w, float metres, float offset, int spacing) {
        if (!steps(level, metres, offset)) return;
        // Coarser cells pass a level on over a longer way each round.
        int size = CELL, rounds = Math.max(50, ROUNDS / (spacing * spacing));
        int cells = (w + size - 1) / size;
        float[] mean = new float[cells * cells];
        int[] wet = new int[cells * cells];
        for (int i = 0; i < level.length; i++) if (level[i] != EarthTile.DRY) {
            int c = i / w / size * cells + i % w / size;
            mean[c] += level[i]; wet[c]++;
        }
        for (int c = 0; c < mean.length; c++) if (wet[c] * 2 >= size * size) mean[c] /= wet[c]; else wet[c] = 0;

        // The cells inside the square, each with the neighbours it shares water with. Those on its edge keep their level.
        int[] inner = new int[mean.length], beside = new int[4 * mean.length], ways = {1, -1, cells, -cells};
        int count = 0;
        float fall = (float) (FALL / metres);
        for (int row = 1; row < cells - 1; row++) for (int col = 1; col < cells - 1; col++) {
            int c = row * cells + col;
            if (wet[c] == 0) continue;
            for (int n = 0; n < 4; n++) {
                int j = c + ways[n];
                beside[count * 4 + n] = wet[j] > 0 && Math.abs(mean[j] - mean[c]) < fall ? j : c;
            }
            inner[count++] = c;
        }
        float[] now = mean, next = mean.clone();
        for (int round = 0; round < rounds; round++) {
            for (int k = 0, a = 0; k < count; k++, a += 4)
                next[inner[k]] = 0.2f * (now[inner[k]] + now[beside[a]] + now[beside[a + 1]] + now[beside[a + 2]] + now[beside[a + 3]]);
            float[] swap = now; now = next; next = swap;
        }

        for (int i = 0; i < level.length; i++) if (level[i] != EarthTile.DRY) {
            // Straight between the middles of the cells that hold water at about this level.
            double u = (i % w + 0.5) / size - 0.5, v = (i / w + 0.5) / size - 0.5, sum = 0, weight = 0;
            int col = (int) Math.floor(u), row = (int) Math.floor(v);
            for (int n = 0; n < 4; n++) {
                int x = col + (n & 1), y = row + (n >> 1);
                if (x < 0 || y < 0 || x >= cells || y >= cells) continue;
                int c = y * cells + x;
                if (wet[c] == 0 || Math.abs(now[c] - level[i]) > 2 * fall) continue;
                double part = (1 - Math.abs(u - x)) * (1 - Math.abs(v - y)) + 1e-6;
                sum += part * now[c]; weight += part;
            }
            if (weight > 0) level[i] = (short) Math.round(sum / weight);
        }
    }

    /** Whether the water stands at more than one block height: still water needs no work. */
    private static boolean steps(short[] level, float metres, float offset) {
        long first = Long.MIN_VALUE;
        short last = EarthTile.DRY;
        for (short l : level) {
            if (l == last || l == EarthTile.DRY) continue;
            last = l;
            long block = Math.round((double) l * metres + offset);
            if (first == Long.MIN_VALUE) first = block; else if (block != first) return true;
        }
        return false;
    }
}
