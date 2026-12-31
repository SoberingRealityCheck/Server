package dev.elysium.earth.gen;

import io.github.pirut.chunks3.util.DataWaits;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Something large that is made once, on a thread of its own, when first asked for. Whoever may wait for land ({@link Patience})
 * waits for it; the ticking server is told that it is {@link TileSource.Missing} and asks again on a later tick.
 */
final class Behind<T> {
    private static final long USUAL_MS = 60_000;

    private final String name;
    private final Supplier<T> make;
    private volatile CompletableFuture<T> made;

    Behind(String name, Supplier<T> make) { this.name = name; this.make = make; }

    T get() {
        CompletableFuture<T> there = made;
        if (there == null) there = start();
        try {
            return DataWaits.get(there, Patience.left(USUAL_MS), TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            throw new TileSource.Missing(name + " is still being made", late);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new TileSource.Missing("stopped", stopped);
        } catch (ExecutionException failure) {
            // Told anew, or a report shows how the maker got here and not who fell over it.
            if (failure.getCause() instanceof TileSource.Missing missing) throw new TileSource.Missing(missing.getMessage(), missing);
            throw new IllegalStateException("could not make " + name, failure.getCause());
        }
    }

    private synchronized CompletableFuture<T> start() {
        if (made != null) return made;
        CompletableFuture<T> mine = made = new CompletableFuture<>();
        Thread.ofPlatform().daemon().name("earth-making-" + name).start(() -> {
            try {
                mine.complete(make.get());
            } catch (Throwable failure) {
                // A tile on its way: the next to ask starts it again. Anything else stays wrong, and is told to all who ask.
                if (failure instanceof TileSource.Missing) made = null;
                mine.completeExceptionally(failure);
            }
        });
        return mine;
    }
}
