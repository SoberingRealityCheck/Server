package dev.elysium.earth.gen;

import io.github.pirut.chunks3.gen.Search;
import java.util.function.Supplier;

/**
 * How long a thread may wait for a tile. The ticking server never waits: each question about land not here yet would hold
 * every player up, and one tick can ask hundreds. The download starts all the same, and the next tick asks again.
 */
public final class Patience {
    private static final ThreadLocal<Boolean> NONE = ThreadLocal.withInitial(() -> false);

    private Patience() {}

    /** Runs something that must not wait ({@code none}), or that may after all, within a run that must not. */
    public static <T> T during(boolean none, Supplier<T> work) {
        boolean before = NONE.get();
        NONE.set(none);
        try {
            return work.get();
        } finally {
            NONE.set(before);
        }
    }

    static boolean none() { return NONE.get(); }

    static long left(long usual) { return none() ? 0 : Search.left(usual); }
}
