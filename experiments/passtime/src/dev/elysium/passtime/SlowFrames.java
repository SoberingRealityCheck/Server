package dev.elysium.passtime;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds what the slowest frames spend their time on. It reads the render thread's stack about every millisecond without
 * waiting for the GPU, then compares the slow frames (over 1.5 times the median) with the rest: for each method, how many
 * milliseconds a frame it was on the stack in each. A method that waits for the GPU or a lock shows up as itself.
 *
 * Set the system property elysium.slowframes to a file to watch elysium.slowframes.seconds seconds (20) and write the
 * report there; it is unset when done. The frame times themselves go beside it in FILE.csv.
 */
public final class SlowFrames {
    private record Sample(int frame, StackTraceElement[] stack) {}

    private static volatile boolean on;
    private static volatile int frame;
    private static String file;
    private static long began, last;
    private static final List<long[]> frames = new ArrayList<>();
    private static List<Sample> samples = new ArrayList<>();
    private static Thread sampler;

    private SlowFrames() {}

    /** Time spent collecting garbage, by every collector; the JVM counts it in whole milliseconds. */
    private static long collecting() {
        long sum = 0;
        for (var gc : ManagementFactory.getGarbageCollectorMXBeans()) sum += Math.max(0, gc.getCollectionTime());
        return sum;
    }

    private static long gcBefore;

    static void begin() {
        long now = System.nanoTime();
        if (!on) {
            file = System.getProperty("elysium.slowframes");
            if (file == null || file.isEmpty()) return;
            frames.clear();
            samples = new ArrayList<>();
            frame = 0;
            began = last = now;
            gcBefore = collecting();
            on = true;
            Thread render = Thread.currentThread();
            sampler = new Thread(() -> sample(render), "Slow frame sampler");
            sampler.setDaemon(true);
            sampler.start();
            return;
        }
        long gc = collecting();
        frames.add(new long[] {now - last, gc - gcBefore});
        gcBefore = gc;
        last = now;
        frame++;
        if (now - began < Integer.getInteger("elysium.slowframes.seconds", 20) * 1_000_000_000L) return;
        on = false;
        System.clearProperty("elysium.slowframes");
        try {
            sampler.join();
            report();
        } catch (Exception failure) { failure.printStackTrace(); }
    }

    private static void sample(Thread render) {
        List<Sample> out = samples;
        while (on) {
            StackTraceElement[] stack = render.getStackTrace();
            out.add(new Sample(frame, stack));
            try { Thread.sleep(1); } catch (InterruptedException stop) { return; }
        }
    }

    private static void report() throws java.io.IOException {
        int count = frames.size();
        if (count < 10) return;
        long[] sorted = frames.stream().mapToLong(f -> f[0]).sorted().toArray();
        long median = sorted[count / 2], limit = median * 3 / 2;
        int[] taken = new int[count];
        for (Sample s : samples) if (s.frame < count) taken[s.frame]++;
        // Per method, milliseconds in slow and in other frames: each sample stands for its share of its own frame.
        Map<String, double[]> methods = new HashMap<>();
        Map<Integer, Map<String, Double>> own = new HashMap<>();
        for (Sample s : samples) {
            if (s.frame >= count) continue;
            boolean slow = frames.get(s.frame)[0] > limit;
            double ms = frames.get(s.frame)[0] / 1e6 / taken[s.frame];
            Set<String> seen = new HashSet<>();
            for (StackTraceElement e : s.stack) {
                String name = e.getClassName() + "." + e.getMethodName();
                if (!seen.add(name)) continue;
                methods.computeIfAbsent(name, k -> new double[2])[slow ? 0 : 1] += ms;
                if (slow) own.computeIfAbsent(s.frame, k -> new HashMap<>()).merge(name, ms, Double::sum);
            }
        }
        int slow = 0;
        for (long[] f : frames) if (f[0] > limit) slow++;
        int others = count - slow, slowFrames = Math.max(1, slow);
        StringBuilder out = new StringBuilder();
        out.append(String.format(Locale.ROOT, "%d frames, median %.1f ms, 99th percentile %.1f, worst %.1f; %d slow ones over %.1f ms; %d samples%n%n",
                count, median / 1e6, sorted[(int) (count * 0.99)] / 1e6, sorted[count - 1] / 1e6, slow, limit / 1e6, samples.size()));
        out.append("Methods by extra time in slow frames, ms a frame: slow, others\n");
        methods.entrySet().stream()
                .sorted((a, b) -> Double.compare(extra(b.getValue(), slowFrames, others), extra(a.getValue(), slowFrames, others))).limit(90)
                .forEach(e -> out.append(String.format(Locale.ROOT, "%7.2f %7.2f  %s%n", e.getValue()[0] / slowFrames, e.getValue()[1] / others, e.getKey())));
        out.append("\nThe 25 slowest frames: number, second, ms, garbage collection ms, then their deepest methods over a quarter of the frame\n");
        long at = 0;
        List<double[]> list = new ArrayList<>();
        for (int i = 0; i < count; i++) { list.add(new double[] {i, at / 1e9, frames.get(i)[0] / 1e6, frames.get(i)[1]}); at += frames.get(i)[0]; }
        list.sort((a, b) -> Double.compare(b[2], a[2]));
        for (double[] f : list.subList(0, Math.min(25, count))) {
            out.append(String.format(Locale.ROOT, "%5d %6.1f %7.1f %4.0f ", (int) f[0], f[1], f[2], f[3]));
            Map<String, Double> in = own.getOrDefault((int) f[0], Map.of());
            in.entrySet().stream().filter(e -> e.getValue() > f[2] / 4).sorted(Map.Entry.comparingByValue()).limit(6)
                    .forEach(e -> out.append(String.format(Locale.ROOT, " %s %.0f;", brief(e.getKey()), e.getValue())));
            out.append('\n');
        }
        Files.writeString(Path.of(file), out);
        StringBuilder csv = new StringBuilder("ms,gc_ms\n");
        for (long[] f : frames) csv.append(String.format(Locale.ROOT, "%.3f,%d%n", f[0] / 1e6, f[1]));
        Files.writeString(Path.of(file + ".csv"), csv);
        System.out.println("[slowframes] wrote " + file);
        samples = new ArrayList<>();
    }

    private static double extra(double[] ms, int slow, int others) { return ms[0] / slow - ms[1] / Math.max(1, others); }

    private static String brief(String name) {
        String[] parts = name.split("\\.");
        return parts.length < 2 ? name : parts[parts.length - 2] + "." + parts[parts.length - 1];
    }
}
