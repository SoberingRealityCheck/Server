package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * -Delysium.earth.survey=PLACES.json;OUT.jsonl: generates the ground of a small patch at each [name, x, z] and writes what
 * stands there, one line a place, so that every ecoregion can be checked in one run (tools/survey.py reads it).
 */
final class Survey {
    private static final int SIDE = 5;

    /** -Delysium.earth.map: the pictures of {@link MapPicture}, separated by semicolons. */
    static void maps(MinecraftServer server, String set) throws IOException {
        for (ServerLevel level : server.getAllLevels())
            if (CubicLevel.of(level) instanceof ServerCubeWorld world && world.generator() instanceof EarthGenerator gen)
                for (String one : set.split(";")) MapPicture.draw(gen, one);
    }

    static void run(MinecraftServer server, String set) throws IOException {
        String[] files = set.split(";");
        JsonArray places = JsonParser.parseString(Files.readString(Path.of(files[0]))).getAsJsonArray();
        for (ServerLevel level : server.getAllLevels()) {
            if (!(CubicLevel.of(level) instanceof ServerCubeWorld world) || !(world.generator() instanceof EarthGenerator gen)) continue;
            String[] lines = new String[places.size()];
            AtomicInteger done = new AtomicInteger();
            IntStream.range(0, places.size()).parallel().forEach(i -> {
                JsonArray p = places.get(i).getAsJsonArray();
                JsonObject out;
                try {
                    out = whole(gen, p.get(1).getAsInt(), p.get(2).getAsInt());
                } catch (RuntimeException failure) {
                    failure.printStackTrace();
                    out = new JsonObject();
                    StackTraceElement at = failure.getStackTrace().length > 0 ? failure.getStackTrace()[0] : null;
                    out.addProperty("error", failure + " at " + at);
                }
                out.add("place", p.get(0));
                lines[i] = out.toString();
                if (done.incrementAndGet() % 20 == 0) System.out.println("[earth] surveyed " + done.get() + " of " + places.size());
            });
            Files.write(Path.of(files[1]), List.of(lines));
        }
    }

    /** Asks again while tiles are on their way, as the engine does. */
    private static JsonObject whole(EarthGenerator gen, int x, int z) {
        for (int asked = 1; ; asked++) try {
            JsonObject out = patch(gen, x, z);
            out.addProperty("asked", asked);
            return out;
        } catch (RuntimeException failure) {
            if (!gen.missingData(failure) || asked > 200) throw failure;
        }
    }

    private static JsonObject patch(EarthGenerator gen, int x, int z) {
        JsonObject out = new JsonObject();
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, wet = 0;
        Map<String, Integer> biomes = new TreeMap<>(), tops = new TreeMap<>(), plants = new TreeMap<>(), crowns = new TreeMap<>(), rock = new TreeMap<>();
        boolean[] shade = new boolean[256 * SIDE * SIDE];
        for (int i = 0; i < SIDE * SIDE; i++) {
            int cx = (x >> 4) + i % SIDE, cz = (z >> 4) + i / SIDE;
            int bottom = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
            int[] ground = new int[256], water = new int[256];
            for (int c = 0; c < 256; c++) {
                int bx = (cx << 4) + (c & 15), bz = (cz << 4) + (c >> 4);
                ground[c] = gen.surfaceY(bx, bz); water[c] = gen.waterY(bx, bz);
                bottom = Math.min(bottom, ground[c]); top = Math.max(top, ground[c]);
                if (water[c] >= ground[c]) wet++;
            }
            low = Math.min(low, bottom); high = Math.max(high, top);
            count(biomes, gen.biome((cx << 4) + 8, ground[136], (cz << 4) + 8).unwrapKey().map(k -> k.identifier().toString()).orElse("?"));
            for (int cy = top + 40 >> 4; cy >= bottom - 12 >> 4; cy--) {
                LevelChunkSection section = gen.generate(cx, cy, cz, new ArrayList<>(), new ArrayList<>());
                if (section.hasOnlyAir()) continue;
                for (int b = 0; b < 4096; b++) {
                    BlockState state = section.getBlockState(b & 15, b >> 8, b >> 4 & 15);
                    if (state.isAir()) continue;
                    int c = b & 255, depth = ground[c] - ((cy << 4) + (b >> 8));
                    String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().replace("minecraft:", "");
                    if (depth == 0 && water[c] < ground[c]) count(tops, name);
                    else if (depth >= 5 && depth < 12) count(rock, name);
                    else if (depth < 0) {
                        if (state.getBlock() instanceof LeavesBlock) { shade[i * 256 + c] = true; count(crowns, name); }
                        else if (state.is(BlockTags.LOGS)) count(crowns, name);
                        else if (state.getFluidState().isEmpty()) count(plants, name);
                    }
                }
            }
        }
        if (Boolean.getBoolean("elysium.earth.features")) {
            var steps = gen.biome(x + 40, gen.surfaceY(x + 40, z + 40), z + 40).value().getGenerationSettings().features();
            JsonArray names = new JsonArray();
            for (int step : new int[]{2, 9}) if (steps.size() > step) steps.get(step).forEach(f -> names.add(f.unwrapKey().map(k -> k.identifier().toString()).orElse("?")));
            out.add("features", names);
        }
        int shaded = 0;
        for (boolean s : shade) if (s) shaded++;
        int cells = shade.length, mx = x + SIDE * 8, mz = z + SIDE * 8;
        out.addProperty("at", gen.describe(new BlockPos(mx, gen.surfaceY(mx, mz), mz)));
        out.addProperty("low", low); out.addProperty("high", high);
        out.addProperty("wet", share(wet, cells)); out.addProperty("shade", share(shaded, cells));
        out.addProperty("real_trees", gen.realTrees(x, z, SIDE * 16));
        out.add("biomes", json(biomes, SIDE * SIDE)); out.add("top", json(tops, cells)); out.add("rock", json(rock, 7 * cells));
        out.add("plants", json(plants, cells)); out.add("crowns", json(crowns, cells));
        return out;
    }

    private static void count(Map<String, Integer> to, String name) { to.merge(name, 1, Integer::sum); }
    private static double share(int n, int all) { return Math.round(10000.0 * n / all) / 10000.0; }
    private static JsonObject json(Map<String, Integer> counts, int all) {
        JsonObject o = new JsonObject();
        counts.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(16).forEach(e -> o.addProperty(e.getKey(), share(e.getValue(), all)));
        return o;
    }
}
