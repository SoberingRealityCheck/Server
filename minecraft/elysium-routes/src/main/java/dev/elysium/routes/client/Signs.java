package dev.elysium.routes.client;

import dev.elysium.routes.March;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** How a craft is doing, as a small sign by its mark on the map: in red charcoal on the war table, in light on the sky table. Nothing is written out; who wonders what one means can look at the craft. */
public final class Signs {
    private static final String[]
            PAUSE = {"##.##", "##.##", "##.##", "##.##", "##.##", "##.##"},
            DOWN = {"..#..", "..#..", "#.#.#", ".###.", "..#..", ".....", "#####"},
            OFF = {"..#..", ".###.", "#.#.#", "..#..", ".....", ".....", "#####"},
            UP = {"..#..", ".###.", "#.#.#", "..#..", "..#.."},
            WAVES = {"...#...", ".#.#.#.", "..###..", "...#...", ".......", ".#...#.", "#.#.#.#", "...#..."},
            ROUND = {"..###.#", ".#...##", "#...###", "#......", "#.....#", ".#...#.", "..###.."},
            TICK = {"......#", ".....#.", "#...#..", ".#.#...", "..#...."},
            STOP = {"##", "##", "##", "##", "..", "##"},
            LOST = {".###.", "#...#", "....#", "..##.", "..#..", ".....", "..#.."},
            LEFT = {"#......", ".#.....", "..#....", "..##...", ".#####.", ".#####."},
            RIGHT = {"......#", ".....#.", "....#..", "...##..", ".#####.", ".#####."},
            DEAD = {"#...#.#", ".#...#.", "..#.#.#", "..##...", ".#####.", ".#####."},
            SHUT = {"#.....#", ".#...#.", "..###..", ".#.#.#."};
    private static final Identifier SADDLE = Identifier.withDefaultNamespace("textures/item/saddle.png");

    private Signs() { }

    /** Centred on x, standing on y. */
    public static void of(GuiGraphicsExtractor g, March.State state, boolean sky, int x, int y) {
        boolean beat = System.currentTimeMillis() % 1000 < 600;
        switch (state) {
            case HALTED -> draw(g, PAUSE, sky, x, y);
            case BLOCKED -> { if (beat) draw(g, STOP, sky, x, y); }
            case ARRIVED -> draw(g, TICK, sky, x, y);
            case PARKED, LANDED -> draw(g, DOWN, sky, x, y);
            case LANDING -> { if (beat) draw(g, DOWN, sky, x, y); }
            case LIFTED -> draw(g, OFF, sky, x, y);
            case CLIMBING -> { if (beat) draw(g, UP, sky, x, y); }
            case NO_GROUND -> draw(g, WAVES, sky, x, y);
            case DRIFTING -> draw(g, ROUND, sky, x, y);
            case LOST -> draw(g, LOST, sky, x, y);
            case WAITING -> draw(g, SHUT, sky, x, y);
            case SEARCHING -> { int n = (int) (System.currentTimeMillis() / 350 % 4); draw(g, new String[]{"#.#.#".substring(0, Math.max(1, 2 * n - 1)) + ".....".substring(Math.max(1, 2 * n - 1))}, sky, x, y - 2); }
            case PILOTED -> thing(g, SADDLE, x, y);
            // A lever that is being tried goes from side to side.
            case LEARNING -> draw(g, beat ? LEFT : RIGHT, sky, x, y);
            case NO_HELM -> draw(g, DEAD, sky, x, y);
            case WALKING -> { }
        }
    }
    static void landing(GuiGraphicsExtractor g, int x, int y) { draw(g, DOWN, true, x, y); }

    private static void thing(GuiGraphicsExtractor g, Identifier texture, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x - 6, y - 12);
        g.pose().scale(0.75f, 0.75f);
        g.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0, 0, 16, 16, 16, 16, -1);
        g.pose().popMatrix();
    }
    /** With a rim of the page's own color, so that it reads on any land. */
    private static void draw(GuiGraphicsExtractor g, String[] rows, boolean sky, int x, int y) {
        int x0 = x - rows[0].length() / 2, y0 = y - rows.length, rim = sky ? 0xC0000000 | Glow.DARK : 0xC0EBD4A4, ink = 0xFF000000 | (sky ? Glow.LIGHT : Charcoal.RED);
        Glow.begin();
        for (int j = -1; j <= rows.length; j++) for (int i = -1; i <= rows[0].length(); i++) {
            boolean on = on(rows, i, j), near = false;
            for (int k = 0; k < 9; k++) near |= on(rows, i + k % 3 - 1, j + k / 3 - 1);
            if (near) Glow.rect(g, x0 + i, y0 + j, x0 + i + 1, y0 + j + 1, on ? ink : rim);
        }
        Glow.end(g);
    }
    private static boolean on(String[] rows, int i, int j) { return j >= 0 && j < rows.length && i >= 0 && i < rows[j].length() && rows[j].charAt(i) == '#'; }
}
