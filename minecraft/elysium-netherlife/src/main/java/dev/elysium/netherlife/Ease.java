package dev.elysium.netherlife;

import net.minecraft.util.Mth;

/** A pose between 0 and 1 that follows a switch. Client only: the server says what, this says how far along. */
public final class Ease {
    private final float step;
    private float was, now;

    Ease(int ticks) { step = 1f / ticks; }

    void to(boolean on) { was = now; now = Mth.clamp(now + (on ? step : -step), 0, 1); }

    public float at(float partial) { float t = Mth.lerp(partial, was, now); return t * t * (3 - 2 * t); }
}
