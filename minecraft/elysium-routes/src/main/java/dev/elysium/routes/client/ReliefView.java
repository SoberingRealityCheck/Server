package dev.elysium.routes.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.map.SurfaceTiling;
import dev.elysium.routes.ElysiumRoutes;
import dev.elysium.routes.Piece;
import dev.elysium.routes.Route;
import dev.elysium.routes.mixin.GuiLayersMixin;
import folk.sisby.antique_atlas.MarkerTexture;
import folk.sisby.antique_atlas.util.ColorUtil;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.util.ARGB;
import org.joml.Matrix3x2f;

/**
 * The page of a sky table as the hologram above it: the same land, stops and airships, turned and tilted by hand. It looks at the middle of the map at the
 * map's own zoom, so one can go back and forth between the two and stay in the same place.
 *
 * <p>Everything is put on the page without perspective: a block is as wide far off as near by, and heights can be dragged by the same measure everywhere.
 */
final class ReliefView {
    /** Cells across the land. Coarse: it is there to show hills and valleys. */
    private static final int CELLS = 48;
    private static final double LOW = 15, HIGH = 78;
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("elysium_routes.properties");

    /** How its player left it. */
    static boolean on;
    private static double yaw = 20, pitch = 36;
    static {
        if (Files.exists(FILE)) try (InputStream in = Files.newInputStream(FILE)) {
            Properties p = new Properties();
            p.load(in);
            on = Boolean.parseBoolean(p.getProperty("relief"));
            yaw = Double.parseDouble(p.getProperty("yaw", "20"));
            pitch = Math.clamp(Double.parseDouble(p.getProperty("pitch", "36")), LOW, HIGH);
        } catch (IOException | NumberFormatException e) { ElysiumRoutes.LOG.warn("Could not read {}", FILE, e); }
    }
    static void save() {
        Properties p = new Properties();
        p.setProperty("relief", "" + on);
        p.setProperty("yaw", "" + Math.round(yaw));
        p.setProperty("pitch", "" + Math.round(pitch));
        try (OutputStream out = Files.newOutputStream(FILE)) { p.store(out, "How the sky table's screen was left"); } catch (IOException e) { ElysiumRoutes.LOG.warn("Could not write {}", FILE, e); }
    }

    /** What the mouse has hold of. */
    enum Grip { NONE, TURN, SHIFT, LIFT, MOVE }
    Grip grip = Grip.NONE;

    private final SurfaceTiling surface;
    private Relief land;
    private boolean sampling;
    private long looked, stamp;
    private double wantX, wantZ, wantSpan;
    /** The page, its middle, and how far the land reaches from it. */
    private int left, top, right, bottom;
    private double midX, midY, reach;
    /** The middle of the map, pixels to a block, how many of those blocks a block of height is worth, and the height that lies level with the middle. */
    private double atX, atZ, scale = Double.NaN, steep = 1.5, level;
    private double sinYaw, cosYaw, sinPitch, cosPitch;
    private long drawnAt;

    ReliefView(SurfaceTiling surface) { this.surface = surface; }

