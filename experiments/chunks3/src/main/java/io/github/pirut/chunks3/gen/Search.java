package io.github.pirut.chunks3.gen;

import java.util.function.Supplier;

/**
 * A time limit for searches the running game makes (/locate, eyes of ender, explorer maps, mods). Land whose data is still
 * downloading holds each candidate up, and the game stands still meanwhile, so a search that runs out of time finds nothing.
 */
public final class Search {
    /** Longest the game waits for one search, and how long a structure search then goes on by itself, in milliseconds. */
    private static final long IN_GAME = 2_000, BEHIND = 60_000;
    /** When the search on this thread must end, by {@link System#nanoTime}, or null outside one. */
    private static final ThreadLocal<Long> END = new ThreadLocal<>();
    private static final java.util.concurrent.atomic.AtomicBoolean busy = new java.util.concurrent.atomic.AtomicBoolean();

    private Search() {}

    /** Runs a search under the limit. A search inside another keeps the outer one's end. */
    public static <T> T inGame(Supplier<T> search) { return END.get() != null ? search.get() : run(IN_GAME, search); }

    /** The same, and where time ran out the search goes on in the background, so that asking again soon finds its answer ready. */
    public static <T> T inGameThenBehind(Supplier<T> search) {
        if (END.get() != null) return search.get();
        boolean[] late = new boolean[1];
        T found = run(IN_GAME, () -> { T answer = search.get(); late[0] = over(); return answer; });
        if (late[0] && busy.compareAndSet(false, true)) {
            Thread.ofPlatform().daemon().name("chunks3-search").start(() -> {
                try {
                    run(BEHIND, search);
                } catch (RuntimeException failure) {
                    com.mojang.logging.LogUtils.getLogger().warn("Cubic world: a search in the background failed", failure);
                } finally {
                    busy.set(false);
                }
            });
        }
        return found;
    }

    private static <T> T run(long millis, Supplier<T> search) {
        END.set(System.nanoTime() + millis * 1_000_000);
        try {
            return search.get();
        } finally {
            END.remove();
        }
    }

    /** Whether the search on this thread has run out of time. */
    public static boolean over() { return left(1) == 0; }

    /** How long to wait for data: as usual, or what is left of the search on this thread if that is less. */
    public static long left(long usual) {
        Long end = END.get();
        return end == null ? usual : Math.clamp((end - System.nanoTime()) / 1_000_000, 0, usual);
    }
}
