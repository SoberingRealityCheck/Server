package dev.elysium.pottery.clay;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A pot, and all that is needed to draw it.
 *
 * @param radii  quarter pixels, from the foot up: one for each pixel of height, and one more for the rim
 * @param handle 0 none, 1 one, 2 a pair
 * @param paint  RGB with a full alpha byte for each painted texel of the outside, in the order of {@link Shape}; empty for none
 * @param firing null while it is raw clay
 */
public record Pot(byte[] radii, int handle, Clay clay, long seed, int[] paint, List<Coat> coats, Firing firing) {
    public static final int TALLEST = 16, WIDEST = 30, NARROWEST = 5;

    public int height() { return radii.length - 1; }
    public float widest() { int most = 0; for (byte r : radii) most = Math.max(most, r); return most / 4f; }
    public float radius(int y) { return radii[y] / 4f; }

    @Override public boolean equals(Object o) {
        return o == this || o instanceof Pot p && p.seed == seed && p.handle == handle && p.clay == clay && Arrays.equals(p.radii, radii) && Objects.equals(p.firing, firing) && p.coats.equals(coats) && Arrays.equals(p.paint, paint);
    }
    @Override public int hashCode() { return Long.hashCode(seed) * 31 + Arrays.hashCode(radii) * 17 + handle + Objects.hashCode(firing) + coats.size() * 7 + Arrays.hashCode(paint); }
}
