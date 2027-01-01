package dev.elysium.pottery.clay;

/**
 * A handle in the making. First a stub of clay hanging from one hand, which the other strokes longer and thinner; then a soft
 * strap of fixed length, held wherever it touches the pot and bent by pulling at it. Out from the middle of the pot is x, up is y.
 */
public final class Strap {
    public static final int N = Form.Handle.POINTS;
    public static final float LONGEST = 17;
    public final float[] x = new float[N], y = new float[N];
    private final float[] length = new float[N - 1], area = new float[N];
    /** Whether each end is on the pot. */
    public boolean top, foot;

    public Strap(float atX, float atY) {
        for (int i = 0; i < N; i++) { x[i] = atX; y[i] = atY - i * .36f; area[i] = 5.4f * (1 - .05f * i); }
        java.util.Arrays.fill(length, .36f);
    }

    public float length() { float sum = 0; for (float l : length) sum += l; return sum; }
    public float wide(int i) { return (float) Math.sqrt(area[i] * 1.9f) / 2; }
    public float deep(int i) { return area[i] / 4 / wide(i); }

    /** A wet hand closed round it and drawn down from one height to another. Slow takes more with it than fast. */
    public void stroke(float from, float to, float aside, float dt) {
        if (to >= from) return;
        float speed = (from - to) / Math.max(.001f, dt), grip = 1 / (1 + speed * speed / 1600), all = length();
        for (int i = 0; i < N - 1; i++) {
            float a = y[i], b = y[i + 1], over = Math.min(from, a) - Math.max(to, b);
            if (over <= 0 || a - b < 1e-3) continue;
            float take = .3f * grip * over / (a - b) * Math.max(0, 1 - all / LONGEST);
            length[i] /= 1 - take;
            area[i + 1] = Math.max(.9f, area[i + 1] * (1 - take * (.9f + .25f * i / N)));
            if (i < 3) area[i] = Math.max(1.1f, area[i] * (1 - take * (.3f + .15f * i)));
            x[i + 1] += aside * over * .02f;
        }
        for (int i = 1; i < N; i++) { x[i] = x[0] + (x[i] - x[0]) * .97f; y[i] = y[i - 1] - length[i - 1]; }
    }

    /** Which point is nearest, or -1. */
    public int near(float px, float py, float within) {
        int best = -1;
        for (int i = 0; i < N; i++) { float d = (float) Math.hypot(x[i] - px, y[i] - py); if (d < within) { within = d; best = i; } }
        return best;
    }

    /** One moment of soft clay. {@code held} follows the hand, or is -1. */
    public void settle(int held, float hx, float hy, Form pot, float turn) {
        float[] ox = x.clone(), oy = y.clone();
        if (held > 0 && held < N - 1 && top && foot) stretch(held, hx, hy);
        if (held >= 0) { x[held] += (hx - x[held]) * .5f; y[held] += (hy - y[held]) * .5f; }
        for (int round = 0; round < 24; round++) {
            for (int i = 1; i < N - 1; i++) if (i != held) {                        // it would rather be a smooth bow than a kink
                x[i] += ((x[i - 1] + x[i + 1]) / 2 - x[i]) * .1f; y[i] += ((y[i - 1] + y[i + 1]) / 2 - y[i]) * .1f;
            }
            for (int i = 0; i < N - 1; i++) {
                float dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], d = Math.max(1e-3f, (float) Math.hypot(dx, dy)), off = (d - length[i]) / d;
                boolean a = i == 0 && (top || !foot && held != 0) || i == held && !(i == 0 && top), b = i + 1 == N - 1 && foot || i + 1 == held;
                float wa = a ? 0 : b ? 1 : .5f, wb = b ? 0 : a ? 1 : .5f;
                x[i] += dx * off * wa; y[i] += dy * off * wa; x[i + 1] -= dx * off * wb; y[i + 1] -= dy * off * wb;
            }
            for (int i = 0; i < N; i++) {
                boolean on = i == 0 && top || i == N - 1 && foot;
                float wallAt = pot.radius(Math.max(0, Math.min(pot.height(), y[i])), turn);
                if (on) { x[i] = ox[i]; y[i] = oy[i]; }
                else if (y[i] < pot.height() + .4f) x[i] = Math.max(x[i], wallAt + deep(i) + (i > 0 && i < N - 1 ? .1f : -.3f));
                y[i] = Math.max(.4f, y[i]);
            }
        }
    }

    /** Drawn out further than it reaches, it gives: longer, and thinner. */
    private void stretch(int held, float hx, float hy) {
        float need = (float) (Math.hypot(hx - x[0], hy - y[0]) + Math.hypot(hx - x[N - 1], hy - y[N - 1])) * 1.06f, all = length();
        if (need <= all || all >= LONGEST) return;
        float more = Math.min(1.02f, need / all);
        for (int i = 0; i < N - 1; i++) length[i] *= more;
        for (int i = 0; i < N; i++) area[i] = Math.max(.9f, area[i] / more);
    }

    /** Lets go of an end: it stays on the pot if it is near enough. */
    public boolean join(boolean end, Form pot, float turn) {
        int i = end ? N - 1 : 0;
        float at = Math.max(.6f, Math.min(pot.height() - .5f, y[i])), wall = pot.radius(at, turn);
        boolean on = Math.abs(x[i] - wall) < 1.6f && y[i] < pot.height() + 1.2f;
        if (on) { y[i] = at; x[i] = wall - .3f; }
        if (end) foot = on; else top = on;
        return on;
    }

    public Form.Handle handle(float turn) {
        byte[] p = new byte[N * 4];
        for (int i = 0; i < N; i++) {
            p[i * 4] = (byte) Math.round(Math.max(0, Math.min(15.8f, x[i])) * Form.UNIT); p[i * 4 + 1] = (byte) Math.round(Math.max(0, Math.min(15.8f, y[i])) * Form.UNIT);
            p[i * 4 + 2] = (byte) Math.round(wide(i) * 16); p[i * 4 + 3] = (byte) Math.round(deep(i) * 16);
        }
        return new Form.Handle(Math.floorMod(Math.round(turn * 256), 256), p);
    }
}
