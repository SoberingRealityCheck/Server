package dev.elysium.pottery.clay;

/**
 * A strap of clay for a handle. Strokes of a wet hand draw it out of a lump, longer and thinner; then one end goes on the pot,
 * then the other, and it is bent by hand.
 *
 * Soft clay has no spring in it. So there are no forces here that could ring or buckle: it is always one smooth curve that
 * comes after the hand a little late, sags where nothing holds it, and stays as it was left. Every piece keeps its clay, so
 * where it is drawn out it gets thinner. Lengths are in pixels, out from the middle of the pot and up from its foot.
 */
public final class Strap {
    public static final int N = Form.Handle.POINTS;
    private static final float LONGEST = 17, THIN = .85f;
    /** From the end that is held or goes on first, down. */
    public final float[] x = new float[N], y = new float[N];
    /** How long each piece between two points is, and how much clay is in it. */
    private final float[] length = new float[N - 1], clay = new float[N - 1];
    /** Which ends are on the pot, and where those are going. */
    public boolean top, foot;
    private float topX, topY, footX, footY;
    /** Both ends have been on: from here on it keeps the curve it was given. */
    private boolean set;

    public Strap(float atX, float atY) {
        float l = 2.9f / (N - 1);
        for (int i = 0; i < N; i++) { x[i] = atX; y[i] = atY - i * l; }
        for (int i = 0; i < N - 1; i++) { length[i] = l; clay[i] = l * 5.4f * (1 - .4f * i / N); }
    }

    public float length() { float sum = 0; for (float l : length) sum += l; return sum; }
    private float area(int i) { return i == 0 ? clay[0] / length[0] : i == N - 1 ? clay[N - 2] / length[N - 2] : (clay[i - 1] / length[i - 1] + clay[i] / length[i]) / 2; }
    private float thinnest() { float least = 99; for (int i = 0; i < N - 1; i++) least = Math.min(least, clay[i] / length[i]); return least; }
    public float wide(int i) { return (float) Math.sqrt(area(i) * 1.9f) / 2; }
    public float deep(int i) { return area(i) / 4 / wide(i); }

    private static float soon(float dt, float rate) { return 1 - (float) Math.exp(-dt * rate); }
    private static float smooth(float t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }

    /** A wet hand closed round it and drawn down from one height to another. Slow takes more with it than fast. */
    public void stroke(float from, float to, float aside, float dt) {
        if (to < from) {
            float speed = (from - to) / Math.max(.001f, dt), grip = 1 / (1 + speed * speed / 1600), all = length(), spare = Math.max(0, Math.min(1, (thinnest() - THIN) * 2));
            for (int i = 0; i < N - 1; i++) {
                float over = Math.min(from, y[i]) - Math.max(to, y[i + 1]);
                if (over <= 0) continue;
                length[i] *= 1 + .36f * spare * grip * over / Math.max(.05f, y[i] - y[i + 1]) * Math.max(0, 1 - all / LONGEST) * (.25f + .75f * smooth(i / (N * .45f)));
            }
        }
        for (int i = 1; i < N; i++) {                                     // the hand takes it a little to its own side
            float d = (y[i] - to) / 1.5f;
            x[i] += (Math.max(-1.5f, Math.min(1.5f, aside)) - (x[i] - x[0])) * soon(dt, 2) * (float) Math.exp(-d * d);
        }
        hang(dt);
    }

    /** Which point is nearest, or -1. */
    public int near(float px, float py, float within) {
        int best = -1;
        for (int i = 0; i < N; i++) { float d = (float) Math.hypot(x[i] - px, y[i] - py); if (d < within) { within = d; best = i; } }
        return best;
    }

    /** One moment of soft clay. {@code held} goes after the hand, or is -1. */
    public void settle(int held, float hx, float hy, Form pot, float turn, float dt) {
        if (held == 0) top = false;
        if (held == N - 1) foot = false;
        if (held >= 0) {
            float go = soon(dt, 13), dx = (hx - x[held]) * go, dy = (hy - y[held]) * go;
            if (set) bend(held, dx, dy);
            else if (!top && !foot) { for (int i = 0; i < N; i++) if (held == 0 ? i == 0 : true) { x[i] += dx; y[i] += dy; } hang(dt); }
            else if (held == 0 || held == N - 1) { x[held] += dx; y[held] += dy; arch(pot, turn, dt); }
            else bend(held, dx, dy);
        } else if (!set && !foot) hang(dt);
        if (top) bend(0, (topX - x[0]) * soon(dt, 16), (topY - y[0]) * soon(dt, 16));
        if (foot) bend(N - 1, (footX - x[N - 1]) * soon(dt, 16), (footY - y[N - 1]) * soon(dt, 16));
        if (held >= 0 && (top || foot)) ease(dt);
        clear(pot, turn, dt);
    }

