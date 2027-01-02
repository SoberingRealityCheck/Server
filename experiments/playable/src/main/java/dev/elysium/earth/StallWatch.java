package dev.elysium.earth;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/**
 * Says in the log what the server thread is doing when no tick has begun for 2 s (-Delysium.stall.ms), and again after 4, 8,
 * 16 s and so on. "Can't keep up" only comes afterwards, when the cause is gone.
 */
public final class StallWatch extends Thread {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long FIRST = Math.max(10, Long.getLong("elysium.stall.ms", 2000));
    private static final int DEEP = 60;
    private static StallWatch watch;

    private final Thread server;
    private volatile long began = System.nanoTime();

    private StallWatch(Thread server) {
        super("Stall watch");
        this.server = server;
        setDaemon(true);
    }

    /** A tick begins; called on the server's thread. */
    public static void tick() {
        if (watch == null || watch.server != Thread.currentThread()) {
            watch = new StallWatch(Thread.currentThread());
            watch.start();
        }
        watch.began = System.nanoTime();
    }

    @Override public void run() {
        long seen = began, next = FIRST;
        while (server.isAlive()) {
            try { sleep(Math.min(250, FIRST)); } catch (InterruptedException stopped) { return; }
            long now = began, passed = (System.nanoTime() - now) / 1_000_000;
            if (now != seen) { seen = now; next = FIRST; }
            if (passed < next) continue;
            while (next <= passed) next *= 2;
            StackTraceElement[] stack = server.getStackTrace();
            if (began != now || stack.length == 0) continue; // it went on meanwhile
            StringBuilder told = new StringBuilder();
            for (int i = 0; i < Math.min(DEEP, stack.length); i++) told.append("\n\tat ").append(stack[i]);
            LOGGER.warn("Earth: the server has stood still for {} ms, in{}", passed, told);
        }
    }
}
