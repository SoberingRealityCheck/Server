package dev.elysium.pottery.clay;

/**
 * Clay on the wheel. There is so much of it and no more: what goes out to the sides comes off the height, and squeezing it in
 * makes it climb. It never collapses.
 */
public final class Throwing {
    private static final int KNOTS = 24;
    private static final float LOW = Pot.NARROWEST / 4f, WIDE = Pot.WIDEST / 4f;
    /** Radius in pixels at even steps from foot to rim. */
    private final float[] r = new float[KNOTS + 1];
    private float height;
    private final float clay;

    public Throwing(int balls) {
        clay = 9 + 13 * balls;
        again();
    }

    /** Going back to clay that was left on the wheel. */
    public static Throwing resume(int balls, byte[] radii) {
        Throwing t = new Throwing(balls);
        int h = radii.length - 1;
        for (int i = 0; i <= KNOTS; i++) {
            float at = Math.min(h - .001f, i * h / (float) KNOTS);
            int y = (int) at;
            t.r[i] = (radii[y] + (radii[y + 1] - radii[y]) * (at - y)) / 4;
        }
        t.height = h;
        return t;
    }

    /** Back to the lump it started as: a dome, whose mouth opens when it is drawn out. */
    public void again() {
        float wide = Math.min(5.25f, (float) Math.sqrt(clay / .8));
        for (int i = 0; i <= KNOTS; i++) { float t = i / (float) KNOTS; r[i] = Math.max(LOW, wide * (float) Math.sqrt(1 - .94f * t * t * t)); }
        height = Math.max(3, Math.min(Pot.TALLEST, clay / mean()));
    }

    public float height() { return height; }
    public float radius(float share) {
        float at = Math.max(0, Math.min(.9999f, share)) * KNOTS;
        int i = (int) at;
        return r[i] + (r[i + 1] - r[i]) * (at - i);
    }

    private float mean() { float sum = 0; for (float v : r) sum += v; return sum / r.length; }

    /** A hand on the wall at this share of the height, drawing it toward a radius. {@code push} is how hard, 0 to 1 a step. */
    public void press(float share, float toward, float push) {
        toward = Math.max(LOW, Math.min(WIDE, toward));
        for (int i = 0; i <= KNOTS; i++) {
            float d = (i / (float) KNOTS - share) * height / 1.9f;
            r[i] += (toward - r[i]) * push * (float) Math.exp(-d * d);
        }
        settle();
    }

    /** Both hands drawing the whole wall up, or pressing it down. */
    public void pull(float to, float push) {
        float want = height + (Math.max(3, Math.min(Pot.TALLEST, to)) - height) * push, f = height / want;
        for (int i = 0; i <= KNOTS; i++) r[i] = Math.max(LOW, Math.min(WIDE, r[i] * f));
        settle();
    }

    private void settle() {
        float[] was = r.clone();
        for (int i = 1; i < KNOTS; i++) r[i] += ((was[i - 1] + was[i + 1]) / 2 - was[i]) * .12f;
        height = Math.max(3, Math.min(Pot.TALLEST, clay / mean()));
    }

    /** As it stands, in the steps a pot is made of. */
    public byte[] radii() {
        int h = Math.round(height);
        byte[] out = new byte[h + 1];
        for (int y = 0; y <= h; y++) out[y] = (byte) Math.max(Pot.NARROWEST, Math.min(Pot.WIDEST, Math.round(4 * radius(y / (float) h))));
        return out;
    }
}