    /** A strap as thick as this won't fold: where it is bent sharply, or its clay is pushed together, it rounds out. */
    private void ease(float dt) {
        float[] ox = x.clone(), oy = y.clone();
        for (int i = 1; i < N - 1; i++) {
            float ax = ox[i] - ox[i - 1], ay = oy[i] - oy[i - 1], bx = ox[i + 1] - ox[i], by = oy[i + 1] - oy[i];
            float sharp = (float) Math.abs(Math.atan2(ax * by - ay * bx, ax * bx + ay * by)), much = smooth((sharp - .45f) / .7f) * soon(dt, 40);
            x[i] += ((ox[i - 1] + ox[i + 1]) / 2 - ox[i]) * much; y[i] += ((oy[i - 1] + oy[i + 1]) / 2 - oy[i]) * much;
        }
        for (int i = 1; i < N - 1; i++) {                                                  // along itself, to even steps
            float tx = ox[i + 1] - ox[i - 1], ty = oy[i + 1] - oy[i - 1], l = Math.max(.01f, tx * tx + ty * ty);
            float a = (float) Math.hypot(ox[i] - ox[i - 1], oy[i] - oy[i - 1]), b = (float) Math.hypot(ox[i + 1] - ox[i], oy[i + 1] - oy[i]), go = (b - a) / 2 * soon(dt, 12) / (float) Math.sqrt(l);
            x[i] += tx * go; y[i] += ty * go;
        }
        if (set) measure();
    }

    /** One point goes, and the clay beside it goes along, less and less toward what is fixed. */
    private void bend(int held, float dx, float dy) {
        if (Math.abs(dx) + Math.abs(dy) < 1e-5f) return;
        float was = length(), spare = Math.max(0, Math.min(1, (thinnest() - THIN) * 4));
        for (int i = 0; i < N; i++) { float w = along(i, held); x[i] += dx * w; y[i] += dy * w; }
        measure();
        if (length() <= was || spare >= 1) return;
        for (int i = 0; i < N; i++) { float w = along(i, held) * (1 - spare); x[i] -= dx * w; y[i] -= dy * w; }      // it won't be drawn out for ever
        measure();
    }
    private float along(int i, int held) {
        if (i < held) return top || held == N - 1 ? smooth(i / (float) held) : 1;
        if (i > held) return foot || held == 0 ? smooth((N - 1 - i) / (float) (N - 1 - held)) : 1;
        return 1;
    }
    private void measure() { for (int i = 0; i < N - 1; i++) length[i] = Math.max(.05f, (float) Math.hypot(x[i + 1] - x[i], y[i + 1] - y[i])); }

    /** Nothing under it: each piece is drawn along by the one above, and its weight brings it down. On the pot it first stands out from the wall. */
    private void hang(float dt) {
        float[] way = new float[N - 1];
        float px = x[0], py = y[0], s = 0;
        for (int i = 0; i < N - 1; i++) {
            float dx = x[i + 1] - px, dy = y[i + 1] - py, a = (float) Math.atan2(-dy, dx), down = (float) Math.PI / 2;
            if (a < -Math.PI / 2) a += 2 * (float) Math.PI;
            s += length[i];
            if (top) down -= 1.2f * (float) Math.exp(-s / 1.5f);
            way[i] = a + (down - a) * soon(dt, 5);
            float l = Math.max(1e-3f, (float) Math.hypot(dx, dy));
            px += dx / l * length[i]; py += dy / l * length[i];
        }
        float even = Math.min(.45f, dt * 22);
        for (int round = 0; round < 2; round++) for (int i = 0; i < N - 1; i++) way[i] += ((way[Math.max(0, i - 1)] + way[Math.min(N - 2, i + 1)]) / 2 - way[i]) * even;
        for (int i = 0; i < N - 1; i++) { x[i + 1] = x[i] + (float) Math.cos(way[i]) * length[i]; y[i + 1] = y[i] - (float) Math.sin(way[i]) * length[i]; }
    }

