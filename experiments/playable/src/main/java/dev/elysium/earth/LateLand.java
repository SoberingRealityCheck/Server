package dev.elysium.earth;

import com.mojang.logging.LogUtils;
import dev.elysium.earth.gen.Patience;
import dev.elysium.earth.gen.TileSource;
import org.slf4j.Logger;

/**
 * Ticks near land whose tiles are not here yet. Any mod's tick may ask the generator about it and get an exception for an
 * answer, which would stop the server: that part of the tick is skipped instead, and comes round again.
 */
public final class LateLand {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long QUIET_NANOS = 10_000_000_000L;
    private static long told = System.nanoTime() - QUIET_NANOS;
    private static int skipped;

    private LateLand() {}

    /** Runs a part of a tick without waiting for tiles, up to where it needs one that is missing. */
    public static void tick(Runnable part) {
        try {
            Patience.during(true, () -> { part.run(); return null; });
        } catch (RuntimeException failure) {
            if (!late(failure)) throw failure;
            skipped++;
            if (System.nanoTime() - told < QUIET_NANOS) return;
            told = System.nanoTime();
            LOGGER.warn("Earth: part of a tick was left out, as its land is not here yet ({} so far)", skipped, failure);
        }
    }

    private static boolean late(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) if (t instanceof TileSource.Missing) return true;
        return false;
    }
}
