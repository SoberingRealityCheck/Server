package dev.elysium.cloaks.client;

import dev.elysium.cloaks.Cut;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Paints the cloth of one piece from its weave number, one dot to a model pixel, as skins and armour have. The dye is faded
 * by sun and washing. Cloaks have sewn patches and a running stitch, as old Japanese work clothes do; serapes the banded
 * stripes and diamonds of the upper Rio Grande; capes a stepped border. Folds are shaded in five steps as Matcha shades its
 * armour, and hems are torn dot by dot.
 */
final class Weave {
    /** Undyed cream, charcoal, madder, indigo, weld, walnut, moss, turquoise: all old. */
    private static final int[] NATURAL = {0xCFC4AB, 0x453C38, 0x8A5444, 0x4C5C6C, 0xAE8F55, 0x67503F, 0x6A7059, 0x64877F};
    private static final int CREAM = NATURAL[0];

    final int width = 64, height;
    /** Where each strip, panel and the clasp lie: row in the high half, column in the low. */
    final int[] strips, panels;
    final int clasp;
    final int[] argb;
    private final int dye;
    private final Random rng;
    private int shelf, along, tall;

    Weave(Cloth cloth, int color, int[] wool) {
        Shape shape = cloth.shape;
        dye = faded(color);
        strips = new int[shape.strips.size()];
        panels = new int[shape.panels.size()];
        for (int i = 0; i < strips.length; i++) strips[i] = place(shape.strips.get(i).width, shape.strips.get(i).dots());
        for (int i = 0; i < panels.length; i++) panels[i] = place(shape.panels.get(i).w, shape.panels.get(i).h);
        clasp = place(4, 4);
        height = shelf + tall;
        argb = new int[width * height];
        rng = new Random(cloth.weave * 31337L + 17);
        // everything random that the whole piece shares comes first, so that armour and hood don't change it
        float a = rng.nextFloat() * 9, b = rng.nextFloat() * 9, tight = 0.8F + rng.nextFloat() * 0.3F;
        int[][] bands = cloth.cut == Cut.SERAPE ? bands() : null;
        int line = NATURAL[rng.nextInt(3) == 0 ? 0 : 2 + rng.nextInt(6)], gap = rng.nextInt(7);
        if (distance(line, dye) < 60) line = CREAM;
        for (int i = 0; i < strips.length; i++) {
            Shape.Strip s = shape.strips.get(i);
            Area t = new Area(strips[i], s.width, s.dots());
            for (int y = 0; y < t.h; y++) {
                for (int x = 0; x < t.w; x++) {
                    int over = x + s.column, up = hem(s, x) - 1 - y, c = dye;
                    if (bands != null && y < bands.length) {
                        int d = Math.abs(Math.floorMod(over, 6) - 3);
                        c = bands[y][d] < 0 ? dye : bands[y][d];
                    } else if (cloth.cut == Cut.CAPE && t.h > 8) {
                        // a worn border that follows the hem
                        if ((up == 5 || up == 4) && (over + y) % 7 != gap) c = line;
                    }
                    t.set(x, y, c);
                }
            }
            if (cloth.cut != Cut.SERAPE && t.h > 15 && t.w > 4 && rng.nextInt(cloth.cut == Cut.CLOAK ? 3 : 4) == 0) patch(t);
            for (int y = 0; y < t.h; y++) {
                for (int x = 0; x < t.w; x++) {
                    int over = x + s.column;
                    double fold = Math.sin(over * tight + a + 0.5 * Math.sin(y * 0.2 + b)) + 0.4 * Math.sin(over * 0.37 + b);
                    double light = fold * (0.7 + 0.5 * y / t.h) + 0.7 - 1.3 * y / t.h;
                    t.set(x, y, shade(t.get(x, y), step(light)));
                }
            }
            if (cloth.cut == Cut.SERAPE) fringe(s, t);
            else tear(s, t);
            if (t.h > 10 && rng.nextInt(4) == 0) t.cut(1 + rng.nextInt(t.w - 2), 4 + rng.nextInt(t.h / 2));
        }
        for (int i = 0; i < panels.length; i++) paint(shape.panels.get(i), new Area(panels[i], shape.panels.get(i).w, shape.panels.get(i).h));
        for (int i = 0; i < argb.length; i++) {
            if (argb[i] >>> 24 == 0) continue;
            // the grain of the game's wool, and threads bleached here and there
            int grain = wool[(i / width & 15) * 16 + (i % width & 15)] & 255;
            int c = scale(argb[i], 0.88F + 0.12F * grain / 233F);
            argb[i] = 0xFF000000 | (rng.nextInt(16) == 0 ? mix(c, CREAM, 0.14F) : c) & 0xFFFFFF;
        }
        turquoise(new Area(clasp, 4, 4));
    }

