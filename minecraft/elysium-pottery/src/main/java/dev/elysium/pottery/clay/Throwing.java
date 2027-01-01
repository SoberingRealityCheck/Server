package dev.elysium.pottery.clay;

import java.util.Random;

/**
 * Clay on the wheel, and what hands do to it. There is so much of it and no more: what goes out to the sides comes off the
 * height, and pulling makes the wall thinner and so taller.
 *
 * A hand touches one side at a time while the wheel carries the others past. Held still it makes the clay round; moved faster
 * than the wheel comes about, it leaves a spiral, a dip or a lean. With the wheel stopped it bends only what it touches. The
 * clay has a grain of its own too, harder here and softer there, so no hand makes a wall quite true. It never collapses.
 */
public final class Throwing {
    private static final int K = 24, N = Form.SIDES;
    public static final float THIN = .8f;
    private static final float LOW = (Form.NARROWEST + 1f) / Form.UNIT, WIDE = (Form.WIDEST - 1f) / Form.UNIT;

    /** Radius in pixels at even steps from foot to rim, and how far each side is from it. */
    private final float[] r = new float[K + 1], marks = new float[K + 1], lift = new float[N];
    private final float[][] dev = new float[K + 1][N], grain = new float[K + 1][N];
    private float height, wall, floor, clay, wide;
    private boolean solid;

    private Throwing() {}

    /** A lump as it was slapped down: not in the middle, and not round. */
    public static Throwing lump(int balls, long seed) {
        Throwing t = new Throwing();
        Random random = new Random(seed * 31 + balls);
        t.clay = 22 + 22 * balls;
        float wide = (float) Math.cbrt(t.clay * .9f), off = .7f + .6f * random.nextFloat(), way = random.nextFloat(), oval = .2f + .4f * random.nextFloat(), long_ = random.nextFloat();
        for (int k = 0; k <= K; k++) {
            float at = k / (float) K;
            t.r[k] = Math.max(LOW, wide * (float) Math.sqrt(1 - .8f * at * at * at));
            t.marks[k] = .05f;
            for (int s = 0; s < N; s++) {                                  // in a ring, so it meets itself
                double a = 2 * Math.PI * s / N;
                t.grain[k][s] = 1.1f * (Noise.smooth(seed + 77, (float) (4 + 1.3 * Math.cos(a)), (float) (4 + 1.3 * Math.sin(a) + k * .16), 5) - .5f) * (.5f + .7f * at);
            }
            for (int s = 0; s < N; s++) t.dev[k][s] = (float) (off * (.5 + .5 * at) * Math.cos(2 * Math.PI * (s / (float) N - way)) + oval * Math.cos(4 * Math.PI * (s / (float) N - long_)))
                    + .5f * (Noise.smooth(seed, s * .7f, k * .25f, 3) - .5f) * Math.min(1, Math.min(s, N - s) * .5f + .3f);
        }
        t.wall = wide; t.solid = true;
        t.settle(0);
        return t;
    }

    /** Going back to clay that was left on the wheel. */
    public static Throwing resume(Form f) {
        Throwing t = new Throwing();
        int h = f.height();
        for (int k = 0; k <= K; k++) {
            float y = k * h / (float) K, sum = 0;
            for (int s = 0; s < N; s++) sum += t.dev[k][s] = f.radius(y, s);
            t.r[k] = sum / N;
            for (int s = 0; s < N; s++) { t.dev[k][s] -= t.r[k]; t.grain[k][s] = Math.max(-.3f, Math.min(.3f, t.dev[k][s])); }
            t.marks[k] = f.marks()[Math.round(y)] / 15f;
        }
        for (int s = 0; s < N; s++) t.lift[s] = f.lift()[s] / (float) Form.UNIT;
        t.height = h; t.wall = f.thick(); t.solid = f.solid(); t.floor = Math.min(h, f.floor() / (float) Form.UNIT);
        t.clay = t.volume(h);
        return t;
    }

    public float height() { return height; }
    public float wall() { return wall; }
    public float floor() { return solid ? height : floor; }
    public boolean solid() { return solid; }
    public float radius(float share) { return between(r, share); }
    /** At one place around, in turns. */
    public float radius(float share, float turn) {
        float at = Math.max(0, Math.min(.9999f, share)) * K;
        int i = (int) at;
        return radius(share) + side(dev[i], turn) * (1 - at + i) + side(dev[i + 1], turn) * (at - i);
    }
    /** How far from round and from the middle it is, in pixels. */
    public float uneven() { float most = 0; for (float[] d : dev) for (float v : d) most = Math.max(most, Math.abs(v)); return most; }

    private static float between(float[] of, float share) {
        float at = Math.max(0, Math.min(.9999f, share)) * K;
        int i = (int) at;
        return of[i] + (of[i + 1] - of[i]) * (at - i);
    }
    private static float side(float[] of, float turn) {
        float at = (turn - (float) Math.floor(turn)) * N;
        int i = (int) at % N;
        return of[i] + (of[(i + 1) % N] - of[i]) * (at - (int) at);
    }

