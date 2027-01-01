import dev.elysium.pottery.clay.*;
import dev.elysium.pottery.clay.Shape;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/** Draws pots without the game, lit as the game lights them: Sheet OUT.png MODE [density]. Seconds instead of minutes. */
public class Sheet {
    static final Map<String, Glaze> G = new LinkedHashMap<>();
    static {
        //                       flux  ash milk iron  cu  co  mn craze
        G.put("clear",   new Glaze(.5f, 0, .05f, .2f, 0, 0, 0, .1f));
        G.put("cream",   new Glaze(.45f, 0, .55f, .5f, 0, 0, 0, 1));
        G.put("celadon", new Glaze(.55f, .1f, .12f, 1.2f, 0, 0, 0, .7f));
        G.put("honey",   new Glaze(.7f, .2f, 0, 3.4f, 0, 0, 0, .2f));
        G.put("tenmoku", new Glaze(.6f, .1f, 0, 8.5f, 0, 0, 0, 0));
        G.put("hare",    new Glaze(.75f, .7f, 0, 8, 0, 0, 0, 0));
        G.put("copper",  new Glaze(.85f, .15f, .05f, .3f, 2.6f, 0, 0, .3f));
        G.put("jun",     new Glaze(.6f, .2f, .75f, .9f, .0f, 0, 0, .2f));
        G.put("cobalt",  new Glaze(.55f, 0, .1f, .5f, 0, 1.3f, 0, 0));
        G.put("ash",     new Glaze(.9f, 1, .08f, 1.6f, 0, 0, 0, .3f));
        G.put("white",   new Glaze(.35f, 0, 1.1f, .2f, 0, 0, 0, .15f));
        G.put("plum",    new Glaze(.6f, .1f, .2f, .5f, 0, .3f, 2.6f, 0));
    }
    static double Noise01(int i) { return new Random(i * 31L).nextDouble(); }
    static Coat dip(String g, double depth, double tilt, double angle, boolean in) { return new Coat(G.get(g), (float) depth, (float) tilt, (float) angle, 1, in, 1); }
    static Coat pour(String g, double depth, double angle, double width) { return new Coat(G.get(g), (float) depth, 0, (float) angle, (float) width, false, 1.2f); }

    static Pot pot(Forms f, int handle, Clay clay, long seed, List<Coat> coats, double heat, double smoke, double ash) {
        Random r = new Random(seed);
        return new Pot(f.throwOne(r), handle, clay, seed, new int[0], coats, new Firing((float) heat, (float) smoke, (float) ash, r.nextFloat()));
    }

    /** Paints by a rule of turn (0..1) and height (0..1). */
    interface Brush { int at(float turn, float y, float px); }
    static Pot painted(Pot p, int density, Brush b) {
        int n = new Shape(p, density).painted, k = 0; int[] out = new int[n];
        int h = p.height();
        for (int y = 0; y < h; y++) {
            float r0 = p.radius(y), r1 = p.radius(y + 1), slant = (float) Math.hypot(1, r1 - r0);
            int w = Math.max(1, (int) Math.round(2 * Math.max(r0, r1) * Math.tan(Math.PI / 8) * density)) , m = Math.max(1, Math.round(slant * density));
            for (int j = 0; j < m; j++) for (int i = 0; i < w * 8; i++) out[k++] = b.at((i + .5f) / (w * 8), y + 1 - (j + .5f) / m, w * 8);
        }
        return new Pot(p.radii(), p.handle(), p.clay(), p.seed(), out, p.coats(), p.firing());
    }

