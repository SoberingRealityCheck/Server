package dev.elysium.cloaks.client;

import dev.elysium.cloaks.Cut;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * How a piece is cut, in the way the game builds its own creatures: flat panels and boxes, tilted and overlapped, never bent.
 * What hangs is strips, each a few panels hinged end to end; the rest is stiff. Lengths are model pixels in the torso's frame
 * (see Body), and in the head's for a raised hood. There is one cut of each piece.
 */
final class Shape {
    /** Room left for armour: ours is made to stay within it, so none of it has to hide. */
    static final float ARMOR = 1.2F;

    /** A strip: where it hangs from, the way across it, the way out of the body, and its panels' length. */
    static final class Strip {
        final Vector3f top, across, out;
        final int width, panels, length, first, column;
        /** How many dots of it are cloth at its two edges: hems run on slanting from one strip to the next. */
        final float from, to;

        private Strip(Vector3f top, Vector3f across, Vector3f out, int width, float from, float to, int first, int column) {
            float length = Math.max(from, to);
            this.from = from;
            this.to = to;
            this.top = top;
            this.across = across;
            this.out = out;
            this.width = width;
            panels = Math.max(1, Math.round(length / 5.5F));
            this.length = Math.round(length / (float) panels);
            this.first = first;
            this.column = column;
        }

        int dots() { return panels * length; }
    }

    final Cut cut;
    /** The side a piece hangs lower on: the left (-1 would be the right), so that the right arm is free. */
    static final int side = 1;
    final List<Strip> strips = new ArrayList<>();
    final List<Panel> panels = new ArrayList<>();
    /** Every hinge of every strip, one after another; the first of each strip is held. */
    int points;
    private final float grow;

    Shape(Cut cut, boolean armored, boolean hoodUp, HoodFit fit) {
        this.cut = cut;
        grow = armored ? ARMOR : 0;
        switch (cut) {
            case CAPE -> cape();
            case CLOAK -> cloak(hoodUp, fit);
            case SERAPE -> serape();
        }
    }

    // --- the three pieces ---

    /** A torn length of cloth thrown over one shoulder, long on that side and climbing away on the other, under a wound scarf. */
    private void cape() {
        float back = back(), slant = 0.9F, long_ = 15.5F;
        row(new float[]{5.9F, 0, -4.4F}, new int[]{7, 6, 4}, back, 1, long_, slant);
        yoke(side, 9.3F + grow, back);
        beside(side, 7, 10);
        row(new float[]{6.9F}, new int[]{5}, front(), -1, 2, 0.8F);
        scarf(4.5F);
    }

    /**
     * One cloth from the hood down: over one shoulder, slanting across the chest to the belt, and long behind. The other
     * shoulder and arm are free.
     */
    private void cloak(boolean hoodUp, HoodFit fit) {
        float edge = back(), g = grow * 0.7F;
        row(new float[]{6.1F, 0, -4.6F}, new int[]{7, 7, 4}, edge, 1, 15.8F, 0.7F);
        row(new float[]{6.2F, 0, -3.9F}, new int[]{7, 7, 3}, front(), -1, 8.5F, 0.9F);
        yoke(side, 9.3F + grow, edge);
        beside(side, 11, 15);
        // the free shoulder: only the edge of the cloth, lying close to the neck
        yoke(-side, 5.6F, edge);
        // folds round the neck, tilted towards the covered shoulder, that join the hood to the rest
        box(side * 0.6F, 0.2F - g, 0.2F, 11 + grow, 3, 9 + 2 * grow, 0.12F, 0, side * 0.16F, Panel.Kind.ROLL);
        if (hoodUp) {
            hood(fit);
            box(side * 0.4F, -0.8F - g, 3.6F + grow * 0.6F, 9, 3, 3, -0.4F, 0, side * 0.08F, Panel.Kind.ROLL);
        } else {
            box(side * 0.3F, -1.3F - g, 0.4F, 10, 2, 9 + grow, 0.05F, 0, -side * 0.08F, Panel.Kind.ROLL);
            box(side * 0.5F, 0.8F - g, 5 + grow, 9, 3, 3, -0.45F, 0, side * 0.1F, Panel.Kind.ROLL);
            box(side, 3 - g, 5 + grow, 6, 3, 2, -0.2F, 0, side * -0.14F, Panel.Kind.ROLL);
        }
    }