    /** How much of a hand each side feels. */
    private static float touch(int s, float turn) { float d = s / (float) N - turn; d = (d - Math.round(d)) * N; return (float) Math.exp(-d * d / 1.4f); }

    /**
     * A moment of a hand on the wall.
     *
     * @param share how high up, 0 to 1
     * @param toward the radius it presses to
     * @param turn  which side it is on, in turns of the clay
     * @param up    how fast it goes up, and {@code out} out, in pixels a second
     * @param spin  how fast the wheel turns, in turns a second
     * @param both  a second hand does the same on the other side
     */
    public void press(float share, float toward, float turn, float up, float out, float spin, boolean both, float dt) {
        float round = Math.min(1, spin / 1.1f), speed = (float) Math.hypot(up, out), calm = (float) Math.exp(-speed * speed / 30);
        float rate = 1 - (float) Math.exp(-dt * (5 + 9 * round)), before = height;
        toward = Math.max(LOW, Math.min(WIDE, toward));
        float[] feel = new float[N];
        for (int s = 0; s < N; s++) feel[s] = Math.max(touch(s, turn), both ? touch(s, turn + .5f) : 0);
        for (int k = 0; k <= K; k++) {
            float d = (k / (float) K - share) * height / (1.3f + .6f * round), w = (float) Math.exp(-d * d);
            if (w < .004f) continue;
            float[] at = dev[k];
            float even = toward - r[k];
            for (int s = 0; s < N; s++) {
                float push = rate * w * ((toward - r[k] - at[s]) * feel[s] * (1 + .6f * round) + even * .22f * round);
                at[s] += push;
                if (round < .3f) { at[(s + 3) % N] -= push * .22f; at[(s + N - 3) % N] -= push * .22f; }      // what bulges here is drawn in beside it
            }
            float ease = Math.min(1, dt * w * round * (.05f + 2.2f * calm));
            for (int s = 0; s < N; s++) at[s] += (grain[k][s] - at[s]) * ease;
            if (round > .3f) {
                float pitch = Math.abs(up) / Math.max(.3f, spin);
                if (pitch > 1.5f) marks[k] += (Math.min(1, pitch / 11) - marks[k]) * Math.min(1, dt * 9 * w);
                else marks[k] += (.06f - marks[k]) * Math.min(1, dt * 1.1f * w);
            }
        }
        if (solid) for (int k = 0; k <= K; k++) for (int s = 0; s < N; s++) dev[k][s] += (.5f * grain[k][s] - dev[k][s]) * Math.min(1, dt * round * 1.9f * calm);     // centering: still hands, and the whole lump comes true
        if (!solid && up > 0 && round > .3f) wall = Math.max(THIN, wall * (1 - up * dt / height * .5f / (1 + up * up / 900)));
        if (share > .8f && round > .3f) for (int s = 0; s < N; s++) lift[s] += (.9f * grain[K][(s + 4) % N] - lift[s]) * Math.min(1, dt * 1.6f * calm);
        if (round > .3f && up > 3 && !solid) for (int s = 0; s < N; s++) lift[s] += up * dt * .28f * (feel[s] - .2f);
        if (round < .3f && share > .75f) for (int s = 0; s < N; s++) lift[s] += out * dt * .12f * feel[s];
        settle(before);
    }

    /** Thumbs on the top, going down to this height and out to this radius inside. */
    public void open(float down, float hole, float spin, float dt) {
        if (spin < .3f) return;
        float rate = 1 - (float) Math.exp(-dt * 7), before = height, from = floor(), mean = radius(.6f);
        float to = Math.max(1, Math.min(height - .2f, down));
        if (solid) { if (to > height - .7f) return; solid = false; wall = Math.max(THIN, mean - .7f); }
        floor = Math.max(1, Math.min(from, from + (to - from) * rate));
        float want = Math.max(.7f, Math.min(mean + .8f, hole)), is = mean - wall;
        if (want > is) { float go = (want - is) * rate; wall = Math.max(THIN, wall - go * .8f); for (int k = 0; k <= K; k++) r[k] += go * .25f * (.5f + k / (float) K); }
        settle(before);
    }

    /** A hand pressing the rim down: the wall gets thicker, and the rim level. */
    public void lower(float to, float spin, float dt) {
        if (to >= height || spin < .3f) return;
        float before = height, rate = 1 - (float) Math.exp(-dt * 6);
        if (solid) for (int k = 0; k <= K; k++) r[k] *= 1 + .5f * rate * (height - to) / height * (1 - .4f * k / K);
        else wall = Math.min(radius(.5f) * .8f, wall * (1 + rate * (height - to) / height));
        for (int s = 0; s < N; s++) lift[s] *= 1 - rate;
        settle(before);
    }

