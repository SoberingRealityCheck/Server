package io.github.pirut.chunks3test;

import com.google.gson.JsonObject;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;

/**
 * Flies the spectator back and forth along a line, holding a height above the ground, and notes frame times,
 * memory and how much terrain is held every ten seconds. An even number of legs ends where it began, so what
 * is held at the end can be compared with the start: memory that has only grown is a leak.
 */
final class Flight {
    private final double dx, dz, speed, above, x0, z0;
    private final int legs;
    private final long leg, start = System.nanoTime();
    private final Consumer<String> note;
    private final long before = settledHeap(), beforeRss = rss();
    private double y;
    private long lastFrame = System.nanoTime(), reported = start;
    private float[] times = new float[4096];
    private int count, from;

    Flight(JsonObject spec, Minecraft mc, Consumer<String> note) {
        double x = number(spec, "dx", 1), z = number(spec, "dz", 0), length = Math.hypot(x, z);
        dx = x / length;
        dz = z / length;
        speed = number(spec, "speed", 60);
        above = number(spec, "above", 150);
        legs = (int) number(spec, "legs", 2);
        leg = (long) (number(spec, "leg_s", 60) * 1e9);
        x0 = mc.player.getX();
        z0 = mc.player.getZ();
        y = mc.player.getY();
        this.note = note;
    }

    private static double number(JsonObject spec, String key, double otherwise) {
        return spec.has(key) ? spec.get(key).getAsDouble() : otherwise;
    }

    void frame() {
        long now = System.nanoTime();
        if (count == times.length) times = Arrays.copyOf(times, count * 2);
        times[count++] = (now - lastFrame) / 1e6F;
        lastFrame = now;
    }

    /** Moves on; true once the last leg is done. */
    boolean tick(Minecraft mc, IntegratedServer server) {
        long now = System.nanoTime(), flown = now - start;
        boolean done = flown >= leg * legs;
        long into = flown % (2 * leg);
        double way = done ? legs % 2 == 0 ? 0 : 1 : into < leg ? into / (double) leg : 2 - into / (double) leg;
        double along = way * speed * leg / 1e9, x = x0 + dx * along, z = z0 + dz * along;
        double ground = TestMod.ENGINE.surfaceY(server.getLevel(TestMod.DIMENSION), (int) Math.floor(x), (int) Math.floor(z));
        y += (ground + above - y) * 0.1;
        mc.player.setPos(x, y, z);
        mc.player.setDeltaMovement(dx * speed / 20 * (into < leg ? 1 : -1), 0, dz * speed / 20 * (into < leg ? 1 : -1));
        if (now - reported >= 10_000_000_000L || done) {
            var heap = Runtime.getRuntime();
            note.accept(String.format(Locale.ROOT, "fly %3d s at %.0f %.0f %.0f: %s, heap %d MB, direct %d MB, process %d MB, %s", flown / 1_000_000_000L,
                    x, y, z, frames(from, count), heap.totalMemory() - heap.freeMemory() >> 20, direct() >> 20, rss(), TestMod.ENGINE.clientProgress()));
            reported = now;
            from = count;
        }
        if (done) mc.player.setDeltaMovement(0, 0, 0);
        return done;
    }

    String summary() {
        return "flight " + frames(0, count) + ", heap after collection " + before + " MB before, " + settledHeap() + " MB after, process "
                + beforeRss + " MB before, " + rss() + " MB after";
    }

    private String frames(int from, int to) {
        if (to <= from) return "no frames";
        float[] sorted = Arrays.copyOfRange(times, from, to);
        double sum = 0;
        for (float time : sorted) sum += time;
        Arrays.sort(sorted);
        return String.format(Locale.ROOT, "%.1f fps, slowest 1%% %.0f ms, worst %.0f ms", sorted.length * 1000 / sum,
                sorted[(int) (sorted.length * 0.99)], sorted[sorted.length - 1]);
    }

    private static long settledHeap() {
        System.gc();
        System.gc();
        return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() >> 20;
    }

    private static long direct() {
        long sum = 0;
        for (BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) sum += pool.getMemoryUsed();
        return sum;
    }

    /** The whole process in MB, native memory included, or -1 where ps is missing. */
    private static long rss() {
        try {
            Process ps = new ProcessBuilder("ps", "-o", "rss=", "-p", Long.toString(ProcessHandle.current().pid())).start();
            return Long.parseLong(new String(ps.getInputStream().readAllBytes()).trim()) >> 10;
        } catch (Exception missing) {
            return -1;
        }
    }
}
