package dev.elysium.guide.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The year as a ring of pencil strokes, one for each solar term, midwinter at the top and summer at the foot, turning as a clock
 * does. Strokes are inked in for the time an animal is there, in the color of the season, and a dot stands beside today.
 */
final class Wheel {
    private static final int[] SEASONS = {0xff5d7a35, 0xffb07d1e, 0xff9c4a26, 0xff4a6478};      // spring to winter, as Almanac has them
    private static final int EMPTY = 0x50705638, TODAY = 0xff2e2620;

    /**
     * Draws a wheel about x, y. there: how much of the species is there in each term, from the start of spring on (Locals.year).
     * term: today's, or -1 for none. radius: to the outer end of the strokes; the dot lies two units beyond.
     */
    static void draw(GuiGraphicsExtractor g, double[] there, int term, int x, int y, int radius) {
        int hub = Math.round(radius * 0.38f), most = radius - hub;
        for (int i = 0; i < 24; i++) {
            int tall = there[i] <= 0 ? 2 : Math.max(3, (int) Math.round(most * Math.sqrt(there[i])));
            stroke(g, i, x, y, hub, tall, there[i] <= 0 ? EMPTY : SEASONS[i / 6]);
        }
        if (term < 0) return;
        double turn = angle(term);
        Pencil.dot(g, term, (int) Math.round(x + Math.sin(turn) * (radius + 2)) - 2, (int) Math.round(y - Math.cos(turn) * (radius + 2)) - 2, TODAY);
    }

    /** Clockwise from the top, which is the turn of the year at the end of December. Term 0 begins on 4 February. */
    private static double angle(int term) { return 2 * Math.PI * (35 + (term + 0.5) * 365 / 24) / 365; }

    private static void stroke(GuiGraphicsExtractor g, int i, int x, int y, int from, int tall, int colour) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate((float) (angle(i) - Math.PI / 2));
        Pencil.rule(g, i * 5, from, 0, tall, colour);
        g.pose().popMatrix();
    }

    private Wheel() {}
}
