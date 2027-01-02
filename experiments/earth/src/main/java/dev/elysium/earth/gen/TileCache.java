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
    private final ThreadLocal<Recent[]> last = ThreadLocal.withInitial(() -> new Recent[5 * 4]);
    /** What {@link Recent} holds once the value has left the map: a thread that is done with it must not keep it. */
    private static final Object GONE = new Object();

    private static final class Recent {
        final int level, tx, tz;
        Object value;
        Recent(Key key) { level = key.level; tx = key.tx; tz = key.tz; }
    }

    private static final class Made<T> extends CompletableFuture<T> {
        final Recent recent;
        Made(Key key) { recent = new Recent(key); }
    }

    /** Makes a value; null where there is none. */
    public interface Maker<T> { T make(int level, int tx, int tz); }

    private final Maker<T> maker;

    public TileCache(int kept) { this(kept, null); }

    /** With one maker for all: asking for what is at hand then makes no garbage. */
    public TileCache(int kept, Maker<T> maker) {
        this.maker = maker;
        map = new LinkedHashMap<>(kept * 2, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Key, CompletableFuture<T>> eldest) {
                if (size() <= kept || !eldest.getValue().isDone()) return false;
                ((Made<T>) eldest.getValue()).recent.value = GONE;
                return true;
            }
        };
    }

    public T get(int level, int tx, int tz) { return get(level, tx, tz, null); }

    @SuppressWarnings("unchecked") public T get(int level, int tx, int tz, java.util.function.Supplier<T> make) {
        Recent[] recent = last.get();
        int slot = level * 4 | tx & 1 | (tz & 1) << 1;
        Recent r = recent[slot];
        if (r != null && r.level == level && r.tx == tx && r.tz == tz) {
            Object known = r.value;
            if (known != GONE) return (T) known;
        }
        return find(level, tx, tz, make, recent, slot);
    }

    private T find(int level, int tx, int tz, java.util.function.Supplier<T> make, Recent[] recent, int slot) {
        Key key = new Key(level, tx, tz);
        CompletableFuture<T> future;
        Made<T> mine = null;
        synchronized (map) {
            future = map.get(key);
            if (future == null) map.put(key, future = mine = new Made<>(key));
        }
        if (mine != null) try {
            T value = make != null ? make.get() : maker.make(level, tx, tz);
            mine.recent.value = value;
            mine.complete(value);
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
        recent[slot] = ((Made<T>) future).recent;
        return value;
    }
}