    private int place(int w, int h) {
        if (along + w > width) {
            shelf += tall;
            along = tall = 0;
        }
        int at = shelf << 16 | along;
        along += w;
        tall = Math.max(tall, h);
        return at;
    }

    /** One part of the texture. */
    private final class Area {
        final int x0, y0, w, h;

        Area(int at, int w, int h) {
            x0 = at & 0xFFFF;
            y0 = at >>> 16;
            this.w = w;
            this.h = h;
        }

        int get(int x, int y) { return argb[(y0 + y) * width + x0 + x]; }

        void set(int x, int y, int color) { if (x >= 0 && y >= 0 && x < w && y < h) argb[(y0 + y) * width + x0 + x] = 0xFF000000 | color & 0xFFFFFF; }

        void cut(int x, int y) { if (x >= 0 && y >= 0 && x < w && y < h) argb[(y0 + y) * width + x0 + x] = 0; }

        boolean gone(int x, int y) { return x < 0 || y < 0 || x >= w || y >= h || get(x, y) >>> 24 == 0; }
    }

    // --- what is woven in ---

    /** Rows of a serape from the shoulder down; each has a colour for every distance from the middle of a diamond, or -1 for the dye. */
    private int[][] bands() {
        int[][] rows = new int[24][4];
        for (int[] r : rows) java.util.Arrays.fill(r, -1);
        List<Integer> pool = new ArrayList<>();
        for (int c : NATURAL) if (distance(c, dye) > 40) pool.add(c);
        int one = pool.remove(rng.nextInt(pool.size())), two = pool.remove(rng.nextInt(pool.size()));
        int y = 2 + rng.nextInt(3), diamonds = rng.nextInt(2);
        for (int band = 0; y < rows.length - 5; band++) {
            if (band == diamonds) {
                for (int i = 0; i < 5; i++) for (int d = 0; d < 4; d++) rows[y + i][d] = i == 0 || i == 4 ? one : d + Math.abs(i - 2) <= 1 ? two : -1;
                y += 5;
            } else {
                int wide = 1 + rng.nextInt(2), c = rng.nextBoolean() ? one : two;
                for (int i = 0; i < wide; i++) java.util.Arrays.fill(rows[y + i], c);
                y += wide;
            }
            y += 2 + rng.nextInt(3);
        }
        return rows;
    }

