package dev.elysium.pottery.clay;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a pot into flat panels and the texels on them. Lengths are in pixels, a sixteenth of a block.
 *
 * Each pixel of height is a ring of tilted panels, each corner where the hands left it. Texels are laid flat on each panel and
 * cut off at its slanted edges, so they are square and about one size everywhere, at the neck as at the belly.
 */
public final class Shape {
    public static final int SIDES = Form.SIDES;
    private static final float CORNER = (float) (1 / Math.cos(Math.PI / SIDES));

    public enum Part { OUT, IN, RIM, FLOOR, FOOT, HANDLE }

    /** One panel: corners as x, y, z, then texel u, v; counter-clockwise from outside. */
    public static final class Panel {
        public final Part part;
        public final float[][] at = new float[4][], uv = new float[4][];
        public final float[] normal = new float[3];
        Panel(Part part) { this.part = part; }
    }

    public final List<Panel> panels = new ArrayList<>();
    public final int size;
    /** ARGB, and how shiny each texel is, 0 to 255. */
    public final int[] color;
    public final byte[] gloss;
    /** How many texels the outside has, for {@link Pot#paint}. */
    public int painted;

    private final int density;
    private final Pot pot;
    private final Form form;
    private float[] places = new float[3 * 2048];
    private final Surface surface;
    private int shelfX, shelfY, shelfH;
    /** How much of the texture's height is in use. */
    public int full;

    public Shape(Pot pot, int density) {
        this.pot = pot; form = pot.form(); this.density = density; size = 64 * density;
        color = new int[size * size]; gloss = new byte[size * size];
        surface = new Surface(pot, density);
        int h = form.height();
        for (int y = 0; y < h; ) { int to = straight(y); ring(Part.OUT, y, to, 0); y = to; }
        if (form.solid()) flat(Part.RIM, h, 0, 99);
        else {
            float floor = Math.min(h - .25f, form.floor() / (float) Form.UNIT), wall = form.thick();
            for (float y = floor; y < h - .01f; ) { float to = Math.min(h, straight((int) Math.floor(y + .15f))); ring(Part.IN, y, to, wall); y = to; }
            flat(Part.RIM, h, 0, wall);
            flat(Part.FLOOR, floor, wall, 99);
        }
        flat(Part.FOOT, 0, 0, 99);
        for (Form.Handle p : form.handles()) handle(p);
    }

    /** How far up from here the wall goes on so nearly straight that one panel a side will do: a shelf of pots is a lot of panels. */
    private int straight(int y) {
        int to = y + 1;
        while (to < form.height() && to < y + 4) {
            for (int s = 0; s < SIDES; s++) {
                float a = form.radius(y, s), b = form.radius(to + 1, s);
                if (Math.abs(b - a) > .7f) return to;
                for (int k = y + 1; k <= to; k++) if (Math.abs(a + (b - a) * (k - y) / (to + 1 - y) - form.radius(k, s)) > .13f) return to;
            }
            to++;
        }
        return to;
    }

    /** A corner of the wall, this far in from the outside. */
    private float[] corner(float y, int s, float in) {
        float r = Math.max(.35f, form.radius(y, s) - in) * CORNER;
        double a = 2 * Math.PI * s / SIDES;
        return new float[]{(float) (r * Math.cos(a)), form.rise(y, s), (float) (r * Math.sin(a))};
    }