    /** Once a frame, before anything is asked of it. */
    void frame(int left, int top, int right, int bottom, double atX, double atZ, double zoom, List<Piece> pieces, Route route) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        midX = (left + right) / 2.0;
        midY = (top + bottom) / 2.0 + (bottom - top) * 0.02;
        reach = Math.min((right - left) * 0.48, (bottom - top) * 0.78);
        this.atX = atX;
        this.atZ = atZ;
        sinYaw = Math.sin(Math.toRadians(yaw));
        cosYaw = Math.cos(Math.toRadians(yaw));
        sinPitch = Math.sin(Math.toRadians(pitch));
        cosPitch = Math.cos(Math.toRadians(pitch));
        long now = System.currentTimeMillis();
        // It grows and shrinks into a new zoom rather than jumping there.
        double ease = Double.isNaN(scale) ? 1 : 1 - Math.exp(-Math.min(200, now - drawnAt) / 70.0);
        boolean first = Double.isNaN(scale);
        drawnAt = now;
        scale = first ? zoom : scale + (zoom - scale) * ease;
        sample(now, zoom);
        if (land == null || Float.isNaN(land.low)) { if (first || land == null) level = pieces.isEmpty() ? 64 : pieces.getFirst().y(); return; }
        // Heights keep their measure while one of them is in the hand.
        if (grip == Grip.LIFT || grip == Grip.MOVE) return;
        double lo = land.low, hi = land.high, top2 = hi, across = reach / zoom;
        for (Piece p : pieces) if (Math.hypot(p.x() - atX, p.z() - atZ) < across) top2 = Math.max(top2, p.y());
        for (Route.Stop s : route.stops()) if (s.height() != Route.Stop.GROUND && Math.hypot(s.x() - atX, s.z() - atZ) < across) top2 = Math.max(top2, s.height());
        // Gentle land is made steeper, to be readable; but everything has to stay on the page.
        double tall = bottom - top, want = Math.clamp(tall * 0.2 / Math.max(1, hi - lo) / zoom, 1.5, 4), most = tall * 0.5 / Math.max(1, top2 - lo) / zoom;
        double to = Math.min(want, most), mid = lo + (top2 - lo) * 0.45;
        if (fresh) { steep = to; level = mid; fresh = false; } else { steep += (to - steep) * ease; level += (mid - level) * ease; }
    }
    /** The first land has only just come: nothing to ease from. */
    private boolean fresh = true;

    private void sample(long now, double zoom) {
        double span = 2.1 * reach / zoom, cell = span / CELLS, x = Math.round(atX / cell) * cell, z = Math.round(atZ / cell) * cell;
        if (sampling || now - looked < 120) return;
        boolean same = land != null && Math.abs(span - wantSpan) < 1e-6 * span && Math.hypot(x - wantX, z - wantZ) < cell * 1.5;
        if (same && (surface.stamp() == stamp || now - looked < 1000)) return;
        looked = now;
        sampling = true;
        wantX = x;
        wantZ = z;
        wantSpan = span;
        long is = surface.stamp();
        TableRenderer.WORKER.execute(() -> {
            Relief out = null;
            try { out = Relief.of(surface, x, z, span, CELLS); } catch (Throwable t) { ElysiumRoutes.LOG.error("Could not sample the land", t); }
            Relief found = out;
            Minecraft.getInstance().execute(() -> { sampling = false; stamp = is; if (found != null) land = found; });
        });
    }

    // ---- from the world to the page and back

    double x(double x, double z) { return midX + ((x - atX) * cosYaw - (z - atZ) * sinYaw) * scale; }
    double y(double x, double high, double z) { return midY + ((x - atX) * sinYaw + (z - atZ) * cosYaw) * scale * sinPitch - (high - level) * lift(); }
    /** Pixels up the page to a block up in the world. */
    private double lift() { return scale * steep * cosPitch; }
    double out(double x, double z) { return Math.hypot(x - atX, z - atZ) * scale / reach; }

    float ground(double x, double z) {
        float h = land == null ? Float.NaN : land.height(x, z);
        return !Float.isNaN(h) ? h : land == null || Float.isNaN(land.low) ? (float) level : land.low;
    }

    /** The land under a point of the page: x and z, or nothing off its edge. */
    double[] pick(double px, double py) {
        double rx = (px - midX) / scale, lo = land == null || Float.isNaN(land.low) ? level : land.low, hi = land == null || Float.isNaN(land.high) ? level : land.high;
        // Down along the line of sight, until it is no longer above the land.
        int steps = 240;
        double[] best = null;
        for (int k = 0; k <= steps; k++) {
            double h = hi + 1 - (hi + 1 - lo) * k / steps, rz = (py - midY + (h - level) * lift()) / scale / sinPitch, x = atX + rx * cosYaw + rz * sinYaw, z = atZ - rx * sinYaw + rz * cosYaw;
            best = new double[]{x, z};
            if (ground(x, z) >= h) break;
        }
        return out(best[0], best[1]) > 1 ? null : best;
    }

    // ---- hands on it

    void turn(double dx, double dy) {
        yaw = (yaw + dx * 0.5) % 360;
        pitch = Math.clamp(pitch + dy * 0.35, LOW, HIGH);
    }
    /** A way across the page as a way across the map under it. */
    double[] across(double dx, double dy) { dy /= sinPitch; return new double[]{dx * cosYaw + dy * sinYaw, -dx * sinYaw + dy * cosYaw}; }
    double lifted(double dy) { return -dy / Math.max(1e-6, lift()); }

    // ---- drawing

    void draw(GuiGraphicsExtractor g) {
        g.fill(left, top, right, bottom, 0xFF000000 | Glow.DARK);
        if (land == null) return;
        // The edge of what it throws; the land stands in front of it.
        float base = land.low;
        double px = 0, py = 0;
        Glow.begin();
        if (!Float.isNaN(base)) for (int k = 0; k <= 72; k++) {
            double a = Math.PI * k / 36, wx = atX + Math.cos(a) * reach / scale, wz = atZ + Math.sin(a) * reach / scale, x = x(wx, wz), y = y(wx, base, wz);
            if (k > 0) Glow.line(g, px, py, x, y, 0.5, Glow.DIM, 0.45f);
            px = x;
            py = y;
        }
        Glow.end(g);
        ((GuiLayersMixin) (Object) g).elysium$layers().addGuiElement(new Land(mesh(), new Matrix3x2f(g.pose()), new ScreenRectangle(left, top, right - left, bottom - top)));
        double n = reach / scale * 1.04;
        Minecraft mc = Minecraft.getInstance();
        int nx = (int) Math.round(x(atX, atZ - n)), ny = (int) Math.round(y(atX, Float.isNaN(base) ? level : base, atZ - n));
        g.text(mc.font, "N", Math.clamp(nx - 2, left + 4, right - 9), Math.clamp(ny - 4, top + 4, bottom - 12), 0xFF000000 | Glow.DIM, false);
    }

    /** X, y and color of every corner, four corners to a sheet, from the back to the front. */
    private int[] mesh() {
        Relief l = land;
        int n = l.cells;
        float[] xs = new float[(n + 1) * (n + 1)], ys = new float[xs.length];
        int[] colors = new int[xs.length];
        double step = l.span / n;
        for (int j = 0; j <= n; j++) for (int i = 0; i <= n; i++) {
            int k = j * (n + 1) + i;
            float h = l.land[k];
            if (Float.isNaN(h)) continue;
            double wx = l.x(i), wz = l.z(j);
            xs[k] = (float) x(wx, wz);
            ys[k] = (float) y(wx, h, wz);
            // Lit from the northwest, as maps are, whichever way it is turned; and lighter the higher.
            float e = l.at(Math.min(n, i + 1), j), w = l.at(Math.max(0, i - 1), j), s = l.at(i, Math.min(n, j + 1)), o = l.at(i, Math.max(0, j - 1));
            double slope = Float.isNaN(e + w + s + o) ? 0 : ((e - w) + (s - o)) / (2 * step) * steep;
            double bright = Math.clamp(0.34 + 0.30 * (h - l.low) / Math.max(1, l.high - l.low) + 0.34 * slope, 0.14, 0.9), fade = Math.clamp((1 - out(wx, wz)) / 0.08, 0, 1);
            // It thins out towards what nobody has seen.
            if (i > 0 && j > 0 && i < n && j < n && Float.isNaN(e + w + s + o + l.at(i - 1, j - 1) + l.at(i + 1, j - 1) + l.at(i - 1, j + 1) + l.at(i + 1, j + 1))) fade = 0;
            colors[k] = (int) (245 * fade) << 24 | (int) (0x0E + 0x46 * bright) << 16 | (int) (0x1A + 0x80 * bright) << 8 | (int) (0x1D + 0x80 * bright);
        }
        it.unimi.dsi.fastutil.ints.IntArrayList out = new it.unimi.dsi.fastutil.ints.IntArrayList(n * n * 14);
        for (int a = 0; a < n; a++) for (int b = 0; b < n; b++) {
            int i = sinYaw > 0 ? b : n - 1 - b, j = cosYaw > 0 ? a : n - 1 - a, k = j * (n + 1) + i;
            if (Float.isNaN(l.land[k] + l.land[k + 1] + l.land[k + n + 1] + l.land[k + n + 2])) continue;
            if ((colors[k] | colors[k + 1] | colors[k + n + 1] | colors[k + n + 2]) >>> 24 == 0) continue;
            int[] c = {k, k + n + 1, k + n + 2, k + 1};
            double area = 0;
            for (int q = 0; q < 4; q++) area += (double) xs[c[q]] * ys[c[(q + 1) % 4]] - (double) xs[c[(q + 1) % 4]] * ys[c[q]];
            // Turned away from us: whatever is in front of it will cover it, or nothing does and we see its edge.
            for (int q = 0; q < 4; q++) { int v = c[area < 0 ? q : 3 - q]; out.add(Float.floatToRawIntBits(xs[v])); out.add(Float.floatToRawIntBits(ys[v])); out.add(colors[v]); }
            if (area >= 0) continue;
            for (int m = l.first[j * n + i]; m < l.first[j * n + i + 1]; m += 5) {
                double x0 = l.x(l.lines[m]), z0 = l.z(l.lines[m + 1]), x1 = l.x(l.lines[m + 2]), z1 = l.z(l.lines[m + 3]), h = l.lines[m + 4];
                double ax = x(x0, z0), ay = y(x0, h, z0), bx = x(x1, z1), by = y(x1, h, z1), run = Math.hypot(bx - ax, by - ay);
                if (run < 0.05) continue;
                boolean bold = l.bold(l.lines[m + 4]);
                double wide = (bold ? 0.45 : 0.28) / run, ox = -(by - ay) * wide, oy = (bx - ax) * wide;
                int light = Glow.LIGHT | (int) (Math.clamp((1 - out(x0, z0)) / 0.08, 0, 1) * (bold ? 210 : 105)) << 24;
                corner(out, ax + ox, ay + oy, light);
                corner(out, bx + ox, by + oy, light);
                corner(out, bx - ox, by - oy, light);
                corner(out, ax - ox, ay - oy, light);
            }
        }
        return out.toIntArray();
    }
    private static void corner(it.unimi.dsi.fastutil.ints.IntArrayList out, double x, double y, int color) { out.add(Float.floatToRawIntBits((float) x)); out.add(Float.floatToRawIntBits((float) y)); out.add(color); }

    private record Land(int[] mesh, Matrix3x2f pose, ScreenRectangle page) implements GuiElementRenderState {
        @Override public void buildVertices(VertexConsumer to) { for (int k = 0; k < mesh.length; k += 3) to.addVertexWith2DPose(pose, Float.intBitsToFloat(mesh[k]), Float.intBitsToFloat(mesh[k + 1])).setColor(mesh[k + 2]); }
        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public ScreenRectangle scissorArea() { return page; }
        @Override public ScreenRectangle bounds() { return page; }
    }

    /** An airship: a dart, and a thread down to the land under it. */
    void dart(GuiGraphicsExtractor g, Piece p, float strength) {
        double x = x(p.x(), p.z()), y = y(p.x(), p.y(), p.z()), foot = y(p.x(), ground(p.x(), p.z()), p.z()), a = Math.toRadians(p.turned()), fx = -Math.sin(a), fz = Math.cos(a);
        Glow.line(g, x, y, x, foot, 0.5, Glow.LIGHT, 0.45f * strength);
        ring(g, x, foot, 3, 0.4f * strength);
        double[][] hull = {{8, 0}, {-5, 4.5}, {-2.5, 0}, {-5, -4.5}};
        double[][] at = new double[4][];
        for (int k = 0; k < 4; k++) {
            double wx = fx * hull[k][0] - fz * hull[k][1], wz = fz * hull[k][0] + fx * hull[k][1];
            at[k] = new double[]{x + wx * cosYaw - wz * sinYaw, y + (wx * sinYaw + wz * cosYaw) * sinPitch};
        }
        for (int k = 0; k < 4; k++) Glow.line(g, at[k][0], at[k][1], at[(k + 1) % 4][0], at[(k + 1) % 4][1], 1.3, Glow.LIGHT, strength);
    }
    /** How long a pin looks from here: it stands upright, so from above one sees mostly its head. */
    double pin() { return 5 + 15 * cosPitch; }
    /** What a marker of the atlas stands on: a pin of its color, over a dot of light. */
    void pin(GuiGraphicsExtractor g, double x, double y, double tall, MarkerTexture sign, Integer color, boolean hot) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(0.5f, 0.5f);
        int tint = color != null ? Lights.tint(0xFF000000 | color) & 0xFFFFFF : Glow.LIGHT, light = 0xFF000000 | ARGB.srgbLerp(0.35f, tint, 0xFFFFFF), dark = 0xFF000000 | ARGB.srgbLerp(0.2f, tint, 0x000000);
        // The dot lies on the land, full where a stop's ring is hollow. Then the needle, lit on one side and thinner towards the point.
        disc(g, 11, tint, hot ? 0x50 : 0x38);
        disc(g, 7, tint, hot ? 0xA0 : 0x78);
        disc(g, 4, ARGB.srgbLerp(0.1f, tint, 0xFFFFFF), 0xFF);
        disc(g, 1.6, ARGB.srgbLerp(0.8f, tint, 0xFFFFFF), 0xFF);
        int l = (int) (tall * 2);
        Glow.rect(g, -2, -l, 3, -l / 3, 0xFF1A1F22);
        Glow.rect(g, -1, -l / 3, 1, 0, dark);
        Glow.rect(g, -1, -l, 2, -l / 3, dark);
        Glow.rect(g, -1, -l, 0, -2, light);
        g.pose().popMatrix();
    }
    /** And its head: the same sign in the same color, cut out of something thick unless there are very many. */
    void head(GuiGraphicsExtractor g, double x, double y, double tall, MarkerTexture sign, Integer color, boolean hot, int thick) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) (y - tall));
        float[] accent = color == null ? null : ColorUtil.componentsFromRgb(color);
        float size = hot ? 0.95f : 0.75f;
        for (int k = thick; k > 0; k--) sign.draw(g, k * 0.55, k * 0.45, size, 1, accent, 0.28f + 0.07f * (3 - k), 1);
        sign.draw(g, 0, 0, size, 1, accent, hot ? 1 : 0.94f, 1);
        g.pose().popMatrix();
    }

    /** A round patch lying on the land, drawn in rows. */
    private void disc(GuiGraphicsExtractor g, double r, int tint, int alpha) {
        int high = (int) Math.max(1, Math.round(r * sinPitch));
        for (int y = -high; y < high; y++) {
            double t = (y + 0.5) / high;
            int wide = (int) Math.round(r * Math.sqrt(1 - t * t));
            if (wide > 0) Glow.rect(g, -wide, y, wide, y + 1, alpha << 24 | tint & 0xFFFFFF);
        }
    }

    /** A ring lying on the land. */
    void ring(GuiGraphicsExtractor g, double x, double y, double r, float strength) {
        for (int k = 0; k < 10; k++) {
            double a = Math.PI * k / 5, b = Math.PI * (k + 1) / 5;
            Glow.line(g, x + Math.cos(a) * r, y + Math.sin(a) * r * sinPitch, x + Math.cos(b) * r, y + Math.sin(b) * r * sinPitch, 0.7, Glow.LIGHT, strength);
        }
    }
}
