package dev.elysium.projector;

import java.util.Random;

/**
 * What is thrown: tables of signs that shift about by whole cells, loose signs that dart between them, and a set of
 * broken rings that wanders until someone stands in the light, and then settles on them. Dots fade after they go
 * out, so everything that moves leaves a trail. No words anywhere: the signs are ours, mean nothing, and are never
 * the same set in two projectors. Knows nothing of the game, so tools can draw it.
 */
public final class Picture {
    public static final int W = 224, H = 144;
    private static final int CELL = 8;

    /** How bright each dot is, row by row from the top left. */
    public final float[] light = new float[W * H];
    private final Random r;
    private final int[] signs = new int[24];
    private final Table[] tables;
    private final Loose[] loose;
    private final double[] rings;
    private double fx = W / 2.0, fy = H / 2.0, wx = fx, wy = fy, held;
    private int t, dark, burst;
    /** Whether it has dropped out just now. */
    public boolean off;

    private final class Table {
        int x, y, w, h, tx, ty, wait, mark;
        int[] cells;
        Table() { fresh(); x = tx; y = ty; }
        void fresh() {
            w = 2 + r.nextInt(5); h = 2 + r.nextInt(4);
            cells = new int[w * h];
            for (int i = 0; i < cells.length; i++) cells[i] = r.nextInt(5) == 0 ? -1 : r.nextInt(signs.length);
            aim();
        }
        void aim() { tx = 1 + r.nextInt(W / CELL - w - 1); ty = 1 + r.nextInt(H / CELL - h - 1); wait = 25 + r.nextInt(90); }
        void step() {
            if (x != tx || y != ty) {
                // Along one side, then the other, a cell at a time.
                if (t % 2 == 0) { if (x != tx) x += Integer.signum(tx - x); else y += Integer.signum(ty - y); }
            } else if (--wait < 0) {
                if (r.nextInt(3) == 0) { int ox = x, oy = y; fresh(); x = Math.min(ox, W / CELL - w); y = Math.min(oy, H / CELL - h); } else aim();
            }
            if (r.nextInt(4) == 0) cells[r.nextInt(cells.length)] = r.nextInt(signs.length);
            if (t % 7 == 0) mark = r.nextInt(cells.length);
        }
        void draw() {
            for (int i = 0; i < cells.length; i++) if (cells[i] >= 0) sign(cells[i], (x + i % w) * CELL, (y + i / w) * CELL, 1, i == mark ? 1 : 0.42f);
            // Corner ticks to hold it together.
            int x0 = x * CELL - 3, y0 = y * CELL - 3, x1 = (x + w) * CELL + 1, y1 = (y + h) * CELL + 1;
            for (int i = 0; i < 4; i++) {
                for (int[] c : new int[][]{{x0 + i, y0}, {x0, y0 + i}, {x1 - i, y0}, {x1, y0 + i}, {x0 + i, y1}, {x0, y1 - i}, {x1 - i, y1}, {x1, y1 - i}}) dot(c[0], c[1], 0.5f);
            }
        }
    }

    private final class Loose {
        int x = r.nextInt(W / CELL), y = r.nextInt(H / CELL), sign = r.nextInt(signs.length), size = r.nextInt(3) == 0 ? 2 : 1, run, dx, dy;
        void step() {
            if (run-- <= 0) {
                run = r.nextInt(3) == 0 ? 3 + r.nextInt(9) : -r.nextInt(3);
                int d = r.nextInt(4);
                dx = d == 0 ? 1 : d == 1 ? -1 : 0; dy = d == 2 ? 1 : d == 3 ? -1 : 0;
                if (r.nextInt(3) == 0) sign = r.nextInt(signs.length);
            } else {
                x = Math.floorMod(x + dx, W / CELL); y = Math.floorMod(y + dy, H / CELL);
            }
        }
        void draw() { sign(sign, x * CELL, y * CELL, size, 0.85f); }
    }

