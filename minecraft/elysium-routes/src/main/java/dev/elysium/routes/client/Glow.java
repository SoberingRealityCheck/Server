package dev.elysium.routes.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.routes.mixin.GuiLayersMixin;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

/** Lines of light, for what a sky table throws up: a thin bright core in a wide faint one. */
final class Glow {
    /** Bone white, a little cold, as the old projectors have it; and the dark it is read against. */
    static final int LIGHT = 0xBFEDE4, DIM = 0x6FA8A2, DARK = 0x0E1A1D;

    private Glow() { }

    // The game looks up every rectangle against all it has on the page so far, so a few thousand of them take it longer than all the rest. They go to it in one piece.
    private static final IntArrayList quads = new IntArrayList();
    private static int depth;
    private static ScreenRectangle page;
    /** Cuts off what would stand out over a page, until {@link #whole}. The game doesn't tell anyone what it cuts itself. */
    static void cut(GuiGraphicsExtractor to, int x0, int y0, int x1, int y1) { to.enableScissor(x0, y0, x1, y1); page = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformAxisAligned(to.pose()); }
    static void whole(GuiGraphicsExtractor to) { to.disableScissor(); page = null; }
    /** What is drawn from here to the matching {@link #end} goes on the page together, under whatever comes after that. */
    static void begin() { depth++; }
    static void end(GuiGraphicsExtractor to) {
        if (--depth > 0 || quads.isEmpty()) return;
        int[] all = quads.toIntArray();
        quads.clear();
        float x0 = Float.MAX_VALUE, y0 = x0, x1 = -x0, y1 = -x0;
        for (int k = 0; k < all.length; k += 3) {
            float x = Float.intBitsToFloat(all[k]), y = Float.intBitsToFloat(all[k + 1]);
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
        }
        ScreenRectangle round = new ScreenRectangle((int) Math.floor(x0), (int) Math.floor(y0), (int) Math.ceil(x1) - (int) Math.floor(x0) + 1, (int) Math.ceil(y1) - (int) Math.floor(y0) + 1), cut = page;
        if (cut != null) round = round.intersection(cut);
        if (round != null) ((GuiLayersMixin) (Object) to).elysium$layers().addGuiElement(new Sheet(all, cut, round));
    }
    static void rect(GuiGraphicsExtractor to, double x0, double y0, double x1, double y1, int color) {
        begin();
        Matrix3x2f at = to.pose();
        corner(at, x0, y0, color); corner(at, x0, y1, color); corner(at, x1, y1, color); corner(at, x1, y0, color);
        end(to);
    }
    private static void corner(Matrix3x2f at, double x, double y, int color) {
        quads.add(Float.floatToRawIntBits((float) (at.m00 * x + at.m10 * y + at.m20)));
        quads.add(Float.floatToRawIntBits((float) (at.m01 * x + at.m11 * y + at.m21)));
        quads.add(color);
    }
    /** Corners in screen places, x, y and color each. */
    record Sheet(int[] corners, ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {
        private static final Matrix3x2f AS_IT_IS = new Matrix3x2f();
        @Override public void buildVertices(VertexConsumer to) { for (int k = 0; k < corners.length; k += 3) to.addVertexWith2DPose(AS_IT_IS, Float.intBitsToFloat(corners[k]), Float.intBitsToFloat(corners[k + 1])).setColor(corners[k + 2]); }
        @Override public RenderPipeline pipeline() { return RenderPipelines.GUI; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
    }

    static void line(GuiGraphicsExtractor to, double x0, double y0, double x1, double y1, double wide, int color, float strength) {
        double length = Math.hypot(x1 - x0, y1 - y0);
        if (length < 0.1 || strength <= 0) return;
        begin();
        to.pose().pushMatrix();
        to.pose().translate((float) x0, (float) y0);
        to.pose().rotate((float) Math.atan2(y1 - y0, x1 - x0));
        // Drawn four times as large and shrunk, for widths of less than a pixel.
        to.pose().scale(0.25f, 0.25f);
        int l = (int) Math.round(length * 4), core = Math.max(1, (int) Math.round(wide * 2)), halo = core + (int) Math.round(wide * 5);
        rect(to, 0, -halo, l, halo, Math.round(38 * strength) << 24 | color);
        rect(to, 0, -(core + halo) / 2, l, (core + halo) / 2, Math.round(50 * strength) << 24 | color);
        rect(to, 0, -core, l, core, Math.round(235 * strength) << 24 | color);
        to.pose().popMatrix();
        end(to);
    }

    /** A line broken into dashes that run along it. */
    static void dashes(GuiGraphicsExtractor to, double x0, double y0, double x1, double y1, double wide, int color, float strength) {
        begin();
        line(to, x0, y0, x1, y1, wide * 0.6, color, strength * 0.45f);
        double length = Math.hypot(x1 - x0, y1 - y0), run = (System.currentTimeMillis() % 1400) / 1400.0 * 14;
        int most = 0;
        for (double d = run - 14; d < length && most++ < 300; d += 14) {
            double a = Math.max(0, d) / length, b = Math.min(length, d + 7) / length;
            if (b > a) line(to, x0 + (x1 - x0) * a, y0 + (y1 - y0) * a, x0 + (x1 - x0) * b, y0 + (y1 - y0) * b, wide, color, strength);
        }
        end(to);
    }

    /** A ring to pass by, or a diamond to stop at. */
    static void mark(GuiGraphicsExtractor to, double x, double y, double r, boolean last, float strength) {
        begin();
        int sides = last ? 4 : 10;
        for (int k = 0; k < sides; k++) {
            double a = 2 * Math.PI * k / sides, b = 2 * Math.PI * (k + 1) / sides;
            line(to, x + r * Math.sin(a), y - r * Math.cos(a), x + r * Math.sin(b), y - r * Math.cos(b), 0.9, LIGHT, strength);
        }
        if (last) line(to, x - 1, y, x + 1, y, 2, LIGHT, strength);
        end(to);
    }
}
