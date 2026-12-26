package dev.elysium.grass;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Test only, never in the pack. Twenty seconds after a world opens it goes
 * through the grass settings below, stands still, and writes the frame rate of
 * each to grass_bench.txt in the game folder. "off" runs first and last, so a
 * machine that slows down as it warms up shows.
 */
public final class GrassBench implements ClientModInitializer {
    private record Run(String name, float density, int distance, boolean steps, boolean wideFar, boolean taper, int stems, float closed, boolean shadows) {
        Run(String name, float density, int distance, boolean steps, boolean wideFar, boolean taper, int stems) {
            this(name, density, distance, steps, wideFar, taper, stems, 1F, true);
        }
    }

    private static final List<Run> ALL = List.of(
            new Run("off", 0F, 96, false, false, false, 0),
            new Run("as first shown", 1F, 96, true, false, false, 0),
            new Run("wide far blades", 1F, 96, true, true, false, 0),
            new Run("thin by distance", 1F, 96, true, false, true, 0),
            new Run("normal (both)", 1F, 96, true, true, true, 0),
            new Run("solid blades, 10", 1F, 96, true, true, true, 10),
            new Run("solid blades, 16", 1F, 96, true, true, true, 16),
            new Run("light", 0.5F, 64, true, true, true, 0),
            new Run("dense", 1.5F, 144, true, true, true, 0),
            new Run("off again", 0F, 96, false, false, false, 0));
    /** -Dgrass.bench.pairs=N: off, then each of the settings tried in turn, N times, so a machine that speeds up or slows down hides nothing. */
    private static final boolean COMMAND = Boolean.getBoolean("grass.bench.command");
    private static final int PAIRS = Integer.getInteger("grass.bench.pairs", 0);
    private static final String AT = System.getProperty("grass.bench.at");
    /**
     * "a few tufts" has the pieces to draw of the full grass and next to none of its pixels, so it shows what the drawing
     * itself costs. The second against the first shows what leaving grass out of the shadow map saves.
     */
    private static final List<Run> TRIED = List.of(
            new Run("thinned to 0.7, shadow map too", 1F, 96, true, true, true, 0, 0.7F, true),
            new Run("thinned to 0.7", 1F, 96, true, true, true, 0, 0.7F, false),
            new Run("thinned to 0.7, 64 blocks", 1F, 64, true, true, true, 0, 0.7F, false),
            new Run("a few tufts", 0.03F, 96, true, true, true, 0, 0.7F, false));
    private static final List<Run> RUNS = PAIRS == 0 ? ALL : new ArrayList<>();
    static {
        if (PAIRS > 0) {
            for (int i = 0; i < PAIRS; i++) {
                for (Run r : TRIED) {
                    RUNS.add(ALL.getFirst());
                    RUNS.add(r);
                }
            }
            RUNS.add(ALL.getFirst());
        }
    }
    private static final int SETTLE = Integer.getInteger("grass.bench.settle", 10) * 20, MEASURE = Integer.getInteger("grass.bench.measure", 12) * 20;

