package dev.elysium.pottery.clay;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A pot, and all that is needed to draw it.
 *
 * @param paint  RGB with a full alpha byte for each painted texel of the outside, in the order of {@link Shape}; empty for none
 * @param firing null while it is raw clay
 */
public record Pot(Form form, Clay clay, long seed, int[] paint, List<Coat> coats, Firing firing) {
    public int height() { return form.height(); }
    public float widest() { return form.widest(); }
    /** The middle of what it is all the way round. */
    public float radius(int y) { return form.mean(y); }

    public Pot with(Form f) { return new Pot(f, clay, seed, paint, coats, firing); }
    public Pot with(Clay c) { return new Pot(form, c, seed, paint, coats, firing); }
    public Pot with(Firing f) { return new Pot(form, clay, seed, paint, coats, f); }
    public Pot painted(int[] p) { return new Pot(form, clay, seed, p, coats, firing); }
    public Pot glazed(List<Coat> c) { return new Pot(form, clay, seed, paint, List.copyOf(c), firing); }

    @Override public boolean equals(Object o) {
        return o == this || o instanceof Pot p && p.seed == seed && p.clay == clay && p.form.equals(form) && Objects.equals(p.firing, firing) && p.coats.equals(coats) && Arrays.equals(p.paint, paint);
    }
    @Override public int hashCode() { return Long.hashCode(seed) * 31 + form.hashCode() * 17 + clay.ordinal() + Objects.hashCode(firing) + coats.size() * 7 + Arrays.hashCode(paint); }
}
