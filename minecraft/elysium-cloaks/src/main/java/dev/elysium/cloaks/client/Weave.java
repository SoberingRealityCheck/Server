package dev.elysium.cloaks.client;

import dev.elysium.cloaks.Cut;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Paints the cloth of one piece from its weave number: the game's own wool, dyed, shaded in folds, with a few plain marks at the same size
 * of dot as skins and armour. Cloaks have a sewn patch or two and a running stitch, as old Japanese work clothes do; serapes
 * have the banded stripes and diamonds of the upper Rio Grande; capes a stepped border. Hems are torn. Only the ground
 * takes the dye; other threads keep their own colour.
 */
final class Weave {
    /** Texture dots to a model pixel, and model pixels to a cell of cloth. */
    static final int FINE = 1, CELL = 2 * FINE;
    /** Undyed cream, charcoal, madder, indigo, weld, walnut, moss, turquoise. */
    private static final int[] NATURAL = {0xE2D6BC, 0x3A322E, 0x94452F, 0x35506E, 0xC4923A, 0x65452F, 0x606B47, 0x4B8F88};
    private static final int CREAM = 0xE2D6BC;

    final int width, height;
    /** Top row of each trim, and of the clasp. */
    final int[] tops;
    final int[] argb;
    private final int[] wool;
    private final int dye;
    private final Random rng;
    private final int clothW, clothH;

    Weave(Cloth cloth, int dye, int[] wool) {
        this.dye = dye;
        this.wool = wool;
        rng = new Random(cloth.weave * 31337L + 17);
        clothW = (cloth.shape.cols - 1) * CELL;
        clothH = (cloth.shape.rows - 1) * CELL;
        tops = new int[cloth.trims.length + 1];
        int w = clothW, h = clothH;
        for (int i = 0; i < cloth.trims.length; i++) {
            tops[i] = h;
            w = Math.max(w, (cloth.trims[i].cols - 1) * CELL);
            h += (cloth.trims[i].rows - 1) * CELL;
        }
        tops[cloth.trims.length] = h;
        width = Math.max(w, 16);
        height = h + 4;
        argb = new int[width * height];
        ground(0, 0, clothW, clothH);
        switch (cloth.cut) {
            case CAPE -> cape();
            case CLOAK -> cloak();
            case SERAPE -> serape();
        }
        folds(0, 0, clothW, clothH, cloth.cut == Cut.SERAPE ? 0.8F : 1.4F, cloth.cut == Cut.SERAPE);
        if (cloth.cut == Cut.SERAPE) {
            fringe(true);
            fringe(false);
        } else {
            tear(0, 0, clothW, clothH, 2, 4);
        }
        if (rng.nextInt(3) == 0) hole();
        for (int i = 0; i < cloth.trims.length; i++) trim(cloth.trims[i], tops[i]);
        clasp(cloth.cut, tops[cloth.trims.length]);
        for (int y = 0; y < height - 4; y++) {
            for (int x = 0; x < width; x++) set(x, y, scale(get(x, y), 0.93F + 0.07F * (wool[(y & 15) * 16 + (x & 15)] & 255) / 233F));
        }
    }

    private int get(int x, int y) { return argb[y * width + x]; }

    private void set(int x, int y, int color) { argb[y * width + x] = argb[y * width + x] & 0xFF000000 | color & 0xFFFFFF; }

    private void thread(int x, int y, int color) { if (x >= 0 && y >= 0 && x < clothW && y < clothH) set(x, y, color); }

    private void cut(int x, int y) { argb[y * width + x] &= 0xFFFFFF; }

    private boolean gone(int x, int y) { return argb[y * width + x] >>> 24 == 0; }

    private void ground(int x0, int y0, int w, int h) {
        for (int y = y0; y < y0 + h; y++) for (int x = x0; x < x0 + w; x++) argb[y * width + x] = 0xFF000000 | dye;
    }

    // --- the three pieces ---

    private void cloak() {
        // each in its own part of the cloak, so that they never overlap
        for (int many = 1 + rng.nextInt(3), k = 0; k < many; k++) {
            int w = 4 + rng.nextInt(4), h = 4 + rng.nextInt(3), part = clothW / many;
            patch(k * part + rng.nextInt(part - w), 5 + rng.nextInt(clothH - h - 6), w, h);
        }
        for (int x = 0; x < clothW; x++) if (x % 3 != 2) set(x, clothH - 5, stitch());
    }

    private void cape() {
        // a stepped border: terraces rising and falling between two lines
        int line = lighter(dye) ? NATURAL[2 + rng.nextInt(6)] : mix(dye, CREAM, 0.8F), wide = 4 + 2 * rng.nextInt(2), base = clothH - 7;
        for (int x = 0; x < clothW; x++) {
            int d = Math.abs(Math.floorMod(x - clothW / 2, wide) - wide / 2);
            set(x, base, line);
            for (int y = 1; y < 4; y++) if (y > d) set(x, base + y, line);
        }
        if (rng.nextBoolean()) patch(1 + rng.nextInt(clothW - 6), 1 + rng.nextInt(base - 5), 4, 4);
    }

