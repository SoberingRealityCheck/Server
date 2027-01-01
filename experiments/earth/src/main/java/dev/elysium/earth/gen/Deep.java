package dev.elysium.earth.gen;

import io.github.pirut.chunks3.ServerCubeWorld;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * -Delysium.earth.joins=deep;FOLDER;EVERY: the rock far under visited land, which is not in the save and is made again at each
 * visit, for comparing two builds (tools/deep.py). The audit looks only at the saved cubes about the ground. Writes
 * notes.txt (all visited columns, and saved cubes in columns without a note) and, for every so manieth visited column and for both
 * sides of its edge at places, blocks.bin: x, z, visited, lowest cube, number of cubes, then the block state numbers of those cubes.
 */
final class Deep {
    /** From the ground band down to well past where vanilla's world ends under a valley floor. */
    private static final int CUBES = 16;
    private static final int BESIDE = 6;

    static void run(ServerCubeWorld world, EarthGenerator gen, Path out, int every) throws IOException {
        Files.createDirectories(out);
        var visited = world.explored().visited();
        Map<Long, Integer> known = new HashMap<>();
        for (var v : visited) known.put(key(v.x(), v.z()), java.util.Arrays.stream(v.ground()).min().getAsInt());
        List<String> notes = new ArrayList<>();
        notes.add("visited " + visited.size());
        notes.add("kept from silver " + visited.stream().filter(v -> world.explored().older("deep silver", v.x(), v.z())).count());
        // Cubes players dug or walked through far below ground they never saw.
        int edge = 64;
        Set<Long> near = new HashSet<>();
        for (var v : visited) near.add(key(Math.floorDiv(v.x(), edge), Math.floorDiv(v.z(), edge)));
        Set<Long> about = new HashSet<>();
        for (long k : near) for (int i = 0; i < 9; i++) about.add(key((int) (k >> 32) + i % 3 - 1, (int) k + i / 3 - 1));
        int cubes = 0, below = 0;
        for (long k : about) for (int i = 0; i < edge * edge; i++) {
            int x = (int) (k >> 32) * edge + i % edge, z = (int) k * edge + i / edge;
            int[] saved = world.savedIn(x, z);
            cubes += saved.length;
            if (saved.length > 0 && !known.containsKey(key(x, z))) notes.add("saved without a note " + x + " " + z + " " + java.util.Arrays.toString(saved));
            if (saved.length > 0 && known.containsKey(key(x, z)) && saved[0] < (known.get(key(x, z)) >> 4) - 1) below++;
        }
        notes.add("saved cubes " + cubes + ", columns with saved cubes under the ground band " + below);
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
            if (known.containsKey(key(x, z)) || edges++ % Math.max(1, every / 8) != 0) continue;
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
        int top = (gen.lowestGround(column[0], column[1]) >> 4) - 1, low = top - CUBES + 1;
        var out = java.nio.ByteBuffer.allocate(20 + CUBES * 16384);
        out.putInt(column[0]).putInt(column[1]).putInt(column[2]).putInt(low).putInt(CUBES);
        for (int y = low; y <= top; y++) {
            LevelChunkSection cube = gen.generate(column[0], y, column[1]);
            for (int b = 0; b < 4096; b++) out.putInt(Block.getId(cube.getBlockState(b & 15, b >> 8, b >> 4 & 15)));
        }
        return out.array();
    }

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }
}
