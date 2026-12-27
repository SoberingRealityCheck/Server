package dev.elysium.guide.client;

import java.util.Random;

/**
 * Turns a picture of an animal into a page of a naturalist's notebook, in four states of finish: loose pencil, inked and
 * hatched, partly washed with colour, and a finished colour plate. Everything is drawn from the seed, so a plate keeps its
 * own hand each time the book is opened. Pixels are ARGB, not premultiplied, and the paper shows through.
 */
final class Sketch {
    static final int PENCIL = 1, INKED = 2, WASHED = 3, PLATE = 4;
    private static final int LEAD = 0x5a5149, INK = 0x33241a;

    private final int w, h;
    private final float[] red, green, blue, cover, light, edge;
    private final int seed;
    private final float[] r, g, b, a;                 // the page, colour and how much of it

    private Sketch(int[] argb, int w, int h, long seed) {
        this.w = w;
        this.h = h;
        this.seed = new Random(seed).nextInt();
        int n = w * h;
        red = new float[n]; green = new float[n]; blue = new float[n]; cover = new float[n];
        r = new float[n]; g = new float[n]; b = new float[n]; a = new float[n];
        for (int i = 0; i < n; i++) {
            float k = (argb[i] >>> 24) > 100 ? 1 : 0;
            cover[i] = k;
            red[i] = (argb[i] >> 16 & 255) / 255f * k;
            green[i] = (argb[i] >> 8 & 255) / 255f * k;
            blue[i] = (argb[i] & 255) / 255f * k;
        }
        // Texture pixels are not something a pencil would follow: soften them, keeping the shapes and the shading.
        int soft = Math.max(1, Math.round(w / 170f));
        float[] mass = blur(cover, soft);
        for (float[] c : new float[][]{red, green, blue}) {
            float[] s = blur(c, soft);
            for (int i = 0; i < n; i++) c[i] = cover[i] == 0 ? 0 : s[i] / Math.max(0.05f, mass[i]);
        }
        light = new float[n];
        for (int i = 0; i < n; i++) light[i] = 0.3f * red[i] + 0.59f * green[i] + 0.11f * blue[i];
        edge = edges();
    }

    /** The drawing at one state of finish. */
    static int[] draw(int[] argb, int w, int h, int stage, long seed) {
        Sketch s = new Sketch(argb, w, h, seed);
        if (stage >= PLATE) s.ground();
        if (stage >= WASHED) s.wash(stage >= PLATE);
        if (stage == PENCIL) {
            s.lines(LEAD, 0.62f, 2.6f, 1, 0.2f);
            s.lines(LEAD, 0.42f, 4.4f, 2, 0.5f);
            s.hatch(LEAD, 0.24f, 0.3f, 1);
        } else {
            s.hatch(INK, stage == PLATE ? 0.2f : 0.5f, stage == INKED ? 0.52f : 0.4f, 1);
            if (stage < PLATE) s.hatch(INK, 0.4f, 0.24f, -1);
            s.lines(INK, stage == PLATE ? 0.75f : 0.92f, 1.2f, 3, stage == WASHED ? 0.1f : 0.02f);
            if (stage == INKED) s.lines(LEAD, 0.25f, 4, 1, 0.45f);
        }
        return s.page();
    }