    /** A blanket worn turned: low on one side, before and behind, and slipped off the other shoulder. */
    private void serape() {
        float edge = back();
        row(new float[]{6.2F, 0, -5}, new int[]{7, 7, 5}, front(), -1, 12, 0.6F);
        row(new float[]{6.2F, 0, -5}, new int[]{7, 7, 5}, edge, 1, 13, 0.45F);
        yoke(side, 9.3F + grow, edge);
        yoke(-side, 7.2F, edge);
        beside(side, 13, 13);
        scarf(4.5F);
    }

    // --- parts ---

    /** How the cloth falls from the neck to the edge of the shoulder, clear of a swinging arm. */
    private static final float SLOPE = 0.11F;

    private float shoulder(float x) { return -1.9F + SLOPE * x - grow * 0.7F; }

    /** Armour is deepest at the chest, so there is more room there. */
    private float front() { return grow > 0 ? 4.8F : 3.3F; }

    /** Behind, a collar or a short mantle may stand out a little. */
    private float back() { return grow > 0 ? 5.1F : 3.3F; }

    /** Strips side by side, given towards the low side. Their hem is one line: so long at the middle, and so much longer each pixel. */
    private void row(float[] at, int[] wide, float z, int out, float middle, float slant) {
        for (int i = 0; i < at.length; i++) {
            float x = side * at[i], w = wide[i] / 2F;
            float from = Math.max(2, middle + slant * side * (x - w)), to = Math.max(2, middle + slant * side * (x + w));
// the top edge lies along the slope of the shoulder
            float lean = Math.abs(x) < 2 ? 0 : (float) Math.atan(SLOPE) * Math.signum(x);
            add(new Vector3f(x, shoulder(Math.abs(x) < 2 ? 2 : Math.abs(x)), z * out), new Vector3f((float) Math.cos(lean), (float) Math.sin(lean), 0),
                    new Vector3f(0, 0, out), wide[i], from, to, Math.round(x - w) + (out < 0 ? 40 : 60));
        }
    }

    /** Down the outside of one arm. */
    private void beside(int s, float ahead, float behind) {
        add(new Vector3f(s * (9.3F + grow), shoulder(9.3F + grow), grow > 0 ? -0.4F : 0), new Vector3f(0, 0, 1), new Vector3f(s, 0, 0), Math.round(7 + 2 * grow + (grow > 0 ? 1 : 0)), ahead, behind, 20 * s + 100);
    }

    private void add(Vector3f top, Vector3f across, Vector3f out, int width, float from, float to, int column) {
        Strip s = new Strip(top, across, out, width, from, to, points, column);
        strips.add(s);
        points += s.panels + 1;
    }

    /** One slope from the neck to the edge of a shoulder. */
    private void yoke(int s, float reach, float edge) {
        float up = shoulder(2), low = shoulder(reach);
        panel(new Vector3f(s * 2, up, -front()), new Vector3f(0, 0, front() + edge), new Vector3f(s * (reach - 2), low - up, 0), new Vector3f(0, -1, 0), Panel.Kind.YOKE, false);
    }

    /** Cloth wound twice round the neck, each turn tilted its own way, and the corner of it hanging in front. */
    private void scarf(float corner) {
        float g = grow * 0.8F, tilt = 0.11F;
        box(0, 0.3F - g, 0.1F, 11 + 2 * g, 3, 9 + 2 * g, 0.1F, 0, side * tilt, Panel.Kind.ROLL);
        box(side * 0.2F, -1.1F - g, 0.2F, 10 + 2 * g, 2, 9 + g, 0.05F, 0, -side * tilt * 0.8F, Panel.Kind.ROLL);
        // a square turned on its corner
        float lean = 0.7854F + side * 0.12F, l = corner * 1.42F;
        Matrix3f m = new Matrix3f().rotateX(0.1F).rotateZ(lean);
        Vector3f a = m.transform(new Vector3f(l, 0, 0)), b = m.transform(new Vector3f(0, l, 0));
        panel(new Vector3f(side * 1.4F, -1.6F - g, -4.9F - (front() - 3.3F)), a, b, new Vector3f(0, 0, -1), Panel.Kind.PLAIN, false);
    }

