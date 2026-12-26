package dev.elysium.earth;

import io.github.pirut.chunks3.gen.CubeGenerator;
import java.util.function.Supplier;

/**
 * Questions about land whose tiles may still be on their way from the tile service: the generator throws then, and a
 * throw on the server thread would stop the game.
 */
public final class Land {
    /** Longest wait for land that something must stand on, in milliseconds. */
    private static final long PATIENCE = 60_000;

    private Land() {}

    /** The answer, or {@code otherwise} while the land is not here. Does not wait longer than the generator itself. */
    public static <T> T or(CubeGenerator generator, Supplier<T> question, T otherwise) {
        try {
            return question.get();
        } catch (RuntimeException failure) {
            if (generator.missingData(failure)) return otherwise;
            throw failure;
        }
    }

    /** The answer, asking again until the land is here. Gives up with the generator's own complaint. */
    public static <T> T await(CubeGenerator generator, Supplier<T> question) {
        long until = System.currentTimeMillis() + PATIENCE;
        while (true) {
            try {
                return question.get();
            } catch (RuntimeException failure) {
                if (!generator.missingData(failure) || System.currentTimeMillis() > until) throw failure;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(stop);
            }
        }
    }
}
