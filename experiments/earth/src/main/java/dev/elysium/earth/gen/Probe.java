package dev.elysium.earth.gen;

import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.far.Far;
import io.github.pirut.chunks3.gen.CubeGenerator;
import io.github.pirut.chunks3.gen.FarColumn;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * -Delysium.earth.probe=x,z[;x,z...]: on the first tick, generates a patch of cube columns, 6 x 6 or -Delysium.earth.probe.size, at each place from the
 * tree tops to 400 blocks down, prints what it is made of by depth and how long that and the far view take, and stops.
 *
 * <p>-Delysium.earth.visit=x,z[;x,z...]: makes every column of the far view a player at each place would see, as a first visit
 * does. With tiles from a web service its log then tells what a visit fetches.
 */
public final class Probe implements ModInitializer {
    @Override public void onInitialize() {
        String at = System.getProperty("elysium.earth.probe"), survey = System.getProperty("elysium.earth.survey"), map = System.getProperty("elysium.earth.map"), floating = System.getProperty("elysium.earth.floating"), joins = System.getProperty("elysium.earth.joins"), visit = System.getProperty("elysium.earth.visit");
        if (at == null && survey == null && map == null && floating == null && joins == null && visit == null) return;
        boolean[] done = new boolean[1];
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (done[0]) return;
            done[0] = true;
            try {
                if (map != null) Survey.maps(server, map);
                if (survey != null) Survey.run(server, survey);
                if (floating != null) Floating.run(server, floating);
                if (joins != null) Joins.run(server, joins);
                // Here the server's own thread may wait for map data, which it otherwise never does.
                if (visit != null) for (String place : visit.split(";")) Patience.during(false, () -> { visit(server, place); return null; });
                if (at != null) for (String place : at.split(";")) for (int pass = 0; pass < 2; pass++) probe(server, place, pass);
            } catch (RuntimeException | java.io.IOException failure) {
                failure.printStackTrace();
            }
            server.halt(false);
        });
    }

    private static void probe(MinecraftServer server, String place, int pass) {
        String[] p = place.split(",");
        // The second pass, on fresh ground beside the first, times warm code.
        int x = Integer.parseInt(p[0]) + pass * 512, z = Integer.parseInt(p[1]), n = Integer.getInteger("elysium.earth.probe.size", 6);
        for (ServerLevel level : server.getAllLevels()) {
            if (!(CubicLevel.of(level) instanceof ServerCubeWorld world) || !(world.generator() instanceof EarthGenerator)) continue;
            CubeGenerator gen = world.generator();
            say("probe " + gen.describe(new net.minecraft.core.BlockPos(x, gen.surfaceY(x, z), z)) + ", biome " + gen.biome(x, gen.surfaceY(x, z), z).unwrapKey().map(Object::toString).orElse("?"));
            Map<String, TreeMap<String, Integer>> bands = new TreeMap<>();
            long start = System.nanoTime(), cubes = 0;
            for (int i = 0; i < n * n; i++) {
                int cx = (x >> 4) + i % n, cz = (z >> 4) + i / n, top = gen.surfaceY((cx << 4) + 8, (cz << 4) + 8);
                for (int cy = top + 48 >> 4; cy >= top - 400 >> 4; cy--, cubes++) {
                    LevelChunkSection section = gen.generate(cx, cy, cz, new java.util.ArrayList<>(), new java.util.ArrayList<>());
                    if (section.hasOnlyAir()) continue;
                    for (int b = 0; b < 4096; b++) {
                        BlockState state = section.getBlockState(b & 15, b >> 8, b >> 4 & 15);
                        int depth = gen.surfaceY((cx << 4) + (b & 15), (cz << 4) + (b >> 4 & 15)) - ((cy << 4) + (b >> 8));
                        if (depth < 0 && state.isAir()) continue;
                        String band = depth < 0 ? "0 above" : depth == 0 ? "1 surface" : depth < 4 ? "2 soil" : depth < 40 ? "3 to 40" : depth < 150 ? "4 to 150" : "5 to 400";
                        bands.computeIfAbsent(band, k -> new TreeMap<>()).merge(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().replace("minecraft:", ""), 1, Integer::sum);
                    }
                }
            }
            double ms = (System.nanoTime() - start) / 1e6;
            say(String.format("cubes: %d in %.0f ms, %.2f ms a cube, %.1f ms a column", cubes, ms, ms / cubes, ms / (n * n)));
            for (var band : bands.entrySet()) {
                int all = band.getValue().values().stream().mapToInt(Integer::intValue).sum();
                StringBuilder line = new StringBuilder(band.getKey()).append(':');
                band.getValue().entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(26)
                        .forEach(e -> line.append(String.format(" %s %.2f%%", e.getKey(), 100.0 * e.getValue() / all)));
                say(line.toString());
            }
            for (int far = 1; far <= 8; far++) {
                int width = 16 << far, count = far < 3 ? 9 : 36;
                start = System.nanoTime();
                for (int i = 0; i < count; i++) gen.farColumn(far, Math.floorDiv(x, width) + i % 6 + 3, Math.floorDiv(z, width) + i / 6 + 3, new FarColumn());
                say(String.format("far level %d: %.2f ms a column", far, (System.nanoTime() - start) / 1e6 / count));
            }
        }
    }

    private static void visit(MinecraftServer server, String place) {
        String[] p = place.split(",");
        int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
        for (ServerLevel level : server.getAllLevels()) {
            if (!(CubicLevel.of(level) instanceof ServerCubeWorld world) || !(world.generator() instanceof EarthGenerator)) continue;
            CubeGenerator gen = world.generator();
            // Coarse levels first, as the far view asks for them.
            for (int far = Far.MAX_LEVEL; far >= Far.MIN_LEVEL; far--) {
                int width = 16 << far, side = 2 * Far.OUTER, level0 = far;
                long start = System.nanoTime();
                IntStream.range(0, side * side).parallel().forEach(i -> {
                    int cx = Math.floorDiv(x, width) - Far.OUTER + i % side, cz = Math.floorDiv(z, width) - Far.OUTER + i / side;
                    // A tile still on its way: ask again, as the engine does.
                    for (int tries = 0; ; tries++) try { gen.farColumn(level0, cx, cz, new FarColumn()); return; }
                    catch (RuntimeException failure) { if (!gen.missingData(failure) || tries > 200) throw failure; }
                });
                say(String.format("visit %s far level %d: %d columns in %.1f s", place, far, side * side, (System.nanoTime() - start) / 1e9));
            }
        }
    }

    private static void say(String line) { System.out.println("[earth] " + line); }
}