    private final List<String> lines = new ArrayList<>();
    private final List<Double> times = new ArrayList<>();
    private final List<Integer> fps = new ArrayList<>();
    private int tick = -400, run = -1, limit;
    private long frames, frames0, nanos0;
    private boolean vsync, done;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        LevelExtractionEvents.END_EXTRACTION.register(context -> frames++);
    }

    private void tick(Minecraft mc) {
        if (done || mc.level == null || mc.player == null) return;
        // "x y z yaw pitch": where to stand, for worlds saved elsewhere
        if (tick == -400 && AT != null) mc.player.connection.sendCommand("tp @s " + AT);
        if (++tick < 0) return;
        if (COMMAND) { // only try the /grass switch: twice, five seconds apart
            if (tick % 100 == 50) {
                mc.player.connection.sendCommand("grass");
                ElysiumGrass.LOG.info("BENCH command: on is now {}", ElysiumGrass.settings.on);
                done = tick > 100;
            }
            return;
        }
        if (run < 0) {
            limit = mc.options.framerateLimit().get();
            vsync = mc.options.enableVsync().get();
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            next(mc);
            return;
        }
        if (tick == SETTLE) {
            frames0 = frames;
            nanos0 = System.nanoTime();
        }
        if (tick >= SETTLE && tick % 20 == 0) fps.add(mc.getFps());
        if (tick < SETTLE + MEASURE) return;
        fps.sort(null);
        double ms = (System.nanoTime() - nanos0) / 1e6 / Math.max(1, frames - frames0);
        times.add(ms);
        long quads = GrassModel.QUADS.values().stream().mapToLong(Integer::longValue).sum(), blocks = Math.max(1, GrassModel.BLOCKS.sum()), tufted = GrassModel.QUADS.values().stream().filter(q -> q > 0).count();
        // Sodium keeps 20 bytes a vertex; Iris more, so this is the least it can be
        lines.add(String.format("%-22s %6.1f fps (%6.3f ms a frame), lowest %d, highest %d; %,d tuft quads on %,d blocks (%.1f builds each), at least %d MB; %.0f ms of chunk building in all, %.1f us a grass block",
                RUNS.get(run).name, 1000 / ms, ms, fps.getFirst(), fps.getLast(), quads, tufted, blocks / (double) Math.max(1, GrassModel.QUADS.size()), quads * 80 >> 20, GrassModel.NANOS.sum() / 1e6, GrassModel.NANOS.sum() / 1e3 / blocks));
        next(mc);
    }

    /** What one of the TRIED costs: each reading less the mean of the two off readings beside it. */
    private String paired(int which) {
        double[] cost = new double[PAIRS];
        double sum = 0, squares = 0, off = 0;
        for (int i = 0; i < PAIRS; i++) {
            int at = 2 * (TRIED.size() * i + which) + 1;
            double beside = 0.5 * (times.get(at - 1) + times.get(at + 1));
            cost[i] = times.get(at) - beside;
            sum += cost[i];
            off += beside;
        }
        double mean = sum / PAIRS;
        for (double c : cost) squares += (c - mean) * (c - mean);
        double error = PAIRS > 1 ? Math.sqrt(squares / (PAIRS - 1) / PAIRS) : Double.NaN;
        return String.format("grass costs, %s: %.3f ms a frame, give or take %.3f (standard error, %d pairs); off averages %.3f ms", TRIED.get(which).name, mean, error, PAIRS, off / PAIRS);
    }

    private void next(Minecraft mc) {
        tick = 0;
        fps.clear();
        GrassModel.counting = true;
        GrassModel.QUADS.clear();
        GrassModel.BLOCKS.reset();
        GrassModel.NANOS.reset();
        Settings s = new Settings();
        s.region = ElysiumGrass.settings.region;
        if (++run < RUNS.size()) {
            Run r = RUNS.get(run);
            s.density = r.density;
            s.distance = r.distance;
            s.steps = r.steps;
            s.wideFar = r.wideFar;
            s.taper = r.taper;
            s.plants = r.taper;
            s.stems = r.stems;
            s.closed = r.closed;
            s.shadows = r.shadows;
        } else {
            done = true;
            for (int i = 0; PAIRS > 0 && i < TRIED.size(); i++) lines.add(paired(i));
            mc.options.framerateLimit().set(limit);
            mc.options.enableVsync().set(vsync);
            lines.addFirst("At " + mc.player.blockPosition().toShortString() + ", render distance " + mc.options.renderDistance().get() + ", focused " + mc.isWindowActive() + ", vsync " + vsync + " and limit " + limit + " lifted, window " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
            Path out = FabricLoader.getInstance().getGameDir().resolve("grass_bench.txt");
            try {
                Files.write(out, lines);
            } catch (IOException e) {
                ElysiumGrass.LOG.error("could not write {}", out, e);
            }
            lines.forEach(l -> ElysiumGrass.LOG.info("BENCH {}", l));
        }
        ElysiumGrass.settings = s;
        mc.levelExtractor.allChanged();
        Rings.rebuild(mc); // the 1:1 world's cubes, which that does not reach
    }
}
