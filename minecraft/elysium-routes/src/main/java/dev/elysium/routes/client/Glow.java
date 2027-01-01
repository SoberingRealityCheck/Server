package dev.elysium.routes.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Lines of light, for what a sky table throws up: a thin bright core in a wide faint one. */
final class Glow {
    /** Bone white, a little cold, as the old projectors have it; and the dark it is read against. */
    static final int LIGHT = 0xBFEDE4, DIM = 0x6FA8A2, DARK = 0x0E1A1D;

    private Glow() { }

    static void line(GuiGraphicsExtractor to, double x0, double y0, double x1, double y1, double wide, int color, float strength) {
        double length = Math.hypot(x1 - x0, y1 - y0);
        if (length < 0.1 || strength <= 0) return;
        to.pose().pushMatrix();
        to.pose().translate((float) x0, (float) y0);
        to.pose().rotate((float) Math.atan2(y1 - y0, x1 - x0));
        // Drawn four times as large and shrunk, for widths of less than a pixel.
        to.pose().scale(0.25f, 0.25f);
        int l = (int) Math.round(length * 4), core = Math.max(1, (int) Math.round(wide * 2)), halo = core + (int) Math.round(wide * 5);
        to.fill(0, -halo, l, halo, Math.round(38 * strength) << 24 | color);
        to.fill(0, -(core + halo) / 2, l, (core + halo) / 2, Math.round(50 * strength) << 24 | color);
        to.fill(0, -core, l, core, Math.round(235 * strength) << 24 | color);
        to.pose().popMatrix();
    }

    /** A line broken into dashes that run along it. */
    static void dashes(GuiGraphicsExtractor to, double x0, double y0, double x1, double y1, double wide, int color, float strength) {
        line(to, x0, y0, x1, y1, wide * 0.6, color, strength * 0.45f);
        double length = Math.hypot(x1 - x0, y1 - y0), run = (System.currentTimeMillis() % 1400) / 1400.0 * 14;
        int most = 0;
        for (double d = run - 14; d < length && most++ < 300; d += 14) {
            double a = Math.max(0, d) / length, b = Math.min(length, d + 7) / length;
            if (b > a) line(to, x0 + (x1 - x0) * a, y0 + (y1 - y0) * a, x0 + (x1 - x0) * b, y0 + (y1 - y0) * b, wide, color, strength);
        }
    }

    /** A ring to pass by, or a diamond to stop at. */
    static void mark(GuiGraphicsExtractor to, double x, double y, double r, boolean last, float strength) {
        int sides = last ? 4 : 10;
        for (int k = 0; k < sides; k++) {
            double a = 2 * Math.PI * k / sides, b = 2 * Math.PI * (k + 1) / sides;
            line(to, x + r * Math.sin(a), y - r * Math.cos(a), x + r * Math.sin(b), y - r * Math.cos(b), 0.9, LIGHT, strength);
        }
        if (last) line(to, x - 1, y, x + 1, y, 2, LIGHT, strength);
    }
}