    /** Where the picture's outline and its stronger inner shapes run, 0 to 1. */
    private float[] edges() {
        float[] out = new float[w * h], smooth = blur(light, Math.max(1, w / 150));
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
            int i = y * w + x;
            boolean rim = cover[i] != cover[i + 1] || cover[i] != cover[i + w];
            if (rim) { out[i] = 1; continue; }
            if (cover[i] == 0 || cover[i - 1] == 0 || cover[i - w] == 0) continue;
            float dx = smooth[i + 1] - smooth[i - 1], dy = smooth[i + w] - smooth[i - w];
            float d = (float) Math.sqrt(dx * dx + dy * dy) / (0.35f + smooth[i]);      // dark hides have folds too
            // only the crest of a slope, so a soft edge gives one line
            int step = Math.abs(dx) > Math.abs(dy) ? 1 : w;
            if (d > 0.045f && d >= slope(smooth, i - step) && d >= slope(smooth, i + step)) out[i] = Math.min(0.75f, d * 6);
        }
        return out;
    }

    private float slope(float[] v, int i) {
        if (i - w < 0 || i + w >= v.length || i < 1) return 0;
        float dx = v[i + 1] - v[i - 1], dy = v[i + w] - v[i - w];
        return (float) Math.sqrt(dx * dx + dy * dy) / (0.35f + v[i]);
    }

    /** One pass of the outlines, the hand straying by up to stray pixels and lifting off the paper for a share of them. */
    private void lines(int colour, float strength, float stray, int pass, float lift) {
        float u = w / 340f;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float ox = (noise(x / (34 * u), y / (34 * u), pass * 7) - 0.5f) * 2 * stray * u;
            float oy = (noise(x / (34 * u), y / (34 * u), pass * 7 + 1) - 0.5f) * 2 * stray * u;
            float weight = noise(x / (22 * u), y / (22 * u), pass * 7 + 2);
            float reach = (0.75f + weight * 0.8f) * u, best = 0;
            int k = (int) Math.ceil(reach);
            for (int dy = -k; dy <= k; dy++) for (int dx = -k; dx <= k; dx++) {
                int sx = Math.round(x + ox) + dx, sy = Math.round(y + oy) + dy;
                if (sx < 0 || sy < 0 || sx >= w || sy >= h) continue;
                float near = 1 - (float) Math.sqrt(dx * dx + dy * dy) / (reach + 0.6f);
                if (near > 0) best = Math.max(best, edge[sy * w + sx] * Math.min(1, near * 1.7f));
            }
            if (best <= 0) continue;
            float pressed = clamp((weight - lift) * 5 + 0.4f) * (0.72f + 0.28f * grain(x, y));
            lay(y * w + x, colour, best * strength * pressed);
        }
    }

    /** Slanting strokes over everything darker than a level, closer together where it is darker still. */
    private void hatch(int colour, float strength, float level, int lean) {
        float u = w / 340f, gap = 5.2f * u;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            if (cover[i] == 0) continue;
            float dark = clamp((level + (noise(x / (26 * u), y / (26 * u), 40) - 0.5f) * 0.14f - light[i]) * 6);
            if (dark <= 0) continue;
            float along = (x * 0.62f + lean * y) + (noise(x / (40 * u), y / (40 * u), 41 + lean) - 0.5f) * 9 * u;
            float off = Math.abs(along / gap - Math.round(along / gap)) * gap;
            float stroke = clamp(1.1f * u - off + 0.35f);
            lay(i, colour, stroke * dark * strength * (0.6f + 0.4f * grain(x, y)));
        }
    }

    /** Watercolour: thin and pooled at the rim of each patch. An unfinished one stops short of part of the animal. */
    private void wash(boolean finished) {
        Random pick = new Random(seed * 31L + 5);
        double turn = pick.nextDouble() * Math.PI * 2;
        float cx = (float) Math.cos(turn), cy = (float) Math.sin(turn) * 0.6f, u = w / 340f;
        float[] put = new float[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            // the brush strays over the line here and there and leaves a little paper bare elsewhere
            int sx = Math.round(x + (noise(x / (30 * u), y / (30 * u), 50) - 0.5f) * 7 * u), sy = Math.round(y + (noise(x / (30 * u), y / (30 * u), 51) - 0.5f) * 7 * u);
            if (sx < 0 || sy < 0 || sx >= w || sy >= h) continue;
            float in = finished ? Math.max(cover[y * w + x], cover[sy * w + sx] * 0.6f) : cover[sy * w + sx];
            if (!finished) {
                float side = ((x - w / 2f) * cx + (y - h / 2f) * cy) / (w * 0.5f) + (noise(x / (46 * u), y / (46 * u), 52) - 0.5f) * 0.9f;
                in *= clamp((0.16f - side) * 14);
            }
            put[y * w + x] = in;
        }
        float[] inner = blur(put, Math.max(2, Math.round(4 * u)));
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x;
            if (put[i] <= 0.02f) continue;
            int from = cover[i] > 0 ? i : nearest(x, y);
            if (from < 0) continue;
            float pool = clamp((0.8f - inner[i]) * 1.6f), mottle = noise(x / (18 * u), y / (18 * u), 53) - 0.5f;
            float shade = 1 + mottle * 0.14f - pool * 0.13f + (grain(x, y) - 0.5f) * 0.07f;
            // paint on cream paper: a step lighter and greyer than the hide itself when the plate is unfinished
            float k = finished ? 1.12f : 1.2f, grey = light[from], keep = finished ? 0.95f : 0.8f;
            float cr = (grey + (red[from] - grey) * keep) * k * shade, cg = (grey + (green[from] - grey) * keep) * k * shade, cb = (grey + (blue[from] - grey) * keep) * k * shade;
            lay(i, cr, cg, cb, put[i] * clamp((finished ? 0.94f : 0.7f) + pool * 0.12f + mottle * 0.16f));
        }
    }

    private int nearest(int x, int y) {
        int reach = Math.max(3, w / 60), best = -1, far = Integer.MAX_VALUE;
        for (int dy = -reach; dy <= reach; dy++) for (int dx = -reach; dx <= reach; dx++) {
            int sx = x + dx, sy = y + dy, d = dx * dx + dy * dy;
            if (sx < 0 || sy < 0 || sx >= w || sy >= h || d >= far || cover[sy * w + sx] == 0) continue;
            far = d;
            best = sy * w + sx;
        }
        return best;
    }

    /** A loose wash of ground under a finished plate, with a few blades of grass. */
    private void ground() {
        int foot = 0, left = w, right = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (cover[y * w + x] > 0) { foot = Math.max(foot, y); left = Math.min(left, x); right = Math.max(right, x); }
        if (right <= left) return;
        float u = w / 340f, mid = (left + right) / 2f, half = (right - left) * 0.5f + 16 * u;
        for (int y = Math.max(0, (int) (foot - 13 * u)); y < h; y++) for (int x = 0; x < w; x++) {
            float dx = (x - mid) / half, dy = (y - foot + 2 * u) / (11 * u);
            float d = dx * dx + dy * dy + (noise(x / (28 * u), y / (12 * u), 60) - 0.5f) * 0.8f;
            lay(y * w + x, 0.62f, 0.55f, 0.36f, clamp((1 - d) * 3) * 0.42f * (0.8f + 0.2f * grain(x, y)));
        }
        Random pick = new Random(seed * 17L + 3);
        for (int i = 0, n = 9 + pick.nextInt(12); i < n; i++) {
            float bx = mid + (pick.nextFloat() * 2 - 1) * half * 0.95f, by = foot + (pick.nextFloat() * 6 - 2) * u;
            for (int blade = 1 + pick.nextInt(4); blade > 0; blade--) {
                float lean = (pick.nextFloat() - 0.5f) * 1.1f, tall = (6 + pick.nextFloat() * 12) * u;
                for (float t = 0; t < 1; t += 0.5f / tall) {
                    int x = Math.round(bx + lean * t * t * tall), y = Math.round(by - t * tall);
                    if (x >= 0 && y >= 0 && x < w && y < h) lay(y * w + x, 0.36f, 0.34f, 0.18f, 0.5f * (1 - t * 0.6f));
                }
            }
        }
    }

    // ---- paper and paint

    private void lay(int i, int colour, float k) { lay(i, (colour >> 16 & 255) / 255f, (colour >> 8 & 255) / 255f, (colour & 255) / 255f, k); }

    private void lay(int i, float cr, float cg, float cb, float k) {
        if (k <= 0) return;
        k = Math.min(1, k);
        float under = a[i] * (1 - k), all = under + k;
        r[i] = (r[i] * under + cr * k) / all;
        g[i] = (g[i] * under + cg * k) / all;
        b[i] = (b[i] * under + cb * k) / all;
        a[i] = all;
    }

    private int[] page() {
        int[] out = new int[w * h];
        for (int i = 0; i < out.length; i++) out[i] = to(a[i]) << 24 | to(r[i]) << 16 | to(g[i]) << 8 | to(b[i]);
        return out;
    }

    private static int to(float v) { return Math.round(clamp(v) * 255); }
    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }

    private float grain(int x, int y) { return hash(x, y, 90) * 0.55f + noise(x / 2.3f, y / 2.3f, 91) * 0.45f; }

    private float hash(int x, int y, int layer) {
        int n = x * 374761393 + y * 668265263 + (seed + layer * 1013) * 1274126177;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xffff) / 65535f;
    }

    private float noise(float x, float y, int layer) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        float top = hash(ix, iy, layer) * (1 - fx) + hash(ix + 1, iy, layer) * fx;
        return top * (1 - fy) + (hash(ix, iy + 1, layer) * (1 - fx) + hash(ix + 1, iy + 1, layer) * fx) * fy;
    }

    private float[] blur(float[] v, int reach) {
        float[] across = new float[v.length], out = new float[v.length];
        float k = 1f / (2 * reach + 1);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float sum = 0;
            for (int d = -reach; d <= reach; d++) sum += v[y * w + Math.max(0, Math.min(w - 1, x + d))];
            across[y * w + x] = sum * k;
        }
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float sum = 0;
            for (int d = -reach; d <= reach; d++) sum += across[Math.max(0, Math.min(h - 1, y + d)) * w + x];
            out[y * w + x] = sum * k;
        }
        return out;
    }
}
