package dev.elysium.routes.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.map.SurfaceTiling;
import dev.elysium.routes.ElysiumRoutes;
import dev.elysium.routes.March;
import dev.elysium.routes.Piece;
import dev.elysium.routes.Route;
import dev.elysium.routes.WarTableEntity;
import folk.sisby.antique_atlas.WorldAtlasData;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** What stands in the air over a sky table: the land in relief, and the airships' routes above it at their heights, all of it light. */
final class SkyRenderer {
    private static final int CELLS = 40, RIBS = 5;
    /** How wide it stands, how high at most, and how far over the table's top. */
    private static final float WIDE = 1.5f, TALL = 0.8f, FLOOR = 14 / 16f + 0.1f;
    private static final Identifier BLANK = ElysiumRoutes.id("light");
    private static RenderType light;

    /** One table's picture of the land, sampled off the game's thread. */
    static final class Relief {
        boolean sampling;
        long looked, stamp = -1;
        double midX = Double.NaN, midZ, span;
        /** World heights at the corners of the cells; not a number where nobody has looked. */
        float[] land;
        float low, rise;
        List<Piece> pieces = List.of();
    }

    private SkyRenderer() { }

    static Relief refresh(WarTableEntity e) {
        Relief r = e.drawn instanceof Relief was ? was : new Relief();
        e.drawn = r;
        r.pieces = e.pieces();
        long now = System.currentTimeMillis();
        if (r.sampling || now - r.looked < 500) return r;
        r.looked = now;
        SurfaceTiling land = WorldAtlasData.getOrCreate(e.getLevel().dimension()).surface();
        boolean moved = frame(r, e);
        if (!moved && r.land != null && land.stamp() == r.stamp) { fit(r, r.land); return r; }
        r.sampling = true;
        long stamp = land.stamp();
        double midX = r.midX, midZ = r.midZ, span = r.span;
        TableRenderer.WORKER.execute(() -> {
            float[] out = new float[(CELLS + 1) * (CELLS + 1)];
            try {
                for (int j = 0; j <= CELLS; j++) for (int i = 0; i <= CELLS; i++) out[j * (CELLS + 1) + i] = land.heightAt((int) Math.floor(midX + (i / (double) CELLS - 0.5) * span), (int) Math.floor(midZ + (j / (double) CELLS - 0.5) * span));
            } catch (Throwable t) { ElysiumRoutes.LOG.error("Could not sample a table's land", t); java.util.Arrays.fill(out, Float.NaN); }
            fill(out);
            Minecraft.getInstance().execute(() -> { r.sampling = false; r.stamp = stamp; fit(r, out); r.land = out; });
        });
        return r;
    }

