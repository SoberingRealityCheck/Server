package dev.elysium.soundscape;

/**
 * Keeps music going where the game would drop it. The game queues only four seconds of a streamed sound and tops that up
 * from the main thread, so a longer standstill (shaders compiling) runs the queue dry, and a dry sound counts as finished.
 * A resource reload stops every sound outright.
 *
 * <p>So: the sound thread tops up the queues itself while the main thread is away, a queue that still ran dry starts
 * again, and a resource reload leaves music and jukebox discs alone. A change of audio device still restarts everything.
 */
public final class SteadyMusic {
    /** How long the main thread may be away before the sound thread steps in. Well under the four seconds queued. */
    public static final long AWAY_NANOS = 1_000_000_000L;
    public static final long LOOK_NANOS = 500_000_000L;

    private SteadyMusic() {}

    public interface Idler {
        void elysium$whenIdle(Runnable task);
    }

    public interface Reloadable {
        /** Reload without touching music. False if no music plays: then the game's own reload does the job. */
        boolean elysium$reloadAroundMusic();
    }

    public interface Channels {
        /** Ends every sound except those of the given handles. Runs on the sound thread. */
        void elysium$releaseAllBut(java.util.Set<?> kept);
    }
}
