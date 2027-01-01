package dev.elysium.routes.client;

import folk.sisby.antique_atlas.gui.BookmarkButton;
import folk.sisby.antique_atlas.gui.TextBookmarkButton;
import folk.sisby.antique_atlas.util.DrawUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * What surrounds a map. The atlas in the hand is a book; a war table is the table itself, planks with iron at its corners, and the sky table an instrument of
 * old copper and slate. Both are laid out of the textures of the blocks they are made of, one texel to a pixel of the book, so they fit any size of page and
 * any resource pack.
 */
public final class Frames {
    private static final Identifier PLANKS = block("dark_oak_planks"), POST = block("stripped_dark_oak_log"), IRON = block("iron_block"), COPPER = block("weathered_copper"), BARE = block("exposed_copper"), SLATE = block("polished_deepslate"), GEM = block("amethyst_block");
    private static final int EDGE = 0xFF17100B, WORN = 0xFF8C8780, VERDIGRIS = 0xFF12211F;
    /** How far a table reaches beyond the page of the book: to the sides, above and below. */
    private static final int SIDE = 6, TOP = 2, FOOT = 5;

    private Frames() { }

    private static Identifier block(String name) { return Identifier.withDefaultNamespace("textures/block/" + name + ".png"); }

    /** The open table's screen, if that is what is on. */
    private static RouteScreen open() { return Minecraft.getInstance().gui.screen() instanceof RouteScreen s ? s : null; }

