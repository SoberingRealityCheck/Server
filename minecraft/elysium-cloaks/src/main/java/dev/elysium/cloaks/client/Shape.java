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
    /** How far a helmet's mask or visor pushes a scarf down. */
    float loose;
    final List<Strip> strips = new ArrayList<>();
    final List<Panel> panels = new ArrayList<>();
    /** Every hinge of every strip, one after another; the first of each strip is held. */
    int points;
    private final float grow;

    Shape(Cut cut, boolean armored, boolean hoodUp, HoodFit fit) {
        this.cut = cut;
        grow = armored ? ARMOR : 0;
        switch (cut) {
            case CAPE -> cape(fit);
            case CLOAK -> cloak(hoodUp, fit);
            case SERAPE -> serape(fit);
        }
    }

    // --- the three pieces ---

    /** A torn length of cloth thrown over one shoulder, long on that side and climbing away on the other, under a wound scarf. */
    private void cape(HoodFit fit) {
        float back = back(), slant = 0.9F, long_ = 15.5F;
        row(new float[]{5.9F, 0, -4.4F}, new int[]{7, 6, 4}, back, 1, long_, slant);
        yoke(side, 9.3F + grow, back, fit);
        beside(side, 7, 10);
        if (fit == HoodFit.BARE) row(new float[]{6.9F}, new int[]{5}, front(), -1, 2, 0.8F);
        else hang(fit.side() + 0.2F, 9.7F, shoulder(7), 2, 0.8F);
        scarf(4.5F, fit);
    }

    /**
     * One cloth from the hood down: over one shoulder, slanting across the chest to the belt, and long behind. The other
     * shoulder and arm are free.
     */
    private void cloak(boolean hoodUp, HoodFit fit) {
        float edge = back(), g = grow * 0.7F;
        row(new float[]{6.1F, 0, -4.6F}, new int[]{7, 7, 4}, edge, 1, 15.8F, 0.7F);
        beside(side, 11, 15);
        // the front hangs from below the chin, and the shoulder begins beside the hood, so that the face can turn freely
        float neck = neck(fit), beside = fit.side() + 0.2F;
        hang(beside, 9.7F, shoulder(7), 10, 1.1F);
        hang(-3.5F, beside, neck, 10, 1.1F);
        hang(-5.4F, -2.4F, neck, 10, 1.1F);
        slope(side, beside, 9.3F + grow, edge);
        gathered(fit, hoodUp);
        if (hoodUp) {
            hood(fit);
            box(side * 0.4F, -0.8F - g, 3.6F + grow * 0.6F, 9, 3, 3, -0.4F, 0, side * 0.08F, Panel.Kind.ROLL);
        } else {
            // the hood in a heap behind the neck, clear of whatever hangs from the helmet
            float z = Math.max(4.8F + grow, fit.behind() + 1.5F);
            box(side * 0.3F, 0.6F - g, z, 10, 3, 3, -0.3F, 0, side * 0.1F, Panel.Kind.ROLL);
            box(side * 0.4F, 3 - g, z, 8.6F, 3, 2, -0.2F, 0, side * -0.14F, Panel.Kind.ROLL);
        }
    }

    /** Where the cloth in front begins under a helmet: below it. */
    private static float neck(HoodFit fit) { return Math.max(1.5F, fit.chin() + 0.3F); }

    /**
     * How far down the cloth in front is tucked away under the chin of a head bent forward and turned so far against the body:
     * the helmet's corners reach furthest.
     */
    float tucked(HoodFit fit, float bent, float turned) {
        if (bent <= 0) return 0;
        float reach = fit.out() * (float) Math.cos(turned) + 4.5F * (float) Math.abs(Math.sin(turned));
        return Math.max(0, (fit.chin() + 0.4F) * (float) Math.cos(bent) + reach * (float) Math.sin(bent) - neck(fit));
    }

    /** How far forward the band under the chin slides over the chest, rather than into it, when the head bends. */
    float slid(HoodFit fit, float bent) {
        if (bent <= 0) return 0;
        float s = (float) Math.sin(bent), in = front() + 0.7F - fit.ahead() * (float) Math.cos(bent) + (fit.chin() + 2.3F) * s;
        return Math.clamp(in, 0, 6 * s);
    }

    /** A strip in front between two distances from the middle, towards the low side, from any height; its hem is where a row's would be. */
    private void hang(float x0, float x1, float y, float middle, float slant) {
        int wide = Math.round(x1 - x0);
        float x = side * (x0 + x1) / 2, w = wide / 2F, up = y - shoulder(2);
        add(new Vector3f(x, y, -front()), new Vector3f(1, 0, 0), new Vector3f(0, 0, -1), wide,
                Math.max(2, middle + slant * side * (x - w) - up), Math.max(2, middle + slant * side * (x + w) - up), Math.round(x - w) + 40);
    }

    /** A blanket worn turned: low on one side, before and behind, and slipped off the other shoulder. */
    private void serape(HoodFit fit) {
        float edge = back();
        if (fit == HoodFit.BARE) {
            row(new float[]{6.2F, 0, -5}, new int[]{7, 7, 5}, front(), -1, 12, 0.6F);
        } else {
            float neck = neck(fit), beside = fit.side() + 0.2F;
            hang(beside, 9.7F, shoulder(7), 12, 0.6F);
            hang(-3.5F, beside, neck, 12, 0.6F);
            hang(-7.5F, -2.4F, neck, 12, 0.6F);
        }
        row(new float[]{6.2F, 0, -5}, new int[]{7, 7, 5}, edge, 1, 13, 0.45F);
        yoke(side, 9.3F + grow, edge, fit);
        yoke(-side, 7.2F, edge, fit);
        beside(side, 13, 13);
        scarf(4.5F, fit);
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
    private void yoke(int s, float reach, float edge, HoodFit fit) {
        if (fit == HoodFit.BARE) {
            slope(s, 2, reach, edge);
            return;
        }
        // beside a helmet's front only its outer part, and the rest behind the ear
        float beside = fit.side() + 0.2F, up = shoulder(2), low = shoulder(beside);
        slope(s, beside, reach, edge);
        panel(new Vector3f(s * 2, up, 1), new Vector3f(0, 0, edge - 1), new Vector3f(s * (beside - 2), low - up, 0), new Vector3f(0, -1, 0), Panel.Kind.YOKE, false);
    }

    private void slope(int s, float from, float reach, float edge) {
        float up = shoulder(from), low = shoulder(reach);
        panel(new Vector3f(s * from, up, -front()), new Vector3f(0, 0, front() + edge), new Vector3f(s * (reach - from), low - up, 0), new Vector3f(0, -1, 0), Panel.Kind.YOKE, false);
    }

    /** Cloth wound twice round the neck, each turn tilted its own way, and the corner of it hanging in front. */
    private void scarf(float corner, HoodFit fit) {
        float g = grow * 0.8F, tilt = 0.11F;
        int first = panels.size();
        if (fit != HoodFit.BARE) {
            // pushed down by a helmet, so that a mask or a visor stays in full view
            g += 0.4F;
            loose = fit.chin() + 2.2F + g;
        }
        float close = loose > 0 ? 1 : 0;
        box(0, 0.3F - g, 0.1F, 11 + 2 * g, 3, 9 + 2 * g, 0.1F, 0, side * tilt, Panel.Kind.ROLL);
        box(side * 0.2F, close - 1.1F - g, 0.2F, 10 + 2 * g, 2, 9 + g, 0.05F, 0, -side * tilt * 0.8F, Panel.Kind.ROLL);
        // a square turned on its corner
        float lean = 0.7854F + side * 0.12F, l = Math.round(corner * (loose > 0 ? 1.14F : 1.42F)); // smaller when low, or it reaches the belt
        Matrix3f m = new Matrix3f().rotateX(0.1F).rotateZ(lean);
        Vector3f a = m.transform(new Vector3f(l, 0, 0)), b = m.transform(new Vector3f(0, l, 0));
        panel(new Vector3f(side * 1.4F, close - 1.6F - g, -4.9F - (front() - 3.3F)), a, b, new Vector3f(0, 0, -1), Panel.Kind.PLAIN, false);
        for (Panel p : panels.subList(first, panels.size())) {
            p.corner.y += loose;
            p.slides = loose > 0;
        }
    }

    /**
     * The hood's lower edge, gathered round the neck, raised or not: in front it lies under the chin, and it turns with the head.
     */
    private void gathered(HoodFit fit, boolean hoodUp) {
        float half = fit.side(), deep = hoodUp ? fit.ahead() + fit.behind() - 2 : fit.ahead();
        int first = panels.size();
        headBox(side * 0.2F, fit.chin() + 2.3F, 0.6F - fit.ahead(), 2 * half + 0.6F, 2.6F, 1.8F, -0.1F, 0, side * 0.11F);
        for (Panel p : panels.subList(first, panels.size())) p.slides = true;
        for (int s = -1; s <= 1; s += 2) headBox(s * (half + 0.55F), 1.4F, hoodUp ? 0 : -deep / 2, 1.5F, 2.6F, deep, 0, 0, 0);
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