    static List<Object[]> show(int d) {
        List<Object[]> cells = new ArrayList<>();
        Brush mesa = (t, y, n) -> { int ink = 0xFF2E2420; double w = t * 8 % 1, tri = Math.abs(w - .5) * 2; if (y > 6.2 && y < 6.8 || y < 1 && y > .5) return ink; double b = (y - 3.9) / 2; if (b > 0 && b < 1) return b > tri ? ink : 0; b = (y - 1.5) / 2; if (b > 0 && b < 1) return b < 1 - tri ? ink : 0; return 0; };
        Brush blue = (t, y, n) -> { double q = (t * 3) % 1 - .5; double stem = Math.abs(q + Math.sin(y * .9) * .05); if (y > 1.5 && y < 6 && stem < .018) return 0xE0304A7C; for (int k = 0; k < 4; k++) { double ly = 2.2 + k, lx = (k % 2 == 0 ? 1 : -1) * .11; double e = Math.pow((q - lx) / .085, 2) + Math.pow((y - ly - Math.abs(q) * 3) / .42, 2); if (e < 1) return 0xD03A5E9A; } return 0; };
        cells.add(new Object[]{"painted, clear", painted(pot(Forms.MESA_MUG, 1, Clay.WHITE, 5, List.of(dip("clear", .9, 0, 0, true)), .5, .1, 0), d, mesa)});
        cells.add(new Object[]{"cream + copper pour", pot(Forms.TEA_BOWL, 0, Clay.BUFF, 21, List.of(dip("cream", .88, .03, .1, true), pour("copper", .5, .35, .3)), .8, .1, 0)});
        cells.add(new Object[]{"iron, hot", pot(Forms.CONE_BOWL, 0, Clay.DARK, 33, List.of(dip("tenmoku", .85, .03, .2, true)), .9, .8, 0)});
        cells.add(new Object[]{"bone ash, smoky", pot(Forms.BOWL, 0, Clay.BUFF, 44, List.of(dip("jun", .85, .03, .2, true), pour("copper", .35, .4, .14)), .8, .9, 0)});
        cells.add(new Object[]{"wood ash on iron", pot(Forms.MUG, 1, Clay.SPECKLED, 52, List.of(dip("hare", .8, .1, .4, true)), .85, .2, 0)});
        cells.add(new Object[]{"painted blue, white", painted(pot(Forms.MUG, 1, Clay.WHITE, 61, List.of(dip("clear", .9, 0, 0, true)), .8, .2, 0), d, blue)});
        cells.add(new Object[]{"celadon", pot(Forms.VASE, 0, Clay.WHITE, 71, List.of(dip("celadon", .92, 0, 0, true)), .8, .95, 0)});
        cells.add(new Object[]{"copper, smoky", pot(Forms.BOTTLE, 0, Clay.WHITE, 83, List.of(dip("copper", .8, 0, 0, true)), .85, .95, 0)});
        cells.add(new Object[]{"no glaze, flying ash", pot(Forms.JAR, 0, Clay.SPECKLED, 92, List.of(), .95, .6, .9)});
        cells.add(new Object[]{"copper over honey", pot(Forms.VASE, 2, Clay.RED, 101, List.of(dip("honey", .75, .05, .1, true), dip("copper", .35, .05, .6, false)), .95, .1, 0)});
        cells.add(new Object[]{"cobalt + white", pot(Forms.JAR, 2, Clay.BUFF, 111, List.of(dip("white", .85, .04, .1, true), dip("cobalt", .4, .1, .6, false)), .75, .2, 0)});
        cells.add(new Object[]{"plain, low fire", pot(Forms.BOTTLE, 0, Clay.RED, 121, List.of(), .2, .1, 0)});
        return cells;
    }