    private static void tile(GuiGraphicsExtractor g, Identifier texture, int x0, int y0, int x1, int y1, int tint) {
        for (int y = y0; y < y1; y += 16) for (int x = x0; x < x1; x += 16) g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0, Math.min(16, x1 - x), Math.min(16, y1 - y), 16, 16, tint);
    }
    private static void outline(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color) {
        g.fill(x0, y0, x1, y0 + 1, color);
        g.fill(x0, y1 - 1, x1, y1, color);
        g.fill(x0, y0 + 1, x0 + 1, y1 - 1, color);
        g.fill(x1 - 1, y0 + 1, x1, y1 - 1, color);
    }
    /** A sheet of something, dark round the edge, with light along its top and shade along its foot. */
    private static void plate(GuiGraphicsExtractor g, Identifier texture, int x0, int y0, int x1, int y1, int tint, int edge) {
        tile(g, texture, x0, y0, x1, y1, tint);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0x38FFFFFF);
        g.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, 0x48000000);
        outline(g, x0, y0, x1, y1, edge);
    }
    private static void rivet(GuiGraphicsExtractor g, int x, int y, int light, int dark) {
        g.fill(x, y, x + 3, y + 3, dark);
        g.fill(x, y, x + 2, y + 2, light);
    }
    /** Shade that a raised rim throws inward. */
    private static void sunk(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int color, int deep) {
        for (int k = 0; k < deep; k++) outline(g, x0 + k, y0 + k, x1 - k, y1 - k, (0x90 * (deep - k) / deep) << 24 | color);
    }

    static void around(GuiGraphicsExtractor g, boolean sky, int x, int y, int w, int h, boolean lit) {
        int x0 = x - SIDE, y0 = y - TOP, x1 = x + w + SIDE, y1 = y + h + FOOT;
        if (sky) instrument(g, x0, y0, x1, y1, x + 17, y + 11, x + w - 17, y + h - 11, lit); else table(g, x0, y0, x1, y1, x + 14, y + 10, x + w - 14, y + h - 10);
    }

    private static void table(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int ax, int ay, int bx, int by) {
        sunk(g, ax, ay, bx, by, 0x1E1208, 4);
        tile(g, PLANKS, x0, y0, x1, ay, -1);
        tile(g, PLANKS, x0, by, x1, y1, -1);
        tile(g, POST, x0, ay, ax, by, 0xFFE0D0C4);
        tile(g, POST, bx, ay, x1, by, 0xFFE0D0C4);
        g.fill(x0, ay, ax, ay + 1, 0x60000000);
        g.fill(bx, ay, x1, ay + 1, 0x60000000);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0x30FFD9A0);
        g.fill(x0 + 1, y1 - 3, x1 - 1, y1 - 1, 0x50000000);
        outline(g, x0, y0, x1, y1, EDGE);
        outline(g, ax - 1, ay - 1, bx + 1, by + 1, EDGE);
        // An iron strap over every corner, nailed down, and one across the middle of the long sides.
        for (int k = 0; k < 4; k++) {
            boolean right = (k & 1) == 1, low = k > 1;
            int cx = right ? x1 : x0, cy = low ? y1 : y0, sx = right ? -1 : 1, sy = low ? -1 : 1, deep = low ? y1 - by - 1 : ay - y0 - 1;
            iron(g, Math.min(cx, cx + 34 * sx), Math.min(cy, cy + deep * sy), Math.max(cx, cx + 34 * sx), Math.max(cy, cy + deep * sy));
            iron(g, Math.min(cx, cx + 12 * sx), Math.min(cy, cy + 30 * sy), Math.max(cx, cx + 12 * sx), Math.max(cy, cy + 30 * sy));
            tile(g, IRON, Math.min(cx + sx, cx + 11 * sx), Math.min(cy + 2 * sy, cy + (deep - 1) * sy), Math.max(cx + sx, cx + 11 * sx), Math.max(cy + 2 * sy, cy + (deep - 1) * sy), WORN);
            for (int[] at : new int[][]{{5, 5}, {27, 5}, {5, 24}}) rivet(g, cx + at[0] * sx - 1, cy + at[1] * sy - 1, 0xFFC9C4BA, 0xFF2A2622);
            // Where hands have rubbed it and damp has got at it.
            g.fill(Math.min(cx + 14 * sx, cx + 18 * sx), cy + 3 * sy, Math.max(cx + 14 * sx, cx + 18 * sx), cy + 3 * sy + 1, 0x80703C1E);
            g.fill(cx + 8 * sx, Math.min(cy + 15 * sy, cy + 19 * sy), cx + 8 * sx + 1, Math.max(cy + 15 * sy, cy + 19 * sy), 0x80703C1E);
        }
        int mid = (x0 + x1) / 2;
        iron(g, mid - 9, y1 - (y1 - by) + 1, mid + 9, y1);
        rivet(g, mid - 1, (by + y1) / 2 - 1, 0xFFC9C4BA, 0xFF2A2622);
        // Tacks that hold the paper.
        for (int k = 0; k < 4; k++) { int tx = (k & 1) == 1 ? bx - 9 : ax + 6, ty = k > 1 ? by - 9 : ay + 6; g.fill(tx + 1, ty + 1, tx + 4, ty + 4, 0x60000000); rivet(g, tx, ty, 0xFFD9B65A, 0xFF6E4E1C); }
    }
    private static void iron(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) { plate(g, IRON, x0, y0, x1, y1, WORN, 0xFF1D1A18); }

    private static void instrument(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int ax, int ay, int bx, int by, boolean lit) {
        sunk(g, ax, ay, bx, by, Glow.DARK, 5);
        int lip = 5;
        // Sheets of copper, riveted together, round a lip of slate that holds the glass.
        tile(g, COPPER, x0, y0, x1, ay - lip, -1);
        tile(g, COPPER, x0, by + lip, x1, y1, -1);
        tile(g, COPPER, x0, ay - lip, ax - lip, by + lip, -1);
        tile(g, COPPER, bx + lip, ay - lip, x1, by + lip, -1);
        tile(g, SLATE, ax - lip, ay - lip, bx + lip, ay, 0xFFB8C4C4);
        tile(g, SLATE, ax - lip, by, bx + lip, by + lip, 0xFFB8C4C4);
        tile(g, SLATE, ax - lip, ay, ax, by, 0xFFB8C4C4);
        tile(g, SLATE, bx, ay, bx + lip, by, 0xFFB8C4C4);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0x50E8FFF4);
        g.fill(x0 + 1, y1 - 3, x1 - 1, y1 - 1, 0x58000000);
        outline(g, x0, y0, x1, y1, VERDIGRIS);
        outline(g, ax - lip, ay - lip, bx + lip, by + lip, VERDIGRIS);
        outline(g, ax - 1, ay - 1, bx + 1, by + 1, 0xFF0A1012);
        // A scale cut into the slate, every fifth mark longer.
        int mid = (ax + bx) / 2, half = (ay + by) / 2;
        for (int k = 0; mid + k < bx - 2; k += 8) for (int s = k == 0 ? 1 : -1; s <= 1; s += 2) { int l = k % 40 == 0 ? 3 : 1, c = k % 40 == 0 ? 0xC0BFEDE4 : 0x806FA8A2; g.fill(mid + k * s, ay - 1 - l, mid + k * s + 1, ay - 1, c); g.fill(mid + k * s, by + 1, mid + k * s + 1, by + 1 + l, c); }
        for (int k = 0; half + k < by - 2; k += 8) for (int s = k == 0 ? 1 : -1; s <= 1; s += 2) { int l = k % 40 == 0 ? 3 : 1, c = k % 40 == 0 ? 0xC0BFEDE4 : 0x806FA8A2; g.fill(ax - 1 - l, half + k * s, ax - 1, half + k * s + 1, c); g.fill(bx + 1, half + k * s, bx + 1 + l, half + k * s + 1, c); }
        // Seams between the sheets, at uneven lengths, as they were to hand.
        int at = x0 + 52;
        for (int k = 0; at < x1 - 40; at += 38 + (k++ * 23 + 11) % 31) { seam(g, at, by + lip + 1, at + 1, y1 - 1); }
        for (int k = 0; k < 4; k++) {
            boolean right = (k & 1) == 1, low = k > 1;
            int cx = right ? x1 - 17 : x0, cy = low ? y1 - 15 : y0;
            plate(g, BARE, cx, cy, cx + 17, cy + 15, 0xFFD8C8BC, 0xFF2A1A16);
            // A slotted screw, each stopped where it stopped.
            g.fill(cx + 5, cy + 4, cx + 12, cy + 11, 0xFF2A1A16);
            g.fill(cx + 6, cy + 5, cx + 11, cy + 10, 0xFF9A7C6C);
            if (k % 3 == 0) g.fill(cx + 6, cy + 7, cx + 11, cy + 8, 0xFF2A1A16); else for (int i = 0; i < 5; i++) g.fill(cx + 6 + i, cy + (k == 1 ? 5 + i : 9 - i), cx + 7 + i, cy + (k == 1 ? 6 + i : 10 - i), 0xFF2A1A16);
        }
        // A shard of amethyst at the foot, that lights while the ship is under way.
        int lx = (x0 + x1) / 2 - 5, ly = by + lip;
        g.fill(lx - 1, ly, lx + 11, y1, 0xFF12211F);
        tile(g, GEM, lx, ly + 1, lx + 10, y1 - 1, lit ? -1 : 0xFF57506A);
        if (lit) { int a = (int) (40 + 30 * Math.sin(System.currentTimeMillis() / 500.0)); g.fill(lx - 3, ly - 2, lx + 13, y1 + 2, a << 24 | 0xC79BFF); }
    }
    private static void seam(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
        g.fill(x0, y0, x1, y1, 0xB012211F);
        g.fill(x0 + 1, y0, x1 + 1, y1, 0x40E8FFF4);
        g.fill(x0 - 3, (y0 + y1) / 2, x0 - 2, (y0 + y1) / 2 + 1, 0xFF12211F);
        g.fill(x0 + 4, (y0 + y1) / 2, x0 + 5, (y0 + y1) / 2 + 1, 0xFF12211F);
    }

    /** One line of writing at the foot of the page: a strip of paper, or a small dark window. */
    static void say(GuiGraphicsExtractor g, Font font, boolean sky, Component words, int mid, int y, int most) {
        int wide = font.width(words);
        float scale = Math.min(1, most / (float) wide);
        g.pose().pushMatrix();
        g.pose().translate(mid, y + 4);
        g.pose().scale(scale, scale);
        int x0 = -wide / 2, x1 = x0 + wide;
        if (sky) {
            g.fill(x0 - 5, -8, x1 + 5, 8, VERDIGRIS);
            tile(g, COPPER, x0 - 4, -7, x1 + 4, 7, -1);
            g.fill(x0 - 3, -6, x1 + 3, 6, 0xFF0A1012);
            g.fill(x0 - 2, -5, x1 + 2, 5, 0xFF000000 | Glow.DARK);
        } else {
            g.fill(x0 - 4, -7, x1 + 4, 8, 0xFF7A4E26);
            g.fill(x0 - 3, -6, x1 + 3, 7, 0xF2EBD4A4);
        }
        g.text(font, words, x0, -4, sky ? 0xFF000000 | Glow.LIGHT : 0xFF4A2A18, false);
        g.pose().popMatrix();
    }

    // ---- the atlas's own buttons, while a table's screen is open

    /** In place of a bookmark's cloth: an iron tag on the war table, and a switch under glass on the sky table. True if it was drawn. */
    public static boolean button(GuiGraphicsExtractor g, Identifier cloth, int x, int y, int u, int v, int w, int h, int tint) {
        RouteScreen s = open();
        if (s == null) return false;
        boolean out = u == 0 && v == 0, ruler = cloth.equals(TextBookmarkButton.RULER_TEXTURE_RIGHT), right = ruler || cloth.equals(BookmarkButton.TEXTURE_RIGHT), left = cloth.equals(BookmarkButton.TEXTURE_LEFT), top = cloth.equals(BookmarkButton.TEXTURE_TOP);
        // It stands out a little further when it is on or under the mouse, as the bookmarks do.
        int x0 = x, y0 = y, x1 = x + w, y1 = y + h;
        if (!out) { if (right) x1 -= 2; else if (left) x0 += 2; else if (top) y0 += 2; else y1 -= 2; }
        int color = tint | 0xFF000000;
        if (s.sky()) {
            plate(g, COPPER, x0, y0, x1, y1, out ? 0xFFFFFFFF : 0xFFC4CCC8, VERDIGRIS);
            g.fill(x0 + 2, y0 + 2, x1 - 2, y1 - 2, 0xFF0A1012);
            g.fill(x0 + 3, y0 + 3, x1 - 3, y1 - 3, ruler ? 0xFF7FB8B0 : 0xFF000000 | (out ? 0x1F4A4A : Glow.DARK));
            if (out) outline(g, x0 + 2, y0 + 2, x1 - 2, y1 - 2, 0xFF000000 | Glow.DIM);
        } else {
            plate(g, IRON, x0, y0, x1, y1, out ? 0xFFB9B2A6 : WORN, 0xFF1D1A18);
            if (ruler) g.fill(x0 + 2, y0 + 3, x1 - 3, y1 - 3, 0xFFEBD4A4);
        }
        // A band of its color at the outer end.
        if (!ruler && right) g.fill(x1 - 3, y0 + 1, x1 - 1, y1 - 1, color);
        if (left) g.fill(x0 + 1, y0 + 1, x0 + 3, y1 - 1, color);
        if (top) g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 3, color);
        if (!right && !left && !top) g.fill(x0 + 1, y1 - 3, x1 - 1, y1 - 1, color);
        return true;
    }

    /** What is shown on it: behind the sky table's glass everything is a little colder. */
    public static int icon(int tint) { RouteScreen s = open(); return s != null && s.sky() ? 0xFFBFEDE4 & tint : tint; }

    public static void texture(GuiGraphicsExtractor g, Identifier texture, int x, int y, int u, int v, int w, int h, int tw, int th, int tint) { if (!button(g, texture, x, y, u, v, w, h, tint)) DrawUtil.texture(g, texture, x, y, u, v, w, h, tw, th, tint); }
}
