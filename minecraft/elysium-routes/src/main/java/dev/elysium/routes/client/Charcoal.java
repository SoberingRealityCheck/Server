package dev.elysium.routes.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.elysium.routes.ElysiumRoutes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Strokes of a charcoal stick: broken by the grain of the paper, a little unsteady, heavier in some places than in others. The same stroke always falls the same way. */
final class Charcoal {
    /** Red charcoal for orders, and plain graphite for what a mech makes of them. */
    static final int RED = 0xA52A17, GRAPHITE = 0x3A322E;
    private static final Identifier STRIP = ElysiumRoutes.id("charcoal_strip");
    private static final int LONG = 256, WIDE = 16;
    private static boolean made;

    private Charcoal() { }

    private static float hash(long a, long b) {
        long h = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 32;
        h *= 0xD6E8FEB86659FD93L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }
    private static float noise(double x, double y, double cell) {
        x /= cell;
        y /= cell;
        long i = (long) Math.floor(x), j = (long) Math.floor(y);
        float u = (float) (x - i), v = (float) (y - j);
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        return (hash(i, j) * (1 - u) + hash(i + 1, j) * u) * (1 - v) + (hash(i, j + 1) * (1 - u) + hash(i + 1, j + 1) * u) * v;
    }

    /** How much of the paper's grain a stroke covers: {@code off} is how far from its middle, from 0 to 1 at its edge; x and y are on the paper. */
    private static float cover(double off, double x, double y, double along) {
        float tooth = 0.55f * noise(x, y, 1.3) + 0.45f * noise(x, y, 3.1), press = 0.75f + 0.35f * noise(along, 7, 23);
        return Math.clamp((float) ((press * (1.15 - off * off) - 0.95 * tooth) * 2.2), 0, 1);
    }

    // ---- on a picture, for the table's top

    /** A stroke {@code wide} pixels across on straight-alpha ARGB rows. */
    static void stroke(int[] page, int width, int height, double x0, double y0, double x1, double y1, double wide, int color, float strength) {
        double length = Math.hypot(x1 - x0, y1 - y0), ux = length < 1e-6 ? 1 : (x1 - x0) / length, uy = length < 1e-6 ? 0 : (y1 - y0) / length, half = wide / 2, pad = half + 2;
        int left = Math.max(0, (int) (Math.min(x0, x1) - pad)), right = Math.min(width - 1, (int) (Math.max(x0, x1) + pad)), top = Math.max(0, (int) (Math.min(y0, y1) - pad)), bottom = Math.min(height - 1, (int) (Math.max(y0, y1) + pad));
        for (int y = top; y <= bottom; y++) for (int x = left; x <= right; x++) {
            double dx = x + 0.5 - x0, dy = y + 0.5 - y0, along = dx * ux + dy * uy, held = Math.clamp(along, 0, length);
            double sway = length < 12 ? 0 : (noise(x0 + held * ux, y0 + held * uy, 19) - 0.5) * 2.4;
            double off = Math.hypot(along - held, dy * ux - dx * uy - sway) / half;
            if (off >= 1.05) continue;
            blend(page, y * width + x, color, cover(off, x, y, along + x0) * strength);
        }
    }

    static void blend(int[] page, int at, int color, float a) {
        int was = page[at];
        float keep = 1 - a;
        page[at] = 0xFF000000 | (int) ((was >> 16 & 255) * keep + (color >> 16 & 255) * a) << 16 | (int) ((was >> 8 & 255) * keep + (color >> 8 & 255) * a) << 8 | (int) ((was & 255) * keep + (color & 255) * a);
    }

    // ---- on the screen

    private static void make() {
        if (made) return;
        made = true;
        DynamicTexture strip = new DynamicTexture(STRIP::toString, LONG, WIDE, false);
        NativeImage image = strip.getPixels();
        for (int y = 0; y < WIDE; y++) for (int x = 0; x < LONG; x++)
            image.setPixel(x, y, Math.round(255 * cover(Math.abs(y + 0.5 - WIDE / 2.0) / (WIDE / 2.0 - 1), x, y, x)) << 24 | 0xFFFFFF);
        strip.upload();
        Minecraft.getInstance().getTextureManager().register(STRIP, strip);
    }

    /** The same stroke on the map's page, where distances are in the screen's own units. {@code seed} keeps a line's wobble with the land, not with the screen. */
    static void stroke(GuiGraphicsExtractor to, double x0, double y0, double x1, double y1, double wide, int color, float strength, long seed) {
        make();
        double length = Math.hypot(x1 - x0, y1 - y0);
        if (length < 0.1) return;
        int argb = Math.round(255 * strength) << 24 | color;
        double ux = (x1 - x0) / length, uy = (y1 - y0) / length;
        int parts = length < 10 ? 1 : (int) Math.min(200, Math.ceil(length / 14));
        double px = x0, py = y0;
        for (int n = 1; n <= parts; n++) {
            double sway = n == parts ? 0 : (hash(seed, n) - 0.5) * 1.6, x = x0 + ux * length * n / parts - uy * sway, y = y0 + uy * length * n / parts + ux * sway, run = Math.hypot(x - px, y - py);
            int u = (int) (hash(seed, n + 991) * (LONG - 100)), texels = Math.clamp((int) Math.ceil(run * WIDE / wide / 2), 4, 99);
            to.pose().pushMatrix();
            to.pose().translate((float) px, (float) py);
            to.pose().rotate((float) Math.atan2(y - py, x - px));
            to.pose().scale((float) ((run + 0.4) / texels), (float) (wide / WIDE));
            to.blit(RenderPipelines.GUI_TEXTURED, STRIP, 0, -WIDE / 2, u, 0, texels, WIDE, LONG, WIDE, argb);
            to.pose().popMatrix();
            px = x;
            py = y;
        }
    }
}