    static BufferedImage draw(Pot pot, int density, int scale, double yaw, double pitch, int W, int H) { return draw(new Shape(pot, density), scale, yaw, pitch, W, H); }
    static BufferedImage draw(Shape s, int scale, double yaw, double pitch, int W, int H) {
        int ss = 1; BufferedImage im = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB); double[] depth = new double[W * H]; Arrays.fill(depth, -1e9);
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double[] l1 = norm(-.35, 1, .7), l2 = norm(.5, .6, .8), eye = {0, 0, 1}, glint = norm(-.45, .75, .9);
        for (Shape.Panel p : s.panels) {
            double[][] q = new double[4][];
            for (int c = 0; c < 4; c++) { float[] a = p.at[c]; double x = a[0] * cy + a[2] * sy, z = -a[0] * sy + a[2] * cy, y = a[1]; q[c] = new double[]{W / 2. + x * scale, H - 14 - (y * cp - z * sp) * scale - 3.5 * sp * scale, y * sp + z * cp}; }
            double nx = p.normal[0] * cy + p.normal[2] * sy, nz = -p.normal[0] * sy + p.normal[2] * cy, ny = p.normal[1];
            double vy = ny * cp - nz * sp, vz = ny * sp + nz * cp;
            if (vz <= 0) continue;
            double light = .46 + .62 * Math.max(0, nx * l1[0] + ny * l1[1] + nz * l1[2]) + .12 * Math.max(0, nx * l2[0] + ny * l2[1] + nz * l2[2]); light = Math.min(1.06, light);
            if (p.part == Shape.Part.IN || p.part == Shape.Part.FLOOR) light *= .86;
            double[] hv = norm(glint[0], glint[1], glint[2] + 1); double spec = Math.pow(Math.max(0, nx * hv[0] + vy * hv[1] + vz * hv[2]), 26);
            tri(im, depth, s, p, q, 0, 1, 2, light, spec); tri(im, depth, s, p, q, 0, 2, 3, light, spec);
        }
        return im;
    }
    static double[] norm(double a, double b, double c) { double l = Math.sqrt(a * a + b * b + c * c); return new double[]{a / l, b / l, c / l}; }
    static void tri(BufferedImage im, double[] depth, Shape s, Shape.Panel p, double[][] q, int a, int b, int c, double light, double spec) {
        double[] A = q[a], B = q[b], C = q[c]; double area = (B[0] - A[0]) * (C[1] - A[1]) - (B[1] - A[1]) * (C[0] - A[0]); if (Math.abs(area) < 1e-9) return;
        int x0 = (int) Math.max(0, Math.min(A[0], Math.min(B[0], C[0]))), x1 = (int) Math.min(im.getWidth() - 1, Math.max(A[0], Math.max(B[0], C[0])) + 1), y0 = (int) Math.max(0, Math.min(A[1], Math.min(B[1], C[1]))), y1 = (int) Math.min(im.getHeight() - 1, Math.max(A[1], Math.max(B[1], C[1])) + 1);
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            double px = x + .5, py = y + .5, wc = ((B[0] - A[0]) * (py - A[1]) - (B[1] - A[1]) * (px - A[0])) / area, wb = ((px - A[0]) * (C[1] - A[1]) - (py - A[1]) * (C[0] - A[0])) / area, wa = 1 - wb - wc;
            if (wa < -1e-6 || wb < -1e-6 || wc < -1e-6) continue;
            double z = wa * A[2] + wb * B[2] + wc * C[2]; if (z <= depth[y * im.getWidth() + x]) continue; depth[y * im.getWidth() + x] = z;
            int u = Math.max(0, Math.min(s.size - 1, (int) (wa * p.uv[a][0] + wb * p.uv[b][0] + wc * p.uv[c][0]))), v = Math.max(0, Math.min(s.size - 1, (int) (wa * p.uv[a][1] + wb * p.uv[b][1] + wc * p.uv[c][1])));
            int col = s.color[v * s.size + u]; double g = spec * (s.gloss[v * s.size + u] & 255) / 255 * .6; int out = 255;
            for (int k = 16; k >= 0; k -= 8) { double f = (col >> k & 255) / 255. * light; f = f + (1 - f) * g; out = out << 8 | (int) Math.max(0, Math.min(255, f * 255)); }
            im.setRGB(x, y, out);
        }
    }

    public static void main(String[] a) throws Exception {
        int d = a.length > 2 ? Integer.parseInt(a[2]) : 2, scale = 14; List<Object[]> cells = new ArrayList<>(); int cols = 6;
        if (a[1].equals("glazes")) {
            Forms[] f = {Forms.TEA_BOWL, Forms.MUG, Forms.CONE_BOWL, Forms.VASE, Forms.BOWL, Forms.JAR};
            int i = 0; for (String g : G.keySet()) for (double smoke : new double[]{.1, .9}) { cells.add(new Object[]{g + (smoke > .5 ? " smoky" : " airy"), pot(f[(i / 2) % 6], 0, i % 4 < 2 ? Clay.BUFF : Clay.SPECKLED, 40 + i, List.of(dip(g, .8, .06, .3, true)), .8, smoke, 0)}); i++; }
        } else if (a[1].equals("heat")) {
            for (String g : new String[]{"copper", "hare", "ash"}) for (double h : new double[]{.2, .4, .6, .75, .9, 1}) cells.add(new Object[]{g + " " + h, pot(Forms.VASE, 0, Clay.BUFF, 77, List.of(dip(g, .45, .03, 0, true)), h, .1, 0)});
        } else if (a[1].equals("seeds")) {
            for (int i = 0; i < 12; i++) cells.add(new Object[]{"oribe " + i, pot(Forms.TEA_BOWL, 0, Clay.BUFF, 500 + i, List.of(dip("cream", .88, .03, .1, true), pour("copper", .5, .3, .24 + .2 * Noise01(i))), .8, .1, 0)});
            for (int i = 0; i < 6; i++) cells.add(new Object[]{"ash jar " + i, pot(Forms.JAR, 0, Clay.SPECKLED, 600 + i, List.of(), .95, .6, .9)});
        } else {                                                                                     // the show sheet
            cells.addAll(show(d));
        }
        int cw = 220, ch = 290, rows = (cells.size() + cols - 1) / cols; BufferedImage out = new BufferedImage(cols * cw, rows * ch, BufferedImage.TYPE_INT_RGB); Graphics2D g = out.createGraphics(); g.setColor(new Color(0x8C857A)); g.fillRect(0, 0, out.getWidth(), out.getHeight()); g.setFont(new Font("SansSerif", Font.PLAIN, 13));
        int i = 0; for (Object[] c : cells) { int x = i % cols * cw, y = i / cols * ch; Pot p = (Pot) c[1]; double yaw = p.handle() > 0 ? -.55 : .35 + 2 * Math.PI * (p.coats().size() > 1 ? p.coats().get(1).angle() : .2) - Math.PI / 2; g.drawImage(draw(p, d, scale, yaw, .5, cw, ch - 18), x, y, null); g.setColor(Color.BLACK); g.drawString((String) c[0], x + 8, y + ch - 6); i++; }
        ImageIO.write(out, "png", new File(a[0]));
    }
}