    public Picture(long seed) {
        r = new Random(seed);
        // Each sign is a few strokes in a five by five square, half of them mirrored.
        for (int s = 0; s < signs.length; s++) {
            int bits = 0;
            for (int k = 2 + r.nextInt(3); k > 0; k--) {
                int at = r.nextInt(5), from = r.nextInt(3), to = from + 2 + r.nextInt(3);
                boolean across = r.nextBoolean();
                for (int i = from; i < Math.min(5, to); i++) bits |= 1 << (across ? at * 5 + i : i * 5 + at);
            }
            if (r.nextBoolean()) for (int y = 0; y < 5; y++) for (int x = 0; x < 2; x++) if ((bits >> y * 5 + x & 1) != 0) bits |= 1 << y * 5 + 4 - x;
            signs[s] = bits;
        }
        tables = new Table[2 + r.nextInt(3)];
        for (int i = 0; i < tables.length; i++) tables[i] = new Table();
        loose = new Loose[4 + r.nextInt(6)];
        for (int i = 0; i < loose.length; i++) loose[i] = new Loose();
        // A ring is a radius, a speed, how many gaps, how wide they are, and whether it has teeth.
        rings = new double[5 * (2 + r.nextInt(4))];
        double size = 7 + r.nextInt(6);
        for (int i = 0; i < rings.length; i += 5) {
            rings[i] = size;
            rings[i + 1] = (r.nextBoolean() ? 1 : -1) * (0.008 + r.nextDouble() * 0.05);
            rings[i + 2] = 1 + r.nextInt(5);
            rings[i + 3] = 0.1 + r.nextDouble() * 0.55;
            rings[i + 4] = r.nextInt(3);
            size += 3 + r.nextInt(8);
        }
    }

    /** One step, a tenth of a second. Where someone stands in the light, in dots; or not a number. */
    public void step(double px, double py) {
        t++;
        // Old and failing: now and then it drops out, or stutters.
        if (dark > 0) dark--;
        else if (r.nextInt(260) == 0) dark = 4 + r.nextInt(16);
        else if (r.nextInt(50) == 0) burst = 3 + r.nextInt(4);
        if (burst > 0) burst--;
        off = dark > 0 && r.nextInt(6) != 0 || burst > 0 && t % 2 == 0;
        for (int i = 0; i < light.length; i++) light[i] *= off ? 0.25f : 0.58f;
        for (Table a : tables) a.step();
        for (Loose a : loose) a.step();
        boolean seen = !Double.isNaN(px);
        held += ((seen ? 1 : 0) - held) * 0.08;
        if (!seen && t % 70 == 0) { wx = 30 + r.nextInt(W - 60); wy = 30 + r.nextInt(H - 60); }
        fx += ((seen ? px : wx) - fx) * (seen ? 0.12 : 0.04);
        fy += ((seen ? py : wy) - fy) * (seen ? 0.12 : 0.04);
        if (off) return;
        for (Table a : tables) a.draw();
        for (Loose a : loose) a.draw();
        rings();
        // A line from the rings out to one table, square cornered.
        Table to = tables[t / 90 % tables.length];
        int ex = to.x * CELL - 4, ey = to.y * CELL + 2, cx = (int) fx, cy = (int) fy;
        double last = rings[rings.length - 5] + 3;
        for (int x = Math.min(ex, cx); x <= Math.max(ex, cx); x++) if (Math.hypot(x - cx, ey - cy) > last && x % 3 != 0) dot(x, ey, 0.32f);
        for (int y = Math.min(ey, cy); y <= Math.max(ey, cy); y++) if (Math.abs(y - cy) > last && y % 3 != 0) dot(cx, y, 0.32f);
    }

    private void rings() {
        // Drawn in close about whoever it has found.
        double tight = 1 - 0.35 * held;
        for (int i = 0; i < rings.length; i += 5) {
            double size = rings[i] * tight, turn = t * rings[i + 1] * (1 + held);
            int steps = (int) (size * 7);
            for (int k = 0; k < steps; k++) {
                double a = k * 2 * Math.PI / steps, part = (a + turn) * rings[i + 2] / (2 * Math.PI);
                if (part - Math.floor(part) < rings[i + 3]) continue;
                dot((int) Math.round(fx + Math.cos(a) * size), (int) Math.round(fy + Math.sin(a) * size), 0.8f);
                if (rings[i + 4] == 1 && k % 14 < 2) dot((int) Math.round(fx + Math.cos(a) * (size + 2)), (int) Math.round(fy + Math.sin(a) * (size + 2)), 0.6f);
            }
        }
    }

    private void sign(int s, int x, int y, int size, float bright) {
        for (int i = 0; i < 25; i++) if ((signs[s] >> i & 1) != 0) {
            for (int b = 0; b < size; b++) for (int a = 0; a < size; a++) dot(x + i % 5 * size + a, y + i / 5 * size + b, bright);
        }
    }

    private void dot(int x, int y, float bright) {
        if (x >= 0 && y >= 0 && x < W && y < H && light[y * W + x] < bright) light[y * W + x] = bright;
    }
}
