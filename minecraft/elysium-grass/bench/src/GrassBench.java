package dev.elysium.grass;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Test only, never in the pack. Twenty seconds after a world opens it goes
 * through the grass settings below, stands still, and writes the frame rate of
 * each to grass_bench.txt in the game folder. "off" runs first and last, so a
 * machine that slows down as it warms up shows.
 */
public final class GrassBench implements ClientModInitializer {
    private record Run(String name, float density, int distance, boolean steps) {}

    private static final List<Run> RUNS = List.of(
            new Run("off", 0F, 96, false),
            new Run("steps only", 0.0001F, 16, true),
            new Run("half density, 96 blocks", 0.5F, 96, true),
            new Run("normal, 64 blocks", 1F, 64, true),
            new Run("normal, 96 blocks", 1F, 96, true),
            new Run("normal, 144 blocks", 1F, 144, true),
            new Run("double density, 96 blocks", 2F, 96, true),
            new Run("off again", 0F, 96, false));
    private static final int SETTLE = Integer.getInteger("grass.bench.settle", 12) * 20, MEASURE = Integer.getInteger("grass.bench.measure", 15) * 20;

    private final List<String> lines = new ArrayList<>();
    private final List<Integer> fps = new ArrayList<>();
    private int tick = -400, run = -1, limit;
    private boolean vsync, done;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft mc) {
        if (done || mc.level == null || mc.player == null || ++tick < 0) return;
        if (run < 0) {
            limit = mc.options.framerateLimit().get();
            vsync = mc.options.enableVsync().get();
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            next(mc);
            return;
        }
        if (tick >= SETTLE && tick % 20 == 0) fps.add(mc.getFps());
        if (tick < SETTLE + MEASURE) return;
        fps.sort(null);
        lines.add(String.format("%-28s median %d fps, lowest %d, highest %d", RUNS.get(run).name, fps.get(fps.size() / 2), fps.getFirst(), fps.getLast()));
        next(mc);
    }

    private void next(Minecraft mc) {
        tick = 0;
        fps.clear();
        Settings s = new Settings();
        if (++run < RUNS.size()) {
            Run r = RUNS.get(run);
            s.density = r.density;
            s.distance = r.distance;
            s.steps = r.steps;
        } else {
            done = true;
            mc.options.framerateLimit().set(limit);
            mc.options.enableVsync().set(vsync);
            lines.addFirst("At " + mc.player.blockPosition().toShortString() + ", render distance " + mc.options.renderDistance().get() + ", window " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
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
    }
}