    /** A scrap sewn on. */
    private void patch(Area t) {
        int w = 4, h = 4 + rng.nextInt(2), x0 = rng.nextInt(t.w - w + 1), y0 = 4 + rng.nextInt(t.h - h - 10);
        int cloth = rng.nextBoolean() ? scale(dye, 0.78F) : mix(NATURAL[2 + rng.nextInt(6)], dye, 0.35F);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean rim = x == 0 || y == 0 || x == w - 1 || y == h - 1;
                t.set(x0 + x, y0 + y, rim ? (x + y) % 2 == 0 ? scale(CREAM, 0.8F) : scale(cloth, 0.85F) : cloth);
            }
        }
    }

    // --- wear ---

    /** Where the hem of a strip is, at one column. */
    private static int hem(Shape.Strip s, int x) { return Math.min(s.dots(), Math.round(s.from + (s.to - s.from) * (x + 0.5F) / s.width)); }

    /** Tears the lower edge to points of every width, some of them cut deep, with a dark frayed rim. */
    private void tear(Shape.Strip s, Area t) {
        for (int x = 0; x < t.w; ) {
            int wide = Math.min(t.w - x, 1 + rng.nextInt(3)), up = rng.nextInt(4) == 0 ? 3 + rng.nextInt(2) : rng.nextInt(3);
            for (int i = 0; i < wide; i++) for (int y = Math.max(2, hem(s, x + i) - up); y < t.h; y++) t.cut(x + i, y);
            x += wide;
        }
        for (int y = t.h - 1; y >= 0; y--) {
            for (int x = 0; x < t.w; x++) if (!t.gone(x, y) && t.gone(x, y + 1) && rng.nextInt(3) > 0) t.set(x, y, scale(t.get(x, y), 0.74F));
        }
    }

    /** A worn edge and loose threads of uneven length, some of them lost. */
    private void fringe(Shape.Strip s, Area t) {
        for (int x = 0; x < t.w; x++) {
            int end = Math.max(2, hem(s, x) - 3 - (rng.nextInt(4) == 0 ? 1 : 0));
            int thread = x % 2 == 0 && rng.nextInt(6) > 0 ? 1 + rng.nextInt(3) : 0;
            for (int y = end; y < t.h; y++) {
                if (y < end + thread) t.set(x, y, scale(CREAM, 0.72F + 0.14F * rng.nextFloat()));
                else t.cut(x, y);
            }
        }
    }

    // --- stiff parts ---

    private void paint(Panel p, Area t) {
        // soft patches of a few close shades, two dots wide and two to four long, as worn cloth has
        float[][] worn = new float[t.w / 2 + 2][t.h + 4];
        for (float[] column : worn) {
            for (int y = 0; y < column.length; ) {
                float v = rng.nextFloat() * 2 - 1;
                for (int end = Math.min(column.length, y + 2 + rng.nextInt(3)); y < end; y++) column[y] = v;
            }
        }
        int odd = rng.nextInt(2);
        for (int y = 0; y < t.h; y++) {
            for (int x = 0; x < t.w; x++) {
                float down = t.h == 1 ? 0 : y / (t.h - 1F), v = worn[(x + odd) / 2][y];
                float light = switch (p.kind) {
                    case ROLL -> (y == 0 ? 1.1F : y == t.h - 1 && t.h > 2 ? -1.5F : 0) + 0.7F * v;
                    case YOKE, HOOD_ROOF -> 0.7F + 0.7F * v;
                    case HOOD_SIDE -> 0.7F - 1.4F * down + 0.75F * v + (x == 0 ? 0.6F : x == 1 ? -0.9F : 0);
                    case HOOD_BACK -> 0.6F - 1.4F * down + 0.75F * v;
                    case ARCH -> 0.8F - 1.3F * down + 0.5F * v;
                    case RIM -> -1.6F;
                    default -> 0.4F - 1.3F * down + 0.8F * v;
                };
                t.set(x, y, shade(dye, step(light)));
            }
        }
        if (p.kind == Panel.Kind.ARCH || p.kind == Panel.Kind.RIM) {
            // a pointed opening in steps of one dot, as wide as the face below
            int widest = t.w / 2 - 1;
            for (int y = 1; y < t.h; y++) {
                int from = p.kind == Panel.Kind.RIM ? 2 : 1, open = y < from ? 0 : Math.min(widest, 1 + y - from);
                for (int x = 0; x < t.w; x++) {
                    float off = Math.abs(x + 0.5F - t.w / 2F);
                    if (off < open) t.cut(x, y);
                    else if (off < open + 1 && y > 0) t.set(x, y, shade(dye, -1));
                }
            }
        }
    }

    private void turquoise(Area t) {
        int[] art = {0, 0xB9BBBE, 0x9A9CA2, 0, 0xB9BBBE, 0x79B5AA, 0x4C8C86, 0x73757B, 0x9A9CA2, 0x4C8C86, 0x31605F, 0x73757B, 0, 0x73757B, 0x73757B, 0};
        for (int i = 0; i < 16; i++) {
            if (art[i] == 0) t.cut(i % 4, i / 4);
            else t.set(i % 4, i / 4, art[i]);
        }
    }

    // --- colours ---

    /** What years of sun leave of a dye: nearer its own grey, and nearer old wool. */
    static int faded(int c) {
        int grey = Math.round((c >> 16 & 255) * 0.3F + (c >> 8 & 255) * 0.59F + (c & 255) * 0.11F);
        return scale(mix(mix(c, grey * 0x10101, 0.4F), 0xA89A84, 0.2F), 0.95F);
    }

    private static int step(double light) { return Math.clamp(Math.round((float) light), -2, 2); }

    private static int shade(int c, int step) {
        return switch (step) {
            case -2 -> mix(scale(c, 0.58F), 0x3B1D33, 0.2F);
            case -1 -> mix(scale(c, 0.8F), 0x4A2A3C, 0.1F);
            case 1 -> mix(scale(c, 1.12F), 0xE6D6B0, 0.07F);
            case 2 -> mix(scale(c, 1.24F), 0xEADCBA, 0.14F);
            default -> c;
        };
    }

    private static int distance(int a, int b) {
        return (int) Math.sqrt(sq((a >> 16 & 255) - (b >> 16 & 255)) + sq((a >> 8 & 255) - (b >> 8 & 255)) + sq((a & 255) - (b & 255)));
    }

    private static double sq(int v) { return v * v; }

    static int scale(int c, float by) {
        return c & 0xFF000000 | channel((c >> 16 & 255) * by) << 16 | channel((c >> 8 & 255) * by) << 8 | channel((c & 255) * by);
    }

    static int mix(int a, int b, float t) {
        return channel((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t) << 16 | channel((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t) << 8
                | channel((a & 255) * (1 - t) + (b & 255) * t);
    }

    private static int channel(float v) { return Math.clamp(Math.round(v), 0, 255); }
}
