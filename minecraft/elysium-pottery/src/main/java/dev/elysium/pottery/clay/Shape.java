package dev.elysium.pottery.clay;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a pot into flat panels and the texels on them. Lengths are in pixels, a sixteenth of a block.
 *
 * Eight sides; each pixel of height is a ring of eight tilted panels. Texels are laid flat on each panel and cut off at its
 * slanted edges, so they are square and one size everywhere, at the neck as at the belly.
 */
public final class Shape {
    public static final int SIDES = 8;
    static final float WALL = 1;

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
    private final Surface surface;
    private int shelfX, shelfY, shelfH;

    public Shape(Pot pot, int density) {
        this.pot = pot; this.density = density; size = 64 * density;
        color = new int[size * size]; gloss = new byte[size * size];
        surface = new Surface(pot, density);
        int h = pot.height();
        for (int y = 0; y < h; y++) ring(Part.OUT, y, y + 1, pot.radius(y), pot.radius(y + 1));
        int floor = h > 2 ? 1 : 0;
        float lip = pot.radius(h);
        for (int y = floor; y < h; y++) ring(Part.IN, y, y + 1, inner(y), inner(y + 1));
        flat(Part.RIM, h, lip, inner(h));
        flat(Part.FLOOR, floor + .01f, inner(floor), 0);
        flat(Part.FOOT, 0, pot.radius(0), 0);
        if (pot.handle() > 0) handle(0);
        if (pot.handle() > 1) handle(.5f);
    }

    public float inner(int y) { return Math.max(.5f, pot.radius(y) - WALL); }

    private static float x(float r, float side) { return (float) (r / Math.cos(Math.PI / SIDES) * Math.cos(2 * Math.PI * side / SIDES)); }
    private static float z(float r, float side) { return (float) (r / Math.cos(Math.PI / SIDES) * Math.sin(2 * Math.PI * side / SIDES)); }
    private static float half(float r) { return (float) (r * Math.tan(Math.PI / SIDES)); }

    /** A ring of panels between two heights. Radii are to the middle of a panel. */
    private void ring(Part part, float y0, float y1, float r0, float r1) {
        float slant = (float) Math.hypot(y1 - y0, r1 - r0), wide = half(Math.max(r0, r1));
        int w = Math.max(1, Math.round(2 * wide * density)), h = Math.max(1, Math.round(slant * density));
        int[] spot = place(w * SIDES, h);
        for (int s = 0; s < SIDES; s++) {
            Panel p = new Panel(part);
            float a = s, b = s + 1;
            float u0 = spot[0] + s * w, mid = u0 + w / 2f, lo = half(r0) / wide * w / 2, hi = half(r1) / wide * w / 2, top = spot[1], low = top + h;
            set(p, 0, x(r1, a), y1, z(r1, a), mid - hi, top);
            set(p, 1, x(r1, b), y1, z(r1, b), mid + hi, top);
            set(p, 2, x(r0, b), y0, z(r0, b), mid + lo, low);
            set(p, 3, x(r0, a), y0, z(r0, a), mid - lo, low);
            finish(p, part == Part.IN);
        }
        for (int j = 0; j < h; j++) for (int i = 0; i < w * SIDES; i++) {
            float f = (j + .5f) / h, r = r1 + (r0 - r1) * f, y = y1 + (y0 - y1) * f;
            int side = i / w;
            float turn = (side + (i % w + .5f) / w) / SIDES;
            int paint = 0;
            if (part == Part.OUT) { if (painted < pot.paint().length) paint = pot.paint()[painted]; painted++; }
            texel(spot[0] + i, spot[1] + j, part, turn, y, r, (r1 - r0) / slant, paint);
        }
    }

    /** The middle of each texel that can be painted: x, y, z, one after another, in the order of {@link Pot#paint}. */
    public float[] places() {
        float[] out = new float[painted * 3];
        int k = 0;
        for (int y = 0; y < pot.height(); y++) {
            float r0 = pot.radius(y), r1 = pot.radius(y + 1);
            int w = Math.max(1, Math.round(2 * half(Math.max(r0, r1)) * density)), h = Math.max(1, Math.round((float) Math.hypot(1, r1 - r0) * density));
            for (int j = 0; j < h; j++) for (int i = 0; i < w * SIDES; i++) {
                float f = (j + .5f) / h, r = r1 + (r0 - r1) * f, off = (i % w + .5f - w / 2f) / density;
                double a = 2 * Math.PI * (i / w + .5) / SIDES;
                out[k++] = (float) (Math.cos(a) * r - Math.sin(a) * off); out[k++] = y + 1 - f; out[k++] = (float) (Math.sin(a) * r + Math.cos(a) * off);
            }
        }
        return out;
    }

