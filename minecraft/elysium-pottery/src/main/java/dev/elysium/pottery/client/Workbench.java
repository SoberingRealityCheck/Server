package dev.elysium.pottery.client;

import dev.elysium.pottery.ElysiumPottery;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** The corner of a potter's bench: brushes in a jar, a sponge, a tile to try a colour on. tools/bench_art.py draws the pictures. */
final class Workbench {
    private static final Identifier ART = ElysiumPottery.id("textures/gui/bench.png"), BOARD = ElysiumPottery.id("textures/gui/bench_board.png");
    static final int BRUSHES = 6, WIDTH = 176, HEIGHT = 44;
    private static final float[] LEAN = {-.30f, .20f, -.14f, .30f, -.05f, .12f}, HALF = {1.1f, 1.6f, 2.2f, 3, 3.9f, 5};
    private static final int WET = 0xFFFFF0B8;

    private final int jar;
    private final float[] up = new float[BRUSHES];
    private int x, y;

    Workbench(long seed) { jar = (int) Math.floorMod(seed >> 7, 4L); }

    void place(int width, int height) { x = Math.max(width - WIDTH + 2, width / 2 + 58); y = height - HEIGHT + 1; }

    private static void art(GuiGraphicsExtractor g, float px, float py, int u, int v, int w, int h, int color) {
        g.blit(RenderPipelines.GUI_TEXTURED, ART, Math.round(px), Math.round(py), u, v, w, h, 256, 256, color);
    }
    private int mouth() { return y + 24 - 50 + 9; }
    private float brushX(int i) { return x + 36 + LEAN[i] * 28 - 10 + 19 * LEAN[i]; }

    /** @param brush the one in use, or -1 for the sponge */
    void draw(GuiGraphicsExtractor g, int brush, int paint, int clay, double mx, double my) {
        g.blit(RenderPipelines.GUI_TEXTURED, BOARD, x - 1, y - 1, 0, 0, 180, 48, 192, 48, -1);
        int over = brushAt(mx, my);
        for (int i = BRUSHES - 1; i >= 0; i--) {
            up[i] += ((i == brush ? 9 : i == over ? 3 : 0) - up[i]) * .3f;
            float bx = brushX(i), by = mouth() - 42 - up[i];
            art(g, bx, by, i * 20, 0, 20, 64, -1);
            art(g, bx, by, i * 20, 64, 20, 64, i == brush ? 0xFF000000 | paint : 0xFFD8C4A0);
        }
        art(g, x + 8, y + 24 - 50, jar * 56, 128, 56, 64, -1);
        if (brush >= 0) art(g, x + 76, y + 2 - (sponge(mx, my) ? 2 : 0), 0, 192, 36, 24, -1);
        art(g, x + 128, y - 17, 40, 192, 32, 40, 0xFF000000 | clay);
        art(g, x + 128, y - 17, 72, 192, 32, 40, brush < 0 ? 0 : 0xFF000000 | paint);
        art(g, x + 128, y - 17, 104, 192, 32, 40, -1);
    }

    boolean sponge(double mx, double my) { return mx >= x + 76 && mx < x + 112 && my >= y && my < y + 26; }
    /** The brush the mouse is on, or -1. */
    int brushAt(double mx, double my) {
        int best = -1;
        float least = 4;
        for (int i = 0; i < BRUSHES; i++) {
            float t = (float) (my - (mouth() - 42 - up[i]));
            if (t < 0 || my > mouth() + 2) continue;
            float d = (float) Math.abs(mx - (brushX(i) + 10 + LEAN[i] * 26 - LEAN[i] * t)) - (t < 16 ? HALF[i] : 1);
            if (d < least) { least = d; best = i; }
        }
        return best;
    }
    boolean jar(double mx, double my) { return mx >= x + 22 && mx < x + 50 && my > mouth() + 2 && my < y + 26; }
    boolean on(double mx, double my) { return mx >= x && my >= y || brushAt(mx, my) >= 0 || jar(mx, my); }

    /** What the hand holds, its tip at the mouse. */
    static void hand(GuiGraphicsExtractor g, int brush, int paint, double mx, double my) {
        if (brush < 0) { art(g, (float) mx - 18, (float) my - 12, 0, 192, 36, 24, WET); return; }
        int u = 120 + brush % 4 * 32, v = brush / 4 * 64;
        art(g, (float) mx - 1, (float) my - 31, u, v, 32, 32, -1);
        art(g, (float) mx - 1, (float) my - 31, u, v + 32, 32, 32, 0xFF000000 | paint);
    }
    /** The painting mod's eyedropper. */
    static void dropper(GuiGraphicsExtractor g, double mx, double my) {
        g.blit(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("xercapaint", "textures/gui/palette.png"), (int) mx, (int) my - 14, 25, 242, 14, 14, 256, 256, -1);
    }
}