    /** Box-shaped like the head and close to it, or to the helmet on it, whose crest or ears lift the middle of the roof. */
    private void hood(HoodFit fit) {
        float half = fit.side(), front = -fit.ahead(), deep = fit.ahead() + fit.behind(), foot = 0.4F, eave = -fit.eave(), top = -fit.top(), ridge = fit.ridge(), fall = fit.fall();
        Vector3f back = new Vector3f(0, fall, deep);
        for (int s = -1; s <= 1; s += 2) {
            panel(new Vector3f(s * half, eave, front), back, new Vector3f(0, foot - eave, 0), new Vector3f(s, 0, 0), Panel.Kind.HOOD_SIDE, true);
            if (fit.slanted()) panel(new Vector3f(s * ridge, top, front), back, new Vector3f(s * (half - ridge), eave - top, 0), new Vector3f(s, -1, 0), Panel.Kind.HOOD_SLANT, true);
        }
        panel(new Vector3f(-ridge, top, front), new Vector3f(2 * ridge, 0, 0), back, new Vector3f(0, -1, 0), Panel.Kind.HOOD_ROOF, true);
        float h = foot - top;
        across(fit, top + fall, fit.behind(), 1, h - fall - foot + fit.nape(), Panel.Kind.HOOD_BACK);
        // the opening: a stepped arch, with a darker one a little way in
        across(fit, top, front, -1, h, Panel.Kind.ARCH);
        across(fit, top + fall * 0.9F / deep + 0.1F, front + 0.9F, -1, h, Panel.Kind.RIM);
        // folds: one lying back over the crown, one slumped behind
        float lies = (float) Math.atan2(-fall, deep);
        headBox(side * 0.4F * ridge / half, top + fall * 0.6F, fit.behind() * 0.3F, 2 * ridge - (fit.slanted() ? 0.5F : 2), 1, fit.behind() + 2, lies - 0.05F, 0, side * 0.05F);
        h -= fall;
        headBox(side * 0.3F, top + fall + h * 0.5F, fit.behind() + 0.1F, 2 * half - 2, h * 0.45F, 2, 0.17F, 0, side * 0.05F);
    }

    /** A wall right across the hood, its upper corners cut along the slant of the roof. */
    private void across(HoodFit fit, float top, float z, int out, float h, Panel.Kind kind) {
        Panel p = new Panel(new Vector3f(-fit.side(), top, z), new Vector3f(2 * fit.side(), 0, 0), new Vector3f(0, h, 0), new Vector3f(0, 0, out), kind, true);
        if (fit.slanted()) p.gable(fit.side() - fit.ridge(), fit.top() - fit.eave());
        panels.add(p);
    }

    private void panel(Vector3f corner, Vector3f across, Vector3f down, Vector3f out, Panel.Kind kind, boolean onHead) {
        panels.add(new Panel(corner, across, down, out, kind, onHead));
    }

    private void headBox(float x, float y, float z, float sx, float sy, float sz, float rx, float ry, float rz) {
        int first = panels.size();
        box(x, y, z, sx, sy, sz, rx, ry, rz, Panel.Kind.ROLL);
        for (int i = first; i < panels.size(); i++) {
            Panel p = panels.get(i);
            panels.set(i, new Panel(p.corner, p.across, p.down, p.normal, p.kind, true));
        }
    }

    /** A box by its middle, its size and its tilt. */
    private void box(float x, float y, float z, float sx, float sy, float sz, float rx, float ry, float rz, Panel.Kind kind) {
        Matrix3f m = new Matrix3f().rotateZ(rz).rotateY(ry).rotateX(rx);
        Vector3f mid = new Vector3f(x, y, z), X = m.transform(new Vector3f(sx, 0, 0)), Y = m.transform(new Vector3f(0, sy, 0)), Z = m.transform(new Vector3f(0, 0, sz));
        Vector3f least = new Vector3f(mid).sub(new Vector3f(X).add(Y).add(Z).mul(0.5F));
        face(least, X, Y, new Vector3f(Z).negate(), kind);
        face(new Vector3f(least).add(Z), X, Y, Z, kind);
        face(least, Z, Y, new Vector3f(X).negate(), kind);
        face(new Vector3f(least).add(X), Z, Y, X, kind);
        face(least, X, Z, new Vector3f(Y).negate(), Panel.Kind.YOKE);
        face(new Vector3f(least).add(Y), X, Z, Y, Panel.Kind.HIDDEN);
    }

    private void face(Vector3f corner, Vector3f across, Vector3f down, Vector3f out, Panel.Kind kind) {
        panels.add(new Panel(new Vector3f(corner), new Vector3f(across), new Vector3f(down), out, kind, false));
    }
}
