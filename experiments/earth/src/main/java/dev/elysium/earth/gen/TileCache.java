package dev.elysium.earth.gen;

import io.github.pirut.chunks3.util.DataWaits;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Values kept by tile, least recently used first out; each is made once, by the first thread that wants it. */
public final class TileCache<T> {
    private record Key(int level, int tx, int tz) {}
    private final Map<Key, CompletableFuture<T>> map;
    /** The last value each thread read: neighbouring questions mostly want the same tile. */
    private final ThreadLocal<Object[]> last = ThreadLocal.withInitial(() -> new Object[5 * 8]);

    public TileCache(int kept) {
        map = new LinkedHashMap<>(kept * 2, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Key, CompletableFuture<T>> eldest) { return size() > kept && eldest.getValue().isDone(); }
        };
    }

    @SuppressWarnings("unchecked") public T get(int level, int tx, int tz, java.util.function.Supplier<T> make) {
        Object[] recent = last.get();
        int slot = (level * 4 | tx & 1 | (tz & 1) << 1) * 2;
        if (recent[slot] instanceof Key k && k.level == level && k.tx == tx && k.tz == tz) return (T) recent[slot + 1];
        Key key = new Key(level, tx, tz);
        CompletableFuture<T> future, mine = null;
        synchronized (map) {
            future = map.get(key);
            if (future == null) map.put(key, future = mine = new CompletableFuture<>());
        }
        if (mine != null) try {
            mine.complete(make.get());
        } catch (Throwable failure) {
            synchronized (map) { map.remove(key); }
            mine.completeExceptionally(failure);
        }
        T value;
        try {
            // Another thread is at it, perhaps for a second or more; one that may not wait asks again later.
            if (mine == null && Patience.none() && !future.isDone()) throw new TileSource.Missing("tile " + level + "/" + tx + "_" + tz + " is being read", null);
            value = DataWaits.join(future);
        } catch (CompletionException failure) {
            // Another thread's failure is told anew, or a report shows how that thread got here and not who fell over it.
            if (mine == null && failure.getCause() instanceof TileSource.Missing missing) throw new TileSource.Missing(missing.getMessage(), missing);
            throw failure.getCause() instanceof RuntimeException cause ? cause : failure;
        }
        recent[slot] = key; recent[slot + 1] = value;
        return value;
    }
}
