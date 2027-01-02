package dev.elysium.earth.gen;

import io.github.pirut.chunks3.ServerCubeWorld;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * -Delysium.earth.joins=deep;FOLDER;EVERY: the rock far under visited land, which is not in the save and is made again at each
 * visit, for comparing two builds (tools/deep.py). The audit looks only at the saved cubes about the ground. Writes
 * notes.txt (how many columns were visited, and how many of them are kept from silver) and, for every so manieth visited column and for both
 * sides of its edge at places, blocks.bin: x, z, visited, lowest cube, number of cubes, then the block state numbers of those cubes.
 */
final class Deep {
    /** From the ground band down to well past where vanilla's world ends under a valley floor. */
    private static final int CUBES = 20;
    private static final int BESIDE = 6;

    static void run(ServerCubeWorld world, EarthGenerator gen, Path out, int every) throws IOException {
        Files.createDirectories(out);
        var visited = world.explored().visited();
        Set<Long> known = new HashSet<>();
        for (var v : visited) known.add(key(v.x(), v.z()));
        List<String> notes = new ArrayList<>();
        notes.add("visited " + visited.size());
        notes.add("kept from silver " + visited.stream().filter(v -> world.explored().older("deep silver", v.x(), v.z())).count());
        Files.write(out.resolve("notes.txt"), notes);
        List<String> names = new ArrayList<>();
        Block.BLOCK_STATE_REGISTRY.forEach(state -> names.add(Block.getId(state) + " " + state));
        Files.write(out.resolve("states.txt"), names);

        visited.sort(java.util.Comparator.comparingInt((io.github.pirut.chunks3.gen.Explored.Visited v) -> v.x()).thenComparingInt(v -> v.z()));
        List<int[]> columns = new ArrayList<>();
        for (int i = 0; i < visited.size(); i += every) columns.add(new int[]{visited.get(i).x(), visited.get(i).z(), 1});
        // Both sides of the edge, where veins cross.
        int edges = 0;
        for (var v : visited) for (int side = 0; side < 4; side++) {
            int x = v.x() + (side == 0 ? 1 : side == 1 ? -1 : 0), z = v.z() + (side == 2 ? 1 : side == 3 ? -1 : 0);
            if (known.contains(key(x, z)) || edges++ % Math.max(1, every / 8) != 0) continue;
            columns.add(new int[]{v.x(), v.z(), 1});
            columns.add(new int[]{x, z, 0});
        }
        try (DataOutputStream file = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(out.resolve("blocks.bin"))))) {
            int batch = 64;
            for (int from = 0; from < columns.size(); from += batch) {
                int first = from;
                byte[][] made = IntStream.range(from, Math.min(columns.size(), from + batch)).parallel().mapToObj(i -> {
                    for (int tries = 0; ; tries++) {
                        try { return blocks(gen, columns.get(i)); }
                        catch (RuntimeException failure) {
                            if (!gen.missingData(failure) || tries > 200) throw failure;
                            try { Thread.sleep(1000); } catch (InterruptedException stop) { throw new RuntimeException(stop); }
                        }
                    }
                }).toArray(byte[][]::new);
                for (byte[] each : made) file.write(each);
                System.out.printf("[earth] deep: %d of %d columns%n", first + made.length, columns.size());
            }
        }
    }

    private static byte[] blocks(EarthGenerator gen, int[] column) {
        // From the cube of the highest ground down: an ore may show at the surface.
        int top = IntStream.range(0, 256).map(i -> gen.surfaceY((column[0] << 4) + (i & 15), (column[1] << 4) + (i >> 4))).max().getAsInt() >> 4, low = top - CUBES + 1;
        var out = java.nio.ByteBuffer.allocate(20 + CUBES * 16384);
        out.putInt(column[0]).putInt(column[1]).putInt(column[2]).putInt(low).putInt(CUBES);
        for (int y = low; y <= top; y++) {
            LevelChunkSection cube = gen.generate(column[0], y, column[1]);
            for (int b = 0; b < 4096; b++) out.putInt(Block.getId(cube.getBlockState(b & 15, b >> 8, b >> 4 & 15)));
        }
        return out.array();
    }

    /**
     * -Delysium.earth.joins=ore;PLACES.txt;OUT.txt;BLOCK: how much of an ore lies under each place, "name x z" a line, as if nobody had been
     * anywhere: in layers of 50 blocks under the ground, ore and deepslate ore blocks per cube of rock, and how many blocks of cave wall
     * and bare rock face show for each one that shows.
     */
    static void ore(EarthGenerator gen, Path places, Path out, String ore) throws IOException {
        gen.remember(null);
        List<String> lines = new ArrayList<>();
        int side = 16, layers = 6;
        for (String place : Files.readAllLines(places)) {
            String[] p = place.trim().split(" ");
            int cx = Integer.parseInt(p[1]) >> 4, cz = Integer.parseInt(p[2]) >> 4;
            long[][] sums = IntStream.range(0, side * side).parallel().mapToObj(i -> {
                for (int tries = 0; ; tries++) {
                    try { return count(gen, cx + (i % side - side / 2) * 3, cz + (i / side - side / 2) * 3, layers, ore); }
                    catch (RuntimeException failure) {
                        if (!gen.missingData(failure) || tries > 200) throw failure;
                        try { Thread.sleep(500); } catch (InterruptedException stop) { throw new RuntimeException(stop); }
                    }
                }
            }).reduce(new long[layers][4], (a, b) -> {
                long[][] c = new long[layers][4];
                for (int l = 0; l < layers; l++) for (int k = 0; k < 4; k++) c[l][k] = a[l][k] + b[l][k];
                return c;
            });
            StringBuilder text = new StringBuilder(ore + " " + p[0] + " ground " + gen.surfaceY(cx << 4, cz << 4));
            for (long[] l : sums) text.append(String.format(" | %.2f %d/%d", l[1] * 4096.0 / Math.max(1, l[0]), l[2], l[3]));
            lines.add(text.toString());
            System.out.println("[earth] ore: " + text);
        }
        Files.write(out, lines, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
    }

    /** For each layer: blocks of rock, of ore, and of each that touch open space within their cube. */
    private static long[][] count(EarthGenerator gen, int cx, int cz, int layers, String ore) {
        long[][] sums = new long[layers][4];
        int[] ground = new int[256];
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i = 0; i < 256; i++) { ground[i] = gen.surfaceY((cx << 4) + (i & 15), (cz << 4) + (i >> 4)); low = Math.min(low, ground[i]); high = Math.max(high, ground[i]); }
        for (int y = low - layers * 50 >> 4; y <= high >> 4; y++) {
            LevelChunkSection cube = gen.generate(cx, y, cz);
            for (int b = 0; b < 4096; b++) {
                int x = b & 15, z = b >> 4 & 15, h = b >> 8, under = ground[b & 255] - (y << 4) - h;
                if (under < 0 || under >= layers * 50) continue;
                var state = cube.getBlockState(x, h, z);
                if (!state.canOcclude()) continue;
                boolean is = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith(ore);
                boolean shows = false;
                for (var way : net.minecraft.core.Direction.values()) {
                    int nx = x + way.getStepX(), ny = h + way.getStepY(), nz = z + way.getStepZ();
                    if ((nx | ny | nz) >= 0 && nx < 16 && ny < 16 && nz < 16 && cube.getBlockState(nx, ny, nz).isAir()) { shows = true; break; }
                }
                long[] sum = sums[under / 50];
                sum[0]++;
                if (is) sum[1]++;
                if (shows) { sum[3]++; if (is) sum[2]++; }
            }
        }
        return sums;
    }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
}