    /** Gaps a few cells wide, mostly water nobody has measured, lie as low as what is round them. */
    private static void fill(float[] land) {
        int n = CELLS + 1;
        for (int round = 0; round < 3; round++) {
            float[] was = land.clone();
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                if (!Float.isNaN(was[j * n + i])) continue;
                float low = Float.NaN;
                int known = 0;
                for (int dj = -1; dj <= 1; dj++) for (int di = -1; di <= 1; di++) {
                    if (i + di < 0 || j + dj < 0 || i + di >= n || j + dj >= n) continue;
                    float h = was[(j + dj) * n + i + di];
                    if (Float.isNaN(h)) continue;
                    known++;
                    if (!(low <= h)) low = h;
                }
                if (known > 1) land[j * n + i] = low;
            }
        }
    }

    /** Everything that flies and every stop inside the circle. True if it had to move for that. */
    private static boolean frame(Relief r, WarTableEntity e) {
        Vec3 here = WarTableEntity.place(e.getLevel(), e.getBlockPos());
        double x0 = here.x, x1 = here.x, z0 = here.z, z1 = here.z;
        for (Piece p : r.pieces) {
            x0 = Math.min(x0, p.x()); x1 = Math.max(x1, p.x()); z0 = Math.min(z0, p.z()); z1 = Math.max(z1, p.z());
            for (Route.Stop s : p.route().stops()) { x0 = Math.min(x0, s.x()); x1 = Math.max(x1, s.x()); z0 = Math.min(z0, s.z()); z1 = Math.max(z1, s.z()); }
        }
        double need = Math.hypot(x1 - x0, z1 - z0) * 1.15, span = 256, mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
        while (span < need) span *= 1.5;
        if (!Double.isNaN(r.midX) && span >= r.span / 2.5 && Math.hypot(mx - r.midX, mz - r.midZ) * 2 + need <= r.span * 1.1) return false;
        r.midX = mx;
        r.midZ = mz;
        r.span = span;
        return true;
    }

    private static void fit(Relief r, float[] land) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (float h : land) if (!Float.isNaN(h)) { lo = Math.min(lo, h); hi = Math.max(hi, h); }
        for (Piece p : r.pieces) {
            lo = Math.min(lo, p.y());
            hi = Math.max(hi, p.y());
            for (Route.Stop s : p.route().stops()) if (s.height() != Route.Stop.GROUND) { lo = Math.min(lo, s.height()); hi = Math.max(hi, s.height()); }
        }
        r.low = lo > hi ? 0 : lo;
        // Half as steep again as it is, if there is room for that.
        r.rise = (float) Math.min(1.5 * WIDE / r.span, TALL / Math.max(1, hi - lo));
    }

    // ---- drawing

    static void submit(Relief r, PoseStack pose, SubmitNodeCollector out) {
        if (r.land == null) return;
        if (light == null) {
            DynamicTexture blank = new DynamicTexture(BLANK::toString, 1, 1, false);
            NativeImage image = blank.getPixels();
            image.setPixel(0, 0, -1);
            blank.upload();
            Minecraft.getInstance().getTextureManager().register(BLANK, blank);
            light = RenderTypes.eyes(BLANK);
        }
        long now = System.currentTimeMillis();
        // An old machine: it never holds quite still.
        float shiver = 0.94f + 0.04f * (float) Math.sin(now / 90.0) + (now / 70 % 37 == 0 ? -0.2f : 0);
        out.submitCustomGeometry(pose, light, (at, to) -> {
            Pen pen = new Pen(at, to, shiver);
            land(pen, r);
            for (Piece p : r.pieces) ship(pen, r, p, now);
        });
    }

    private record Pen(PoseStack.Pose at, VertexConsumer to, float power) {
        /** Brightness is how solid it is: Illuminate adds anything thinner than 0.6 to what is behind it, and lays anything thicker over it. */
        void corner(float x, float y, float z, float b) {
            b = Math.clamp(b * power, 0, 1);
            to.addVertex(at, x, y, z).setColor((int) (255 * b) << 24 | Glow.LIGHT).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(at, 0, 1, 0);
        }
        /** A thread of light: two ribbons crossed, seen from wherever one stands. */
        void line(float x0, float y0, float z0, float x1, float y1, float z1, float wide, float b0, float b1) {
            float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, flat = (float) Math.hypot(dx, dz), all = (float) Math.sqrt(flat * flat + dy * dy);
            if (all < 1e-5f) return;
            float h = wide / 2, ax = flat < 1e-5f ? h : -dz / flat * h, az = flat < 1e-5f ? 0 : dx / flat * h;
            // The second stands square on the first and on the line.
            float bx = -dy / all * (flat < 1e-5f ? 0 : dx / flat) * h, by = flat / all * h, bz = flat < 1e-5f ? h : -dy / all * dz / flat * h;
            ribbon(x0, y0, z0, x1, y1, z1, ax, 0, az, b0, b1);
            ribbon(x0, y0, z0, x1, y1, z1, bx, by, bz, b0, b1);
        }
        private void ribbon(float x0, float y0, float z0, float x1, float y1, float z1, float ax, float ay, float az, float b0, float b1) {
            for (int side = 1; side >= -1; side -= 2) {
                corner(x0 - ax * side, y0 - ay * side, z0 - az * side, b0);
                corner(x0 + ax * side, y0 + ay * side, z0 + az * side, b0);
                corner(x1 + ax * side, y1 + ay * side, z1 + az * side, b1);
                corner(x1 - ax * side, y1 - ay * side, z1 - az * side, b1);
            }
        }
    }

    private static float x(Relief r, double at) { return 0.5f + (float) ((at + 0.5 - r.midX) / r.span) * WIDE; }
    private static float z(Relief r, double at) { return 0.5f + (float) ((at + 0.5 - r.midZ) / r.span) * WIDE; }
    private static float y(Relief r, double at) { return FLOOR + (float) (at - r.low) * r.rise; }
    private static float fade(float x, float z) { return Math.clamp((WIDE / 2 - (float) Math.hypot(x - 0.5f, z - 0.5f)) / (WIDE * 0.09f), 0, 1); }

    private static void land(Pen pen, Relief r) {
        int n = CELLS + 1;
        float step = WIDE / CELLS, from = 0.5f - WIDE / 2;
        for (int j = 0; j < CELLS; j++) for (int i = 0; i < CELLS; i++) {
            float a = r.land[j * n + i], b = r.land[j * n + i + 1], c = r.land[(j + 1) * n + i], d = r.land[(j + 1) * n + i + 1];
            if (Float.isNaN(a + b + c + d)) continue;
            float x0 = from + i * step, z0 = from + j * step, x1 = x0 + step, z1 = z0 + step;
            float fa = fade(x0, z0), fb = fade(x1, z0), fc = fade(x0, z1), fd = fade(x1, z1);
            if (fa + fb + fc + fd == 0) continue;
            float ya = y(r, a), yb = y(r, b), yc = y(r, c), yd = y(r, d);
            // Lit from the northwest, as maps are.
            float shade = Math.clamp(0.10f + ((yb + yd - ya - yc) + (yc + yd - ya - yb)) / step * 0.11f, 0.04f, 0.3f);
            pen.corner(x0, ya, z0, shade * fa);
            pen.corner(x0, yc, z1, shade * fc);
            pen.corner(x1, yd, z1, shade * fd);
            pen.corner(x1, yb, z0, shade * fb);
            // And from below, or far slopes would be missing.
            pen.corner(x0, ya, z0, shade * fa);
            pen.corner(x1, yb, z0, shade * fb);
            pen.corner(x1, yd, z1, shade * fd);
            pen.corner(x0, yc, z1, shade * fc);
            if (j % RIBS == 0) pen.line(x0, ya + 0.002f, z0, x1, yb + 0.002f, z0, 0.005f, 0.5f * fa, 0.5f * fb);
            if (i % RIBS == 0) pen.line(x0, ya + 0.002f, z0, x0, yc + 0.002f, z1, 0.005f, 0.5f * fa, 0.5f * fc);
        }
        // The edge of what it throws.
        for (int k = 0; k < 48; k++) {
            double a = Math.PI * k / 24, b = Math.PI * (k + 1) / 24;
            pen.line(0.5f + (float) Math.cos(a) * WIDE / 2, FLOOR, 0.5f + (float) Math.sin(a) * WIDE / 2, 0.5f + (float) Math.cos(b) * WIDE / 2, FLOOR, 0.5f + (float) Math.sin(b) * WIDE / 2, 0.006f, 0.3f, 0.3f);
        }
    }

    /** The land under a place on the table, in the table's own measure. */
    private static float under(Relief r, float x, float z) {
        float u = (x - 0.5f + WIDE / 2) / WIDE * CELLS, v = (z - 0.5f + WIDE / 2) / WIDE * CELLS;
        int i = Math.clamp(Math.round(u), 0, CELLS), j = Math.clamp(Math.round(v), 0, CELLS);
        float h = r.land[j * (CELLS + 1) + i];
        return Float.isNaN(h) ? FLOOR : y(r, h);
    }

    private static float high(Relief r, Route.Stop s) { return s.height() == Route.Stop.GROUND ? under(r, x(r, s.x()), z(r, s.z())) + 24 * r.rise : y(r, s.height()); }

    private static void ship(Pen pen, Relief r, Piece p, long now) {
        float sx = x(r, p.x()), sy = y(r, p.y()), sz = z(r, p.z());
        double a = Math.toRadians(p.turned());
        float fx = (float) -Math.sin(a), fz = (float) Math.cos(a), l = 0.045f, w = 0.02f;
        // A small dart, nose first, with a thread down to the land.
        float[][] hull = {{sx + fx * l, sy, sz + fz * l}, {sx - fz * w - fx * l * 0.6f, sy, sz + fx * w - fz * l * 0.6f}, {sx - fx * l * 0.3f, sy + w, sz - fz * l * 0.3f}, {sx + fz * w - fx * l * 0.6f, sy, sz - fx * w - fz * l * 0.6f}, {sx - fx * l * 0.3f, sy - w, sz - fz * l * 0.3f}};
        for (int k = 1; k < 5; k++) {
            float[] u = hull[k], v = hull[k % 4 + 1];
            pen.line(hull[0][0], hull[0][1], hull[0][2], u[0], u[1], u[2], 0.008f, 1, 1);
            pen.line(u[0], u[1], u[2], v[0], v[1], v[2], 0.008f, 1, 1);
        }
        pen.line(sx, sy, sz, sx, under(r, sx, sz), sz, 0.004f, 0.5f, 0.15f);
        List<Route.Stop> stops = p.route().stops();
        if (stops.isEmpty()) return;
        boolean done = p.doing() == March.State.ARRIVED;
        int next = Math.min(p.next(), stops.size() - 1);
        if (!done) thread(pen, sx, sy, sz, x(r, stops.get(next).x()), high(r, stops.get(next)), z(r, stops.get(next).z()), 1, now);
        for (int n = 0; n < stops.size(); n++) {
            Route.Stop s = stops.get(n), from = n > 0 ? stops.get(n - 1) : p.route().patrol() && stops.size() > 2 ? stops.getLast() : null;
            float x = x(r, s.x()), y = high(r, s), z = z(r, s.z()), ground = under(r, x, z);
            if (from != null) thread(pen, x(r, from.x()), high(r, from), z(r, from.z()), x, y, z, p.route().patrol() || n > next && !done ? 1 : 0.35f, now);
            float b = p.route().patrol() || n >= next && !done ? 1 : 0.4f, size = n == stops.size() - 1 && !p.route().patrol() ? 0.03f : 0.018f;
            pen.line(x, y, z, x, ground, z, 0.004f, 0.55f * b, 0.2f * b);
            float[][] gem = {{x, y + size, z}, {x + size, y, z}, {x, y, z + size}, {x - size, y, z}, {x, y, z - size}, {x, y - size, z}};
            for (int k = 1; k <= 4; k++) {
                float[] u = gem[k], v = gem[k % 4 + 1];
                pen.line(u[0], u[1], u[2], v[0], v[1], v[2], 0.007f, b, b);
                pen.line(gem[0][0], gem[0][1], gem[0][2], u[0], u[1], u[2], 0.007f, b, b);
                pen.line(gem[5][0], gem[5][1], gem[5][2], u[0], u[1], u[2], 0.007f, b, b);
            }
            for (int k = 0; k < 12; k++) {
                double c = Math.PI * k / 6, d = Math.PI * (k + 1) / 6;
                float q = size * 0.8f;
                pen.line(x + (float) Math.cos(c) * q, ground + 0.004f, z + (float) Math.sin(c) * q, x + (float) Math.cos(d) * q, ground + 0.004f, z + (float) Math.sin(d) * q, 0.004f, 0.5f * b, 0.5f * b);
            }
        }
    }

    /** One leg of a route, with light running along it the way the ship goes. */
    private static void thread(Pen pen, float x0, float y0, float z0, float x1, float y1, float z1, float b, long now) {
        float all = (float) Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
        int parts = Math.clamp((int) (all / 0.02f), 1, 80);
        for (int k = 0; k < parts; k++) {
            float u = k / (float) parts, v = (k + 1) / (float) parts, run = (float) Math.sin((u * all / 0.12f - now / 900.0) * 2 * Math.PI), bright = b * (0.62f + 0.38f * run);
            pen.line(x0 + (x1 - x0) * u, y0 + (y1 - y0) * u, z0 + (z1 - z0) * u, x0 + (x1 - x0) * v, y0 + (y1 - y0) * v, z0 + (z1 - z0) * v, 0.014f, bright, bright);
        }
    }
}
