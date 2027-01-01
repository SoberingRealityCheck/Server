import dev.elysium.pottery.clay.*;
import dev.elysium.pottery.clay.Shape;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/** Pots thrown by the real rules with different hands, without the game: Hands OUT.png. Rows are potters, columns what they set out to make. */
public class Hands {
    /** A hand: how fast it goes, how much it trembles, and how long it takes over centering. */
    record Hand(String name, double pace, double shake, double center, long seed) {}
    static final float DT = 1 / 60f, SPIN = 1.5f;
    final Throwing t; final Random random; final Hand h; double time, x, y, ox, oy; final List<Form.Handle> handles = new ArrayList<>();
    Hands(Hand h, int balls) { this.h = h; random = new Random(h.seed + balls); t = Throwing.lump(balls, h.seed * 7 + balls); }
    float turn() { return (float) (time * -SPIN % 1); }
    void at(double nx, double ny) { ox = x; oy = y; x = nx; y = ny; time += DT; }
    double tremble() { return h.shake * (Math.sin(time * 9 + h.seed) + Math.sin(time * 14.3 + 2)) * .5; }

    void center() { at(t.radius(.5f), t.height() / 2); for (int i = 0; i < h.center / DT; i++) { at(t.radius(.5f) + tremble() * .3, t.height() / 2); press(.5f, (float) x); } }
    void press(float share, float to) { t.press(share, to, turn(), (float) ((y - oy) / DT), (float) ((x - ox) / DT), SPIN, false, DT); }
    void open(double hole) { double top = t.height(); for (int i = 0, n = (int) (.9 / h.pace / DT); i < n; i++) { at(0, 0); t.open((float) (top - (top - 1) * i / n), (float) (hole * Math.max(0, i * 2. / n - 1)), SPIN, DT); } }
    void pull(int times, double in) {
        for (int p = 0; p < times; p++) { at(t.radius(.05f), .5); at(x, y);
            double share = .05; while (share < 1) { share += DT * 1.1 * h.pace * (1 + .3 * tremble()); double s = Math.min(1, share); at(t.radius((float) s) * (1 - in * s) + tremble() * .5, s * t.height()); press((float) s, (float) x); }
            t.release(1, turn(), (float) (h.shake * 30 * (random.nextDouble() - .3)), SPIN); }
    }
    void shape(double share, double to, double secs) { double from = t.radius((float) share); at(from, share * t.height()); at(from, share * t.height());
        for (int i = 0, n = (int) (secs / h.pace / DT); i < n; i++) { double f = Math.min(1, i / (n * .8)); at(from + (to - from) * f * f * (3 - 2 * f) + tremble() * .6, share * t.height() + tremble() * .5); press((float) share, (float) x); } }
    void stopped(double share, double turn, double by, boolean both) { float from = t.radius((float) share, (float) turn); at(from, 0); for (int i = 0; i < 40; i++) { at(from + by * Math.min(1, i / 25.), 0); t.press((float) share, (float) x, (float) turn, 0, (float) ((x - ox) / DT), 0, both, DT); } }
    void trim() { float r = t.radius(.05f); for (int i = 0; i < 50; i++) { time += DT; t.trim(.06f, r - 1.1f, turn(), SPIN, DT); } }
    void handle(double turn, double high, double low, double belly, int strokes) {
        Form f = t.form(List.of()); Strap s = new Strap(12, 15);
        for (int k = 0; k < strokes; k++) { double y = 15, v = 16 * h.pace * (.8 + .4 * random.nextDouble()); while (y > 15 - s.length() - 1) { s.stroke((float) y, (float) (y - v * DT), (float) (tremble() * 2), DT); y -= v * DT; } }
        float tx = f.radius((float) (high * f.height()), (float) turn), ty = (float) (high * f.height());
        for (int i = 0; i < 80; i++) s.settle(0, tx, ty, f, (float) turn, DT);
        s.join(false, f, (float) turn);
        float bx = f.radius((float) (low * f.height()), (float) turn), by = (float) (low * f.height());
        for (int i = 0; i < 100; i++) s.settle(Strap.N - 1, bx + 3 * Math.max(0, 1 - i / 60f), by, f, (float) turn, DT);
        s.join(true, f, (float) turn);
        int mid = s.near(99, (float) (ty * .75 + by * .25), 999);
        for (int i = 1; i < Strap.N - 1; i++) if (Math.abs(s.y[i] - ty * .7 - by * .3) < Math.abs(s.y[mid] - ty * .7 - by * .3)) mid = i;
        for (int i = 0; i < 60; i++) s.settle(mid, (float) (tx + belly), (float) (ty * .75 + by * .25 + tremble()), f, (float) turn, DT);
        for (int i = 0; i < 30; i++) s.settle(-1, 0, 0, f, (float) turn, DT);
        handles.add(s.handle((float) turn));
    }