    private void serape() {
        List<Integer> pool = new ArrayList<>();
        for (int c : NATURAL) pool.add(c);
        int cream = pool.remove(0), dark = pool.remove(0), accent = pool.remove(rng.nextInt(pool.size()));
        int[] some = {cream, dark, accent};
        int half = clothH / 2, y = 3 + rng.nextInt(2), diamonds = rng.nextInt(3);
        for (int band = 0; y < half - 3; band++) {
            int tall;
            if (band == diamonds) {
                // one row of diamonds between two lines
                tall = 7;
                int ground = rng.nextBoolean() ? cream : dark;
                for (int i = 0; i < tall; i++) {
                    for (int x = 0; x < clothW; x++) {
                        int d = Math.abs(Math.floorMod(x - clothW / 2, 6) - 3) + Math.abs(i - 3);
                        both(x, y + i, i == 0 || i == 6 ? accent : d < 1 ? ground : d <= 2 ? accent : ground);
                    }
                }
            } else {
                // a stripe, or one edged on both sides
                int c = rng.nextInt(3), edge = rng.nextInt(2), wide = 1 + rng.nextInt(2);
                tall = wide + 2 * edge;
                for (int i = 0; i < tall; i++) for (int x = 0; x < clothW; x++) both(x, y + i, i < edge || i >= tall - edge ? some[(c + 1) % 3] : some[c]);
            }
            y += tall + 2 + rng.nextInt(3);
        }
    }

    /** A stripe on the front and its match on the back. */
    private void both(int x, int y, int color) {
        thread(x, y, color);
        thread(x, clothH - 1 - y, color);
    }

    // --- mending and wear ---

    private int stitch() { return scale(CREAM, 0.86F + rng.nextFloat() * 0.18F); }