    /** Between the pot and a hand, or two hands: a bow as long as there is clay for, standing out from the wall where it comes near it. */
    private void arch(Form pot, float turn, float dt) {
        float far = (float) Math.hypot(x[N - 1] - x[0], y[N - 1] - y[0]), all = length(), body = 0;
        for (float c : clay) body += c;
        if (far * 1.03f > all) {                                            // drawn out further than it reaches, it gives
            float to = Math.max(all, Math.min(far * 1.03f, body / (THIN + .1f)));
            for (int i = 0; i < N - 1; i++) length[i] *= to / all;
            all = to;
            if (far > all) { int held = top ? N - 1 : 0, other = N - 1 - held; x[held] = x[other] + (x[held] - x[other]) * all / far; y[held] = y[other] + (y[held] - y[other]) * all / far; }
        }
        float a = near(pot, turn, 0), b = near(pot, turn, N - 1);
        float ax = .95f * a, ay = -.3f * a - (1 - a), bx = .95f * b, by = .3f * b + (1 - b);
        float low = 0, high = 24;
        float[][] at = new float[33][];
        for (int k = 0; k < 16; k++) {
            float m = (low + high) / 2, sum = 0;
            for (int i = 0; i <= 32; i++) {
                float t = i / 32f, u = 1 - t, p = u * u * u, q = 3 * u * u * t, r = 3 * u * t * t, w = t * t * t;
                at[i] = new float[]{p * x[0] + q * (x[0] + ax * m) + r * (x[N - 1] + bx * m) + w * x[N - 1], p * y[0] + q * (y[0] + ay * m) + r * (y[N - 1] + by * m) + w * y[N - 1], 0};
                if (i > 0) sum += (float) Math.hypot(at[i][0] - at[i - 1][0], at[i][1] - at[i - 1][1]);
                at[i][2] = sum;
            }
            if (sum < all) low = m; else high = m;
        }
        float ease = soon(dt, 9), s = 0, full = at[32][2];
        for (int i = 1, k = 1; i < N - 1; i++) {
            s += length[i - 1];
            float to = s / all * full;
            while (k < 32 && at[k][2] < to) k++;
            float f = (to - at[k - 1][2]) / Math.max(1e-4f, at[k][2] - at[k - 1][2]);
            x[i] += (at[k - 1][0] + (at[k][0] - at[k - 1][0]) * f - x[i]) * ease; y[i] += (at[k - 1][1] + (at[k][1] - at[k - 1][1]) * f - y[i]) * ease;
        }
    }
    private float near(Form pot, float turn, int i) { return i == 0 && top || i > 0 && foot ? 1 : smooth(1.2f - (x[i] - wall(pot, turn, y[i])) / 5); }

    private static float wall(Form pot, float turn, float y) { return pot.radius(Math.max(0, Math.min(pot.height(), y)), turn); }

    /** Out of the wall and off the wheel, without a corner where it was pushed. */
    private void clear(Form pot, float turn, float dt) {
        float[] out = new float[N];
        for (int i = 0; i < N; i++) {
            y[i] = Math.max(.4f, y[i]);
            boolean end = i == 0 || i == N - 1;
            if (!end && y[i] < pot.height() + .4f) out[i] = Math.max(0, wall(pot, turn, y[i]) + deep(i) * Math.min(1, .5f * Math.min(i, N - 1 - i)) - x[i]);
            else if (end && !top && !foot && y[i] < pot.height()) out[i] = Math.max(0, wall(pot, turn, y[i]) - x[i]);
        }
        float[] push = out.clone();
        for (int i = 1; i < N - 1; i++) push[i] = Math.max(out[i], (out[i - 1] + out[i] + out[i + 1]) / 3);
        float go = soon(dt, 30);
        for (int i = 0; i < N; i++) x[i] += push[i] * go;
    }

    /** Lets go of an end: it stays on the pot if it is near enough. */
    public boolean join(boolean end, Form pot, float turn) {
        int i = end ? N - 1 : 0;
        float at = Math.max(.6f, Math.min(pot.height() - .5f, y[i])), wall = wall(pot, turn, at);
        boolean on = Math.abs(x[i] - wall) < 1.8f && y[i] < pot.height() + 1.2f;
        if (end) { foot = on; footX = wall - .3f; footY = at; } else { top = on; topX = wall - .3f; topY = at; }
        if (top && foot) set = true;
        return on;
    }

    /** As it stands, in even steps, so that the thick end isn't bent over its own short pieces. */
    public Form.Handle handle(float turn) {
        byte[] p = new byte[N * 4];
        float[] s = new float[N], body = new float[N];
        for (int i = 1; i < N; i++) s[i] = s[i - 1] + Math.max(1e-3f, (float) Math.hypot(x[i] - x[i - 1], y[i] - y[i - 1]));
        for (int i = 0; i < N; i++) body[i] = area(i);
        for (int i = 0, k = 1; i < N; i++) {
            float at = s[N - 1] * i / (N - 1);
            while (k < N - 1 && s[k] < at) k++;
            float f = Math.min(1, (at - s[k - 1]) / (s[k] - s[k - 1])), px = x[k - 1] + (x[k] - x[k - 1]) * f, py = y[k - 1] + (y[k] - y[k - 1]) * f, a = body[k - 1] + (body[k] - body[k - 1]) * f, w = (float) Math.sqrt(a * 1.9f) / 2;
            p[i * 4] = (byte) Math.round(Math.max(0, Math.min(15.9f, px)) * 16); p[i * 4 + 1] = (byte) Math.round(Math.max(0, Math.min(15.9f, py)) * 16);
            p[i * 4 + 2] = (byte) Math.max(2, Math.min(32, Math.round(w * 16))); p[i * 4 + 3] = (byte) Math.max(2, Math.min(32, Math.round(a / 4 / w * 16)));
        }
        return new Form.Handle(Math.floorMod(Math.round(turn * 256), 256), p);
    }
}