    /** A handle for a pot that is only there to be looked at. */
    static Form strap(Form f, float turn, Random random) {
        Strap s = new Strap(12, 15); int n = 4 + random.nextInt(3);
        for (int k = 0; k < n; k++) for (float y = 15; y > 15 - s.length() - 1; y -= .3f) s.stroke(y, y - .3f, 0, DT);
        float high = (.8f + .12f * random.nextFloat()) * f.height(), low = (.2f + .2f * random.nextFloat()) * f.height(), a = f.radius(high, turn), b = f.radius(low, turn);
        for (int i = 0; i < 80; i++) s.settle(0, a, high, f, turn, DT); s.join(false, f, turn);
        for (int i = 0; i < 100; i++) s.settle(Strap.N - 1, b + 3 * Math.max(0, 1 - i / 60f), low, f, turn, DT); s.join(true, f, turn);
        for (int i = 0; i < 60; i++) s.settle(5, a + 2.4f + 1.4f * random.nextFloat() * .5f, high * .75f + low * .25f, f, turn, DT);
        List<Form.Handle> all = new ArrayList<>(f.handles()); all.add(s.handle(turn)); return f.with(all);
    }

    static Form make(Hand h, int what) {
        Hands a = new Hands(h, new int[]{2, 2, 2, 4, 3, 4}[what]);
        a.center();
        switch (what) {
            case 0 -> { a.open(2.2); a.pull(3, .02); a.shape(.5, 3.7, .8); a.handle(.95, .82, .22, 3.2, 5); }
            case 1 -> { a.open(2.6); a.pull(2, -.05); a.shape(1, 5.6, .9); a.shape(.5, 4.4, .7); a.trim(); }
            case 2 -> { a.open(2); a.pull(3, .05); a.shape(.15, 4.2, .6); a.shape(.95, 2.7, .6); a.handle(.95, .9, .3, 2.6, 6); }
            case 3 -> { a.open(2); a.pull(4, .08); a.shape(.42, 5, .9); a.shape(.85, 2.2, .9); a.shape(1, 3.3, .5); }
            case 4 -> { a.open(2); a.pull(4, .05); a.shape(.35, 4.5, .8); a.shape(.8, 3, .6); a.shape(1, 3.5, .4); a.stopped(1, .62, 1.9, false); a.handle(.95, .88, .3, 3.6, 6); }
            default -> { a.open(3.4); a.pull(2, -.05); a.shape(1, 6.4, .9); a.shape(.5, 5.4, .5); a.stopped(.9, .2, -1.6, true); }
        }
        return a.t.form(a.handles);
    }

    public static void main(String[] v) throws Exception {
        Hand[] hands = {new Hand("still hands", .7, .05, 2.2, 3), new Hand("quick hands", 1.9, .15, 1, 8), new Hand("nervous hands", 1, .6, 1.2, 21), new Hand("in a hurry, never centered", 2.4, .4, .15, 34)};
        String[] what = {"mug", "bowl", "low mug", "vase", "jug with a spout", "squeezed oval"}; String[] g = {"celadon", "cream", "honey", "hare", "white", "cobalt"};
        int cw = 250, ch = 290; boolean glazed = v.length > 1; BufferedImage out = new BufferedImage(what.length * cw, hands.length * ch, BufferedImage.TYPE_INT_RGB); Graphics2D p = out.createGraphics(); p.setColor(new Color(0x8C857A)); p.fillRect(0, 0, out.getWidth(), out.getHeight()); p.setFont(new Font("SansSerif", Font.PLAIN, 13));
        for (int j = 0; j < hands.length; j++) for (int i = 0; i < what.length; i++) {
            Form f = make(hands[j], i); Pot pot = new Pot(f, Clay.values()[(i + j) % Clay.values().length], 50 + i + 9 * j, new int[0], glazed ? List.of(Sheet.dip(g[i], .8, .04, .3, true)) : List.of(), glazed ? new Firing(.8f, i % 2 * .5f, 0, .2f) : null);
            Shape s = new Shape(pot, 2);
            System.out.printf("%s %s: %d high, wall %.1f, floor %.1f, uneven %.2f, texture %d of %d, %d panels%n", hands[j].name, what[i], f.height(), f.thick(), f.floor() / 8f, spread(f), s.full, s.size, s.panels.size());
            p.drawImage(Sheet.draw(s, 14, -.55, .45, cw, ch - 18), i * cw, j * ch, null); p.setColor(Color.BLACK); p.drawString(what[i] + (i == 0 ? ", " + hands[j].name : ""), i * cw + 8, j * ch + ch - 6);
        }
        ImageIO.write(out, "png", new File(v[0]));
    }
    static float spread(Form f) { float most = 0; for (int y = 0; y <= f.height(); y++) for (int s = 0; s < Form.SIDES; s++) most = Math.max(most, Math.abs(f.radius(y, s) - f.mean(y))); return most; }
}