    /** A ring of panels between two heights. */
    private void ring(Part part, float y0, float y1, float in) {
        float[][][] at = new float[SIDES][][], flat = new float[SIDES][4][2];
        float[][] along = new float[SIDES][], down = new float[SIDES][], mid = new float[SIDES][3];
        float wide = 0, tall = 0;
        for (int s = 0; s < SIDES; s++) {
            float[][] q = at[s] = new float[][]{corner(y1, s, in), corner(y1, s + 1, in), corner(y0, s + 1, in), corner(y0, s, in)};
            float[] u = new float[3], v = new float[3];
            for (int k = 0; k < 3; k++) { u[k] = q[1][k] - q[0][k] + q[2][k] - q[3][k]; v[k] = q[2][k] + q[3][k] - q[0][k] - q[1][k]; mid[s][k] = (q[0][k] + q[1][k] + q[2][k] + q[3][k]) / 4; }
            unit(u);
            float lean = u[0] * v[0] + u[1] * v[1] + u[2] * v[2];
            for (int k = 0; k < 3; k++) v[k] -= u[k] * lean;
            unit(v);
            along[s] = u; down[s] = v;
            for (int c = 0; c < 4; c++) for (int k = 0; k < 3; k++) { flat[s][c][0] += (q[c][k] - mid[s][k]) * u[k]; flat[s][c][1] += (q[c][k] - mid[s][k]) * v[k]; }
            for (float[] f : flat[s]) wide = Math.max(wide, Math.abs(f[0]));
            tall += (Math.abs(flat[s][0][1]) + Math.abs(flat[s][1][1]) + Math.abs(flat[s][2][1]) + Math.abs(flat[s][3][1])) / 4 / SIDES;
        }
        int w = Math.max(1, Math.round(2 * wide * density)), h = Math.max(1, Math.round(2 * tall * density));
        int[] spot = place(w * SIDES, h);
        for (int s = 0; s < SIDES; s++) {
            Panel p = new Panel(part);
            float high = 1e-3f;
            for (float[] f : flat[s]) high = Math.max(high, Math.abs(f[1]));
            float su = w / (2 * wide), sv = h / (2 * high), u0 = spot[0] + s * w + w / 2f, v0 = spot[1] + h / 2f;
            for (int c = 0; c < 4; c++) { p.at[c] = at[s][c]; p.uv[c] = new float[]{u0 + flat[s][c][0] * su, v0 + flat[s][c][1] * sv}; }
            finish(p, part == Part.IN);
        }
        for (int j = 0; j < h; j++) for (int i = 0; i < w * SIDES; i++) {
            int s = i / w;
            float f = (j + .5f) / h, y = y1 + (y0 - y1) * f, turn = (s + (i % w + .5f) / w) / SIDES, r = Math.max(.35f, form.radius(y, turn) - in);
            int paint = 0;
            if (part == Part.OUT) {
                if (painted < pot.paint().length) paint = pot.paint()[painted];
                if (painted * 3 + 3 > places.length) places = java.util.Arrays.copyOf(places, places.length * 2);
                float a = (i % w + .5f - w / 2f) * 2 * wide / w, b = (f - .5f) * 2 * tall;
                for (int k = 0; k < 3; k++) places[painted * 3 + k] = mid[s][k] + along[s][k] * a + down[s][k] * b;
                painted++;
            }
            float rise = (form.radius(y1, turn) - form.radius(y0, turn)) / (2 * tall);
            texel(spot[0] + i, spot[1] + j, part, turn, y, r, rise, paint);
        }
    }
    private static void unit(float[] v) { float l = Math.max(1e-5f, (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])); for (int k = 0; k < 3; k++) v[k] /= l; }

    /** The middle of each texel that can be painted: x, y, z, one after another, in the order of {@link Pot#paint}. */
    public float[] places() { return java.util.Arrays.copyOf(places, painted * 3); }

    /** A level ring or disc between two depths into the wall, its texels all lying the same way. */
    private void flat(Part part, float y, float in, float hole) {
        float wide = 0;
        float[][] a = new float[SIDES][], b = new float[SIDES][];
        for (int s = 0; s < SIDES; s++) {
            a[s] = corner(y, s, in);
            b[s] = hole > 50 ? new float[]{0, form.height() > 0 ? y : 0, 0} : corner(y, s, hole);
            wide = Math.max(wide, Math.max(Math.abs(a[s][0]), Math.abs(a[s][2])));
        }
        int n = (int) Math.ceil(2 * wide * density) + 2;
        int[] spot = place(n, n);
        float mid = n / 2f;
        for (int s = 0; s < SIDES; s++) {
            Panel p = new Panel(part);
            int t = (s + 1) % SIDES;
            float[][] q = {a[s], a[t], b[t], b[s]};
            for (int c = 0; c < 4; c++) set(p, c, q[c][0], q[c][1], q[c][2], spot[0] + mid + q[c][0] * density, spot[1] + mid + q[c][2] * density);
            finish(p, part != Part.FOOT);
            p.normal[0] = p.normal[2] = 0; p.normal[1] = part == Part.FOOT ? -1 : 1;
        }
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            float px = (i + .5f - mid) / density, pz = (j + .5f - mid) / density;
            float turn = (float) (Math.atan2(pz, px) / 2 / Math.PI);
            texel(spot[0] + i, spot[1] + j, part, turn < 0 ? turn + 1 : turn, y, (float) Math.hypot(px, pz), 0, 0);
        }
    }

    /** A strap along its points, and its ends where they are in the open. */
    private void handle(Form.Handle p) {
        int parts = Form.Handle.POINTS - 1;
        float dir = p.turn() / 256f;
        double ang = 2 * Math.PI * dir;
        float cx = (float) Math.cos(ang), cz = (float) Math.sin(ang);
        float[] y = new float[parts + 1], r = new float[parts + 1];
        for (int i = 0; i <= parts; i++) { y[i] = p.up(i); r[i] = p.out(i); }
        for (int i = 0; i < parts; i++) {
            float[][] n = {across(y, r, i, parts), across(y, r, i + 1, parts)};
            float len = (float) Math.hypot(y[i + 1] - y[i], r[i + 1] - r[i]);
            int th = Math.max(1, Math.round(len * density)), tw = Math.max(1, Math.round((p.wide(i) + p.wide(i + 1)) * density)), td = Math.max(1, Math.round((p.deep(i) + p.deep(i + 1)) * density));
            for (int face = 0; face < 4; face++) {
                int w = face % 2 == 0 ? tw : td;
                int[] spot = place(w, th);
                Panel q = new Panel(Part.HANDLE);
                float[][] edge = {{1, -1}, {1, 1}, {-1, 1}, {-1, -1}};
                float[] a = edge[face], b = edge[(face + 1) % 4];
                corner(q, 0, y[i], r[i], n[0], a, p.deep(i), p.wide(i), cx, cz, spot[0], spot[1]);
                corner(q, 1, y[i], r[i], n[0], b, p.deep(i), p.wide(i), cx, cz, spot[0] + w, spot[1]);
                corner(q, 2, y[i + 1], r[i + 1], n[1], b, p.deep(i + 1), p.wide(i + 1), cx, cz, spot[0] + w, spot[1] + th);
                corner(q, 3, y[i + 1], r[i + 1], n[1], a, p.deep(i + 1), p.wide(i + 1), cx, cz, spot[0], spot[1] + th);
                finish(q, false);
                for (int j = 0; j < th; j++) for (int k = 0; k < w; k++) {
                    float f = (j + .5f) / th;
                    texel(spot[0] + k, spot[1] + j, Part.HANDLE, dir + (k + .5f - w / 2f) * .012f, Math.min(form.height(), y[i] + (y[i + 1] - y[i]) * f), r[i] + (r[i + 1] - r[i]) * f, 0, 0);
                }
            }
        }
        for (int i = 0; i <= parts; i += parts) {
            float[] n = across(y, r, i, parts);
            int[] spot = place(2, 2);
            Panel q = new Panel(Part.HANDLE);
            float[][] edge = i == 0 ? new float[][]{{-1, -1}, {-1, 1}, {1, 1}, {1, -1}} : new float[][]{{1, -1}, {1, 1}, {-1, 1}, {-1, -1}};
            for (int c = 0; c < 4; c++) corner(q, c, y[i], r[i], n, edge[c], p.deep(i), p.wide(i), cx, cz, spot[0] + (c == 1 || c == 2 ? 2 : 0), spot[1] + (c > 1 ? 2 : 0));
            finish(q, false);
            for (int k = 0; k < 4; k++) texel(spot[0] + k % 2, spot[1] + k / 2, Part.HANDLE, dir, Math.min(form.height(), y[i]), r[i], 0, 0);
        }
    }

    private static float[] across(float[] y, float[] r, int i, int parts) {
        int a = Math.max(0, i - 1), b = Math.min(parts, i + 1);
        float dy = y[b] - y[a], dr = r[b] - r[a], l = Math.max(1e-4f, (float) Math.hypot(dy, dr));
        return new float[]{-dy / l, dr / l};
    }

    private static void corner(Panel p, int c, float y, float r, float[] n, float[] e, float deep, float wide, float cx, float cz, float u, float v) {
        float rr = r + n[0] * e[0] * deep, yy = y + n[1] * e[0] * deep, side = e[1] * wide;
        set(p, c, cx * rr - cz * side, yy, cz * rr + cx * side, u, v);
    }

    private static void set(Panel p, int c, float x, float y, float z, float u, float v) { p.at[c] = new float[]{x, y, z}; p.uv[c] = new float[]{u, v}; }

    /** Winds the corners to face out (or in) and works out the normal. */
    private void finish(Panel p, boolean flip) {
        if (flip) {
            float[] a = p.at[0], u = p.uv[0];
            p.at[0] = p.at[1]; p.at[1] = a; p.uv[0] = p.uv[1]; p.uv[1] = u;
            a = p.at[2]; u = p.uv[2]; p.at[2] = p.at[3]; p.at[3] = a; p.uv[2] = p.uv[3]; p.uv[3] = u;
        }
        float[] a = p.at[0], b = p.at[1], c = p.at[2], d = p.at[3];
        float ux = c[0] - a[0], uy = c[1] - a[1], uz = c[2] - a[2], vx = d[0] - b[0], vy = d[1] - b[1], vz = d[2] - b[2];
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx, l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        p.normal[0] = nx / l; p.normal[1] = ny / l; p.normal[2] = nz / l;
        panels.add(p);
    }

    /** Room for a patch of texels, filled row by row. */
    private int[] place(int w, int h) {
        if (shelfX + w > size) { shelfX = 0; shelfY += shelfH; shelfH = 0; }
        int[] at = {shelfX, shelfY};
        shelfX += w; shelfH = Math.max(shelfH, h);
        full = Math.max(full, shelfY + shelfH);
        if (shelfY + h > size) at[1] = Math.max(0, size - h);                       // never stops the game; see PotCodec.fits for what keeps this from happening
        return at;
    }

    private void texel(int u, int v, Part part, float turn, float y, float r, float slope, int paint) {
        surface.look(part, turn, y, r, slope, paint);
        color[v * size + u] = 0xFF000000 | surface.rgb;
        float streak = .6f;
        if (part == Part.OUT || part == Part.IN) {                                 // a stripe of light left of the middle, as on anything round
            float across = turn * SIDES - (float) Math.floor(turn * SIDES), off = Math.abs(across - .36f);
            streak = off < .13f ? 1 : off < .25f ? .55f : .22f;
        }
        gloss[v * size + u] = (byte) Math.round(255 * surface.gloss * streak);
    }
}
