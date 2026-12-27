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
}