    /** A scrap sewn on: a shade of the dye, or an old cloth faded towards it, with a few rows of stitches. */
    private void patch(int x0, int y0, int w, int h) {
        int cloth = rng.nextBoolean() ? scale(dye, rng.nextBoolean() ? 0.76F : 1.25F) : mix(NATURAL[2 + rng.nextInt(6)], dye, 0.4F);
        boolean crosses = rng.nextBoolean();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean rim = x == 0 || y == 0 || x == w - 1 || y == h - 1;
                boolean sewn = !rim && (crosses ? (x + y) % 2 == 0 && w < 6 || w >= 6 && (x + y) % 3 == 0 : y % 2 == 1 && x % 3 != 0);
                thread(x0 + x, y0 + y, sewn ? mix(stitch(), cloth, 0.3F) : rim ? scale(cloth, 0.8F) : cloth);
            }
        }
    }

    /**
     * Folds, shaded as Matcha shades its armour: five clear steps, lit from above, shadows turning to plum and lights to
     * straw rather than only darker and paler.
     */
    private void folds(int x0, int y0, int w, int h, float deep, boolean bothEnds) {
        float a = rng.nextFloat() * 9, b = rng.nextFloat() * 9, tight = 0.52F + rng.nextFloat() * 0.2F;
        for (int y = 0; y < h; y++) {
            float down = bothEnds ? Math.abs(y * 2F / h - 1) : (float) y / h;
            for (int x = 0; x < w; x++) {
                float fold = (float) (Math.sin(x * tight + a + 0.7 * Math.sin(y * 0.17 + b)) + 0.45 * Math.sin(x * 0.29 + b));
                float light = fold * deep * (0.45F + 0.9F * down) + 0.9F * deep * (0.55F - down);
                set(x0 + x, y0 + y, shade(get(x0 + x, y0 + y), Math.clamp(Math.round(light), -2, 2)));
            }
        }
    }

    private static int shade(int c, int step) {
        return switch (step) {
            case -2 -> mix(scale(c, 0.56F), 0x3B1D33, 0.22F);
            case -1 -> mix(scale(c, 0.78F), 0x4A2A3C, 0.12F);
            case 1 -> mix(scale(c, 1.14F), 0xF0DDB0, 0.08F);
            case 2 -> mix(scale(c, 1.28F), 0xF6E6BE, 0.18F);
            default -> c;
        };
    }

    /** Tears the lower edge: a wandering line, slits running up from it, and a frayed dark rim. */
    private void tear(int x0, int y0, int w, int h, int depth, int slit) {
        float[] up = new float[w];
        float at = rng.nextFloat() * depth;
        for (int x = 0; x < w; x++) {
            at = Math.clamp(at + (rng.nextFloat() - 0.5F) * depth * 0.75F, 0, depth);
            up[x] = at + (rng.nextInt(4) == 0 ? 1 : 0);
        }
        for (int k = w / 10 + rng.nextInt(2); k > 0; k--) {
            int c = rng.nextInt(w), wide = rng.nextInt(2);
            float deep = depth + rng.nextFloat() * slit;
            for (int x = Math.max(0, c - wide); x <= Math.min(w - 1, c + wide); x++) up[x] = Math.max(up[x], deep * (1 - Math.abs(x - c) / (wide + 1F)));
        }
        for (int x = 0; x < w; x++) for (int y = h - Math.min(h, Math.round(up[x])); y < h; y++) cut(x0 + x, y0 + y);
        rim(x0, y0, w, h);
    }

    private void rim(int x0, int y0, int w, int h) {
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                if (gone(x0 + x, y0 + y)) continue;
                boolean edge = y < h - 1 && gone(x0 + x, y0 + y + 1) || x > 0 && gone(x0 + x - 1, y0 + y) || x < w - 1 && gone(x0 + x + 1, y0 + y);
                if (edge) set(x0 + x, y0 + y, scale(get(x0 + x, y0 + y), 0.7F));
            }
        }
    }

    private void fringe(boolean top) {
        int long_ = 2 * FINE;
        for (int x = 0; x < clothW; x++) {
            boolean thread = x % 2 == 0;
            int left = thread ? rng.nextInt(3) == 0 ? 1 : 0 : long_;
            for (int i = 0; i < long_; i++) {
                int y = top ? i : clothH - 1 - i;
                if (i < left) cut(x, y);
                else set(x, y, scale(CREAM, 0.88F));
            }
        }
    }

    private void hole() {
        int x = 3 + rng.nextInt(clothW - 6), y = clothH / 4 + rng.nextInt(clothH / 2);
        cut(x, y);
        set(x, y - 1, scale(get(x, y - 1), 0.7F));
        if (rng.nextBoolean()) cut(x + 1, y);
    }

    private void trim(Trim t, int top) {
        int w = (t.cols - 1) * CELL, h = (t.rows - 1) * CELL;
        ground(0, top, w, h);
        float tone = t.ragged ? 0.94F : 1.04F;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) set(x, top + y, scale(dye, tone));
        if (t.onHead) {
            hood(top, w, h);
        } else if (!t.ragged) {
            // rolled cloth: folds running round it
            float a = rng.nextFloat() * 9;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    double turn = x * 2 * Math.PI / w;
                    float fold = (float) Math.sin(y * 1.9 + 1.5 * Math.sin(turn + a));
                    set(x, top + y, shade(get(x, top + y), fold < -0.8F ? -2 : fold < -0.2F ? -1 : fold > 0.85F ? 2 : fold > 0.4F ? 1 : 0));
                }
            }
        }
        if (t.ragged) folds(0, top, w, h, 1.35F, false);
        if (t.ragged) {
            tear(0, top, w, h, 1, 2);
        }
    }

    /** Lit on the crown and dark towards the neck, with a hemmed brow and a few broad folds gathering towards the point behind. */
    private void hood(int top, int w, int h) {
        float a = rng.nextFloat() * 6, slant = 0.05F + rng.nextFloat() * 0.05F;
        for (int y = 0; y < h; y++) {
            float back = (float) y / h;
            for (int x = 0; x < w; x++) {
                float side = Math.abs(x + 0.5F - w / 2F) / (w / 2F);        // 0 on the crown, 1 at the jaw
                float fold = (float) Math.sin(side * 8 + y / 3 * 3 * slant + (x < w / 2 ? a : a + 1.3F));
                float light = 1.5F - 2.6F * side + fold * (0.5F + 0.9F * back) - 0.8F * back;
                if (y == 0) light = 1.4F - side;
                if (y == 1) light = -1.2F;
                set(x, top + y, shade(get(x, top + y), Math.clamp(Math.round(light), -2, 2)));
            }
        }
    }

    /** Four dots across: a turquoise in silver for the cape, a horn toggle on a cord for the cloak. */
    private void clasp(Cut cut, int top) {
        int[] art = cut == Cut.CAPE
                ? new int[]{0, 0xC9CCD2, 0xA9ACB4, 0, 0xC9CCD2, 0x79CFC2, 0x3F9C94, 0x7D7F86, 0xA9ACB4, 0x3F9C94, 0x296A6B, 0x7D7F86, 0, 0x7D7F86, 0x7D7F86, 0}
                : new int[]{0, 0, 0, 0, 0x6E5238, 0xEBDDB8, 0xCDB98F, 0x6E5238, 0x6E5238, 0xCDB98F, 0x927A54, 0x6E5238, 0, 0, 0, 0};
        for (int i = 0; i < 16; i++) argb[(top + i / 4) * width + i % 4] = art[i] == 0 ? 0 : 0xFF000000 | art[i];
    }

    // --- colours ---

    private static boolean lighter(int c) { return (c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255) > 1500; }

    static int scale(int c, float by) {
        return c & 0xFF000000 | channel((c >> 16 & 255) * by) << 16 | channel((c >> 8 & 255) * by) << 8 | channel((c & 255) * by);
    }

    static int mix(int a, int b, float t) {
        return channel((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t) << 16 | channel((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t) << 8
                | channel((a & 255) * (1 - t) + (b & 255) * t);
    }

    private static int channel(float v) { return Math.clamp(Math.round(v), 0, 255); }
}
