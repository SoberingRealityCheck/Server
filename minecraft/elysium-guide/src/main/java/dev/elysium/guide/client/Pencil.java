package dev.elysium.guide.client;

import dev.elysium.guide.ElysiumGuide;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Charcoal lines and dots (tools/draw_lines.py). A seed picks one of the strokes, so no two lines on a page look alike. */
final class Pencil {
    private static final Identifier LINES = ElysiumGuide.id("textures/gui/lines.png");
    private static final int LONG = 800, HIGH = 16, KINDS = 8;

    /** A line across, its middle on y. */
    static void rule(GuiGraphicsExtractor g, int seed, int x, int y, int w, int colour) {
        if (w > 0) g.blit(RenderPipelines.GUI_TEXTURED, LINES, x, y - 2, 0, Math.floorMod(seed, KINDS) * HIGH, w, 4, LONG, HIGH, LONG, HIGH * (KINDS + 1), colour);
    }

    /** A line down, its middle on x. */
    static void down(GuiGraphicsExtractor g, int seed, int x, int y, int h, int colour) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate((float) Math.PI / 2);
        rule(g, seed, 0, 0, h, colour);
        g.pose().popMatrix();
    }

    /** Four lines around a box, each running a little past the corners. */
    static void frame(GuiGraphicsExtractor g, int seed, int x, int y, int w, int h, int colour) {
        int over = w > 30 ? 2 : 0;
        rule(g, seed, x - over, y, w + 2 * over, colour);
        rule(g, seed + 3, x - over, y + h, w + 2 * over, colour);
        down(g, seed + 5, x, y - over, h + 2 * over, colour);
        down(g, seed + 6, x + w, y - over, h + 2 * over, colour);
    }

    /** A dot four units across. */
    static void dot(GuiGraphicsExtractor g, int seed, int x, int y, int colour) {
        g.blit(RenderPipelines.GUI_TEXTURED, LINES, x, y, Math.floorMod(seed, KINDS) * 16, HIGH * KINDS, 4, 4, 16, 16, LONG, HIGH * (KINDS + 1), colour);
    }

    private Pencil() {}
}
