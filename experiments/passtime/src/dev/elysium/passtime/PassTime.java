package dev.elysium.passtime;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.lwjgl.opengl.GL11C;

/**
 * Times every pass of a frame by waiting for the GPU (glFinish) wherever one begins or ends. Waiting removes the overlap
 * between passes and between CPU and GPU, so the sum is longer than a normal frame: compare passes with each other,
 * and confirm a saving with ordinary frame times.
 *
 * Set the system property elysium.passtime to a file to time elysium.passtime.frames frames (120) and write the table
 * there; it is unset when done. Chunks3's test mod can set it in a running game (a job's "props").
 */
public final class PassTime {
    private static final class Row { double cpu, gpu; int calls; }

    private static boolean on;
    private static String file;
    private static int skip, left;
    private static long last, frameStart;
    private static double whole;
    private static int frames;
    private static String label = "start";
    private static final ArrayDeque<String> outer = new ArrayDeque<>();
    private static Map<String, Row> rows = new LinkedHashMap<>();

    private PassTime() {}

    /** Charges what ran since the last boundary to the current label: the CPU's part, then the wait for the GPU. */
    private static void close() {
        long now = System.nanoTime();
        GL11C.glFinish();
        long done = System.nanoTime();
        Row row = rows.computeIfAbsent(label, k -> new Row());
        row.cpu += (now - last) / 1e6;
        row.gpu += (done - now) / 1e6;
        row.calls++;
        last = done;
    }

    public static void mark(String next) {
        if (!on || next.equals(label)) return;
        close();
        label = next;
    }

    public static void push(String next) {
        if (!on) return;
        close();
        outer.push(label);
        label = next;
    }

    public static void pop() {
        if (!on) return;
        close();
        label = outer.isEmpty() ? "after groups" : outer.pop();
    }

    public static void frameBegin() {
        SlowFrames.begin();
        Walk.begin();
        if (!on) {
            file = System.getProperty("elysium.passtime");
            if (file == null || file.isEmpty()) return;
            on = true;
            skip = 10;
            left = Integer.getInteger("elysium.passtime.frames", 120);
        }
        if (skip > 0) skip--;
        else if (skip == 0) {
            skip = -1;
            rows = new LinkedHashMap<>();
            whole = 0;
            frames = 0;
        }
        GL11C.glFinish();
        outer.clear();
        label = "frame start";
        last = frameStart = System.nanoTime();
    }

    public static void frameEnd() {
        Walk.end();
        if (!on) return;
        close();
        whole += (last - frameStart) / 1e6;
        frames++;
        if (skip < 0 && --left <= 0) write();
    }

    private static void write() {
        on = false;
        System.clearProperty("elysium.passtime");
        List<Map.Entry<String, Row>> all = new ArrayList<>(rows.entrySet());
        all.sort((a, b) -> Double.compare(b.getValue().gpu + b.getValue().cpu, a.getValue().gpu + a.getValue().cpu));
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT,
                "%d frames, %.3f ms a frame with waits%n%8s %8s %6s  pass (ms a frame)%n", frames, whole / frames, "gpu", "cpu", "calls"));
        for (var row : all) out.append(String.format(Locale.ROOT, "%8.3f %8.3f %6.1f  %s%n", row.getValue().gpu / frames,
                row.getValue().cpu / frames, (double) row.getValue().calls / frames, row.getKey()));
        try {
            Files.writeString(Path.of(file), out);
        } catch (Exception failure) {
            failure.printStackTrace();
        }
    }
}
