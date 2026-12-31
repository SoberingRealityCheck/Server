package dev.elysium.earth.gen;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongFunction;

/** What stands in each square of the country, found when first asked. */
final class Squares {
    private Squares() {}

    /**
     * Unlike computeIfAbsent this holds no lock while it looks. Finding a square's place reads map tiles, which may still be
     * on their way: whoever asks for another square meanwhile, the server's own thread among them, must not wait for that.
     * Two may then look at once; they find the same, and the first to finish is kept.
     */
    static <V> V of(ConcurrentHashMap<Long, V> known, long key, LongFunction<V> find) {
        V there = known.get(key);
        if (there != null) return there;
        V found = find.apply(key), first = known.putIfAbsent(key, found);
        return first == null ? found : first;
    }

    /** How long one waits for another who already looks, in milliseconds, before looking too. */
    private static final int WAIT = 4000;

    /**
     * For what takes seconds to find: whoever comes while another looks waits a while for what they find, rather than spend
     * every worker on the same search. Never for ever, so two searches that need each other still end, and never on a thread
     * that must not wait.
     */
    static <V> V shared(ConcurrentHashMap<Long, V> known, ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<Void>> looking, long key, LongFunction<V> find) {
        V there = known.get(key);
        if (there != null) return there;
        var mine = new java.util.concurrent.CompletableFuture<Void>();
        var other = looking.putIfAbsent(key, mine);
        if (other != null) {
            if (!Patience.none()) try { other.get(WAIT, java.util.concurrent.TimeUnit.MILLISECONDS); }
            catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
            catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException late) { }
            return of(known, key, find);
        }
        try { return of(known, key, find); }
        finally { looking.remove(key, mine); mine.complete(null); }
    }
}