    /** A loop tool on the turning foot: takes clay away for good. */
    public void trim(float share, float toward, float turn, float spin, float dt) {
        if (spin < .3f || share > .5f) return;
        float rate = 1 - (float) Math.exp(-dt * 7);
        for (int k = 0; k <= K; k++) {
            float d = (k / (float) K - share) * height / .8f, go = (Math.max(LOW, toward) - r[k]) * rate * (float) Math.exp(-d * d * d * d);
            if (go < 0) { r[k] = Math.max(Math.max(LOW, .45f * radius(.5f)), r[k] + go); marks[k] *= .8f; }
        }
        clay = volume(height);
    }

    /** Hands let go in haste knock it. */
    public void release(float share, float turn, float out, float spin) {
        if (spin < .3f) return;
        float kick = Math.max(-.5f, Math.min(.5f, out * .012f));
        for (int k = 0; k <= K; k++) for (int s = 0; s < N; s++) dev[k][s] += kick * k / K * share * (float) Math.cos(2 * Math.PI * (s / (float) N - turn));
    }

    private float volume(float h) {
        float ring = 0, full = 0;
        for (int k = 0; k <= K; k++) { float t = Math.min(wall, r[k]); ring += 2 * r[k] * t - t * t; full += r[k] * r[k]; }
        ring /= K + 1; full /= K + 1;
        return solid ? full * h : full * Math.min(floor, h) + ring * Math.max(0, h - floor);
    }

    private void settle(float before) {
        for (int k = 0; k <= K; k++) {
            float sum = 0;
            for (float v : dev[k]) sum += v;
            sum /= N;
            r[k] = Math.max(LOW, Math.min(WIDE, r[k] + sum));
            float most = Math.min(3.5f, r[k] * .55f);
            for (int s = 0; s < N; s++) dev[k][s] = Math.max(-most, Math.min(most, dev[k][s] - sum));
        }
        float[] was = r.clone();
        for (int k = 1; k < K; k++) {
            r[k] += ((was[k - 1] + was[k + 1]) / 2 - was[k]) * .05f;
            for (int s = 0; s < N; s++) dev[k][s] += ((dev[k - 1][s] + dev[k + 1][s]) / 2 - dev[k][s]) * .03f;
        }
        float now = 0;
        for (float v : r) now += v / (K + 1);
        if (wide > 0 && now > wide && !solid) wall = Math.max(THIN, wall * (1 - .55f * (now / wide - 1)));      // drawn out, the wall gets thinner before it gets lower
        wide = now;
        float mean = 0;
        for (float v : lift) mean += v / N;
        for (int s = 0; s < N; s++) lift[s] = Math.max(-1.1f, Math.min(1.1f, lift[s] - mean));
        height = solve();
        for (int i = 0; i < 40 && height > Form.TALLEST - .01f && !solid; i++) { wall *= 1.02f; height = Math.min(Form.TALLEST, solve()); if (solve() <= Form.TALLEST) break; }
        for (int i = 0; i < 40 && height < 2.6f && !solid && wall > THIN; i++) { wall = Math.max(THIN, wall * .97f); height = solve(); }
        height = Math.max(2.6f, Math.min(Form.TALLEST, height));
        if (before > 0 && height > before) for (int k = 0; k <= K; k++) for (int s = 0; s < N; s++) dev[k][s] *= 1 + (height / before - 1) * .5f * k / K;      // a lean shows more the taller it gets
    }

    private float solve() {
        float ring = 0, full = 0;
        for (int k = 0; k <= K; k++) { float t = Math.min(wall, r[k]); ring += 2 * r[k] * t - t * t; full += r[k] * r[k]; }
        ring /= K + 1; full /= K + 1;
        return solid ? clay / full : floor + Math.max(0, clay - full * floor) / ring;
    }

    /** As it stands, in the steps a pot is made of. */
    public Form form(java.util.List<Form.Handle> handles) {
        int h = Math.max(3, Math.min(Form.TALLEST, Math.round(height)));
        byte[] grid = new byte[(h + 1) * N], m = new byte[h + 1], up = new byte[N];
        for (int y = 0; y <= h; y++) {
            m[y] = (byte) Math.round(15 * Math.min(1, between(marks, y / (float) h)));
            for (int s = 0; s < N; s++) grid[y * N + s] = (byte) Math.max(Form.NARROWEST, Math.min(Form.WIDEST, Math.round(Form.UNIT * radius(y / (float) h, s / (float) N))));
        }
        for (int s = 0; s < N; s++) up[s] = (byte) Math.round(Form.UNIT * lift[s]);
        return new Form(grid, up, m, Math.round(Form.UNIT * Math.max(THIN, Math.min(wall, 6))), solid ? 127 : Math.round(Form.UNIT * Math.max(1, Math.min(h - .25f, floor))), java.util.List.copyOf(handles));
    }
}