    /** A level ring or disc, its texels all lying the same way. */
    private void flat(Part part, float y, float r, float hole) {
        int n = Math.max(1, (int) Math.ceil(2 * r * density)) + 2;
        int[] spot = place(n, n);
        float mid = n / 2f;
        for (int s = 0; s < SIDES; s++) {
            Panel p = new Panel(part);
            float[] ix = {x(r, s), x(r, s + 1), x(hole, s + 1), x(hole, s)}, iz = {z(r, s), z(r, s + 1), z(hole, s + 1), z(hole, s)};
            for (int c = 0; c < 4; c++) set(p, c, ix[c], y, iz[c], spot[0] + mid + ix[c] * density, spot[1] + mid + iz[c] * density);
            finish(p, part != Part.FOOT);
            p.normal[0] = p.normal[2] = 0; p.normal[1] = part == Part.FOOT ? -1 : 1;
        }
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            float px = (i + .5f - mid) / density, pz = (j + .5f - mid) / density;
            float turn = (float) (Math.atan2(pz, px) / 2 / Math.PI);
            texel(spot[0] + i, spot[1] + j, part, turn < 0 ? turn + 1 : turn, y, (float) Math.hypot(px, pz), 0, 0);
        }
    }

    /** A strap, from under the rim round to the lower wall. */
    private void handle(float turn) {
        int h = pot.height();
        float top = h - 1.25f, low = Math.max(1, h * .28f), out = Math.max(2.25f, Math.min(3.5f, (top - low) * .5f));
        int parts = 5;
        float dir = (turn * SIDES + .5f) / SIDES;                     // the middle of a panel
        double ang = 2 * Math.PI * dir;
        float cx = (float) Math.cos(ang), cz = (float) Math.sin(ang);
        float[] y = new float[parts + 1], r = new float[parts + 1];
        for (int i = 0; i <= parts; i++) {
            double t = Math.PI * i / parts;
            y[i] = (float) ((top + low) / 2 + Math.cos(t) * (top - low) / 2);
            int at = Math.min(h - 1, (int) y[i]);
            float wall = pot.radius(at) + (pot.radius(at + 1) - pot.radius(at)) * (y[i] - at);
            float from = pot.radius(h - 1), to = pot.radius((int) low);
            float line = from + (to - from) * i / parts;
            r[i] = i == 0 || i == parts ? wall - .5f : Math.max(wall, line) + out * (float) Math.pow(Math.sin(t), .6);
        }
        float wide = .75f, deep = .5f;
        for (int i = 0; i < parts; i++) {
            float[][] n = {across(y, r, i, parts), across(y, r, i + 1, parts)};
            float len = (float) Math.hypot(y[i + 1] - y[i], r[i + 1] - r[i]);
            int th = Math.max(1, Math.round(len * density)), tw = Math.max(1, Math.round(2 * wide * density)), td = Math.max(1, Math.round(2 * deep * density));
            for (int face = 0; face < 4; face++) {
                int w = face % 2 == 0 ? tw : td;
                int[] spot = place(w, th);
                Panel p = new Panel(Part.HANDLE);
                float[][] edge = {{deep, -wide}, {deep, wide}, {-deep, wide}, {-deep, -wide}};
                float[] a = edge[face], b = edge[(face + 1) % 4];
                corner(p, 0, y[i], r[i], n[0], a, cx, cz, spot[0], spot[1]);
                corner(p, 1, y[i], r[i], n[0], b, cx, cz, spot[0] + w, spot[1]);
                corner(p, 2, y[i + 1], r[i + 1], n[1], b, cx, cz, spot[0] + w, spot[1] + th);
                corner(p, 3, y[i + 1], r[i + 1], n[1], a, cx, cz, spot[0], spot[1] + th);
                finish(p, false);
                for (int j = 0; j < th; j++) for (int k = 0; k < w; k++) {
                    float f = (j + .5f) / th;
                    texel(spot[0] + k, spot[1] + j, Part.HANDLE, dir + (k + .5f - w / 2f) * .012f, y[i] + (y[i + 1] - y[i]) * f, r[i] + (r[i + 1] - r[i]) * f, 0, 0);
                }
            }
        }
    }

    private static float[] across(float[] y, float[] r, int i, int parts) {
        int a = Math.max(0, i - 1), b = Math.min(parts, i + 1);
        float dy = y[b] - y[a], dr = r[b] - r[a], l = (float) Math.hypot(dy, dr);
        return new float[]{-dy / l, dr / l};
    }

    private static void corner(Panel p, int c, float y, float r, float[] n, float[] e, float cx, float cz, float u, float v) {
        float rr = r + n[0] * e[0], yy = y + n[1] * e[0];
        set(p, c, cx * rr - cz * e[1], yy, cz * rr + cx * e[1], u, v);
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
        if (shelfY + shelfH > size) throw new IllegalStateException("pot too big for its texture: " + (shelfY + shelfH));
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
