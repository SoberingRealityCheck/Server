package dev.elysium.earth.gen;

import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.FarColumn;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * -Delysium.earth.joins=visit;PLACES, look;PLACES;FOLDER, find;PLACES, audit;FILE, changes;FILE, ruins;FILE;CUBES, haunts;FILE;BLOCKS or made;COLUMNS;FILE, with PLACES as name,x,z,cubes/name,x,z,cubes...: what a changed map or
 * generator does to a world that was played in. "visit" saves the land within so many cubes of each place as a player's visit
 * would. "find" lists the ruins about each place. "look", in a later start with other tiles or another build, writes FOLDER/name.bin: every block about the edge of
 * that land as a player would find it, and the far view of it. tools/joins.py runs both and judges the result.
 * "audit" makes all visited land of a save again as if nobody had been there and compares it with the save, and
 * makes the land beside it, to be compared between builds; tools/audit.py runs it.
 */
final class Joins {
    /** Cubes looked at past the edge of the visited land. */
    private static final int PAST = 14;
    static final int AIR = 0, GROUND = 1, WATER = 2, PLANT = 3;

    /** Several jobs may follow each other, with | between them; those that forget the visited land (audit, whole, changes without "kept") go last. */
    static void run(MinecraftServer server, String jobs) throws IOException {
        // A job runs in a tick, which as a rule never waits for the map; here nobody plays.
        Patience.during(false, () -> {
            try { for (String set : jobs.split("\\|")) one(server, set); }
            catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
            return null;
        });
    }

    private static void one(MinecraftServer server, String set) throws IOException {
        String[] parts = set.split(";");
        if (parts[0].equals("nether")) { nether(server, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Path.of(parts[4])); return; }
        for (ServerLevel level : server.getAllLevels()) {
            if (!(CubicLevel.of(level) instanceof ServerCubeWorld world) || !(world.generator() instanceof EarthGenerator gen)) continue;
            if (parts[0].equals("whole")) { whole(gen, Path.of(parts[1]), Path.of(parts[2])); continue; }
            if (parts[0].equals("changes")) { changes(world, gen, Path.of(parts[1]), parts.length > 2 && parts[2].equals("kept"), parts.length > 3 ? Path.of(parts[3]) : null); continue; }
            if (parts[0].equals("forget")) { gen.remember(null); continue; }
            if (parts[0].equals("made")) { made(gen, Path.of(parts[1]), Path.of(parts[2])); continue; }
            if (parts[0].equals("ruins")) { ruins(world, gen, Path.of(parts[1]), Integer.parseInt(parts[2])); continue; }
            if (parts[0].equals("haunts")) { haunts(world, gen, Path.of(parts[1]), Integer.parseInt(parts[2])); continue; }
            if (parts[0].equals("audit")) { audit(world, gen, Path.of(parts[1]), parts.length > 2 ? Path.of(parts[2]) : null); continue; }
            if (parts[0].equals("around")) { around(gen, world.explored().visited(), Path.of(parts[1])); continue; }
            if (parts[0].equals("deep")) { Deep.run(world, gen, Path.of(parts[1]), Integer.parseInt(parts[2])); continue; }
            if (parts[0].equals("ore")) { for (String ore : parts[3].split(",")) Deep.ore(gen, Path.of(parts[1]), Path.of(parts[2]), ore); continue; }
            for (String place : parts[1].split("/")) {
                String[] p = place.split(",");
                int cx = Integer.parseInt(p[1]) >> 4, cz = Integer.parseInt(p[2]) >> 4, reach = Integer.parseInt(p[3]);
                long start = System.nanoTime();
                if (parts[0].equals("find")) {
                    java.util.Set<String> seen = ConcurrentHashMap.newKeySet();
                    IntStream.range(0, 4 * reach * reach).parallel().forEach(i -> {
                        int x = cx - reach + i % (2 * reach), z = cz - reach + i / (2 * reach);
                        for (var whole : gen.wholes(x, z)) {
                            long first = whole.columns().longStream().min().orElse(0);
                            if (seen.add(first + " " + whole.columns().size())) System.out.printf("[earth] joins: something over %d chunks, %d to %d, at %d, %d: %s%n", whole.columns().size(), whole.low(), whole.high(),
                                    (x << 4) + 8, (z << 4) + 8, gen.structuresAt((x << 4) + 8, gen.surfaceY((x << 4) + 8, (z << 4) + 8), (z << 4) + 8));
                        }
                    });
                } else if (parts[0].equals("visit")) {
                    int side = 2 * reach;
                    IntStream.range(0, side * side).parallel().forEach(i -> {
                        for (int tries = 0; ; tries++) {
                            try { world.pregenerate(cx - reach + i % side, cz - reach + i / side); return; }
                            catch (RuntimeException failure) {
                                if (!gen.missingData(failure) || tries > 200) throw failure;
                                try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                            }
                        }
                    });
                    // The map data for what reaches out of it, which finishing would not wait for.
                    for (int pass = 0; pass < 2; pass++) IntStream.range(0, side * side).parallel().forEach(i -> {
                        for (int tries = 0; ; tries++) {
                            try { for (var whole : gen.wholes(cx - reach + i % side, cz - reach + i / side)) for (long c : whole.columns()) gen.surfaceY((io.github.pirut.chunks3.CubeKey.columnX(c) << 4) + 8, (io.github.pirut.chunks3.CubeKey.columnZ(c) << 4) + 8); return; }
                            catch (RuntimeException failure) {
                                if (!gen.missingData(failure) || tries > 200) throw failure;
                                try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                            }
                        }
                    });
                    for (int tries = 0; ; tries++) try { IntStream.range(0, 4).parallel().forEach(i -> world.finishAll()); break; }
                    catch (RuntimeException failure) { if (!gen.missingData(failure) || tries > 300) throw failure; System.out.println("[earth] joins: a column left unfinished for want of map data"); try { Thread.sleep(1000); } catch (InterruptedException stop) { return; } }
                } else look(world, gen, cx, cz, reach, Path.of(parts[2]).resolve(p[0] + ".bin"));
                System.out.printf("[earth] joins: %s %s in %.1f s%n", parts[0], p[0], (System.nanoTime() - start) / 1e9);
            }
        }
        // What was handed to the server's thread is stored before it stops.
        server.managedBlock(() -> server.getPendingTasksCount() == 0);
    }

    /**
     * nether;X;Z;CHUNKS;FILE: makes the Nether within so many chunks of a place, as visits would, and writes all its blocks:
     * the side and the height, the block names on a line, then a number for each, upwards layer by layer. tools/nether_joins.py compares such files.
     */
    private static void nether(MinecraftServer server, int cx, int cz, int reach, Path out) throws IOException {
        ServerLevel level = server.getLevel(net.minecraft.world.level.Level.NETHER);
        int wide = 32 * reach, tall = dev.elysium.atlas.nether.HangingRoof.HEIGHT, x0 = (cx >> 4) - reach, z0 = (cz >> 4) - reach;
        java.nio.ByteBuffer blocks = java.nio.ByteBuffer.allocate(wide * wide * tall * 2);
        var names = new java.util.LinkedHashMap<String, Integer>();
        var at = new net.minecraft.core.BlockPos.MutableBlockPos();
        long start = System.nanoTime();
        for (int j = 0; j < 2 * reach; j++) for (int i = 0; i < 2 * reach; i++) {
            var chunk = level.getChunk(x0 + i, z0 + j);
            for (int y = 0; y < tall; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                String name = BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(at.set((x0 + i << 4) + x, y, (z0 + j << 4) + z)).getBlock()).toString();
                blocks.putShort(2 * ((y * wide + (j << 4) + z) * wide + (i << 4) + x), (short) (int) names.computeIfAbsent(name, k -> names.size()));
            }
        }
        try (DataOutputStream file = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(out)))) {
            file.write((wide + " " + tall + " " + String.join(" ", names.keySet()) + "\n").getBytes());
            file.write(blocks.array());
        }
        System.out.printf("[earth] joins: nether, %d chunks in %.1f s%n", 4 * reach * reach, (System.nanoTime() - start) / 1e9);
        server.managedBlock(() -> server.getPendingTasksCount() == 0);
    }

    /**
     * A line for each visited cube column: x, z, edition; the most its ground, water and sky top would move; its saved cubes, those changed
     * by play, those that would come out differently and by how many blocks; then the cubes over its ground that would hold something and are
     * not in the save, and how many blocks they hold. With a file of columns only those are audited, and the land beside them is left to "around":
     * saved regions stay in memory, so a big world goes in parts.
     */
    private static void audit(ServerCubeWorld world, EarthGenerator gen, Path out, Path only) throws IOException {
        var visited = world.explored().visited();
        if (only == null) around(gen, visited, out.resolveSibling("around.txt"));
        kept(gen, visited);
        if (only != null) { var some = new java.util.HashSet<>(Files.readAllLines(only)); visited.removeIf(v -> !some.contains(v.x() + " " + v.z())); }
        gen.remember(null);
        var done = new java.util.concurrent.atomic.AtomicInteger();
        long start = System.nanoTime();
        java.util.concurrent.ConcurrentLinkedQueue<String> lines = new java.util.concurrent.ConcurrentLinkedQueue<>();
        visited.sort(java.util.Comparator.comparingInt((io.github.pirut.chunks3.gen.Explored.Visited v) -> v.x() >> 4).thenComparingInt(v -> v.z() >> 4));
        visited.parallelStream().forEach(v -> {
            for (int tries = 0; ; tries++) {
                try { lines.add(audit(world, gen, v)); break; }
                catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
                catch (RuntimeException failure) {
                    if (!gen.missingData(failure) || tries > 200) { lines.add(v.x() + " " + v.z() + " failed " + failure); break; }
                    try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                }
            }
            int n = done.incrementAndGet();
            if (n % 1000 == 0) System.out.printf("[earth] joins: audited %d of %d in %.0f s%n", n, visited.size(), (System.nanoTime() - start) / 1e9);
        });
        Files.write(out, lines);
        System.out.printf("[earth] joins: audited %d columns%n", visited.size());
    }

    /** Whether the generator keeps to the notes, and the steps between neighbouring blocks across the edge of visited land. */
    private static void kept(EarthGenerator gen, java.util.List<io.github.pirut.chunks3.gen.Explored.Visited> visited) {
        java.util.Set<Long> known = new java.util.HashSet<>();
        for (var v : visited) known.add((long) v.x() << 32 | v.z() & 0xFFFFFFFFL);
        java.util.concurrent.ConcurrentLinkedQueue<int[]> found = new java.util.concurrent.ConcurrentLinkedQueue<>();
        long off = visited.parallelStream().filter(v -> {
            int x0 = v.x() << 4, z0 = v.z() << 4;
            for (int side = 0; side < 4; side++) {
                int dx = side == 0 ? 1 : side == 1 ? -1 : 0, dz = side == 2 ? 1 : side == 3 ? -1 : 0;
                if (known.contains((long) (v.x() + dx) << 32 | v.z() + dz & 0xFFFFFFFFL)) continue;
                for (int i = 0; i < 16; i++) {
                    int x = x0 + (dx > 0 ? 15 : dx < 0 ? 0 : i), z = z0 + (dz > 0 ? 15 : dz < 0 ? 0 : i);
                    found.add(new int[]{Math.abs(gen.surfaceY(x + dx, z + dz) - gen.surfaceY(x, z)), Math.abs(gen.surfaceY(x - dx, z - dz) - gen.surfaceY(x, z))});
                }
            }
            for (int i = 0; i < 256; i++) if (gen.surfaceY(x0 + (i & 15), z0 + (i >> 4)) != v.ground()[i] || gen.waterY(x0 + (i & 15), z0 + (i >> 4)) != v.water()[i]) return true;
            return false;
        }).count();
        int[] across = found.stream().mapToInt(s -> s[0]).sorted().toArray(), inside = found.stream().mapToInt(s -> s[1]).sorted().toArray();
        int n = across.length;
        System.out.printf("[earth] joins: %d of %d visited columns not kept as noted; steps across their edge up to %d, 99 in 100 up to %d (just inside: %d and %d)%n",
                off, visited.size(), across[n - 1], across[n * 99 / 100], inside[n - 1], inside[n * 99 / 100]);
    }

    /** Cubes round visited land that {@link #around} makes: as far as new land leans. */
    private static final int BESIDE = 12;

    /**
     * A line for each cube column within {@link #BESIDE} of visited land that nobody has been to, as players would find it: x, z, highest
     * and lowest ground, highest water, a sum over its heights and one over the blocks from under its ground to its top. Two builds that agree
     * on every line join the visited land alike.
     */
    private static void around(EarthGenerator gen, java.util.List<io.github.pirut.chunks3.gen.Explored.Visited> visited, Path out) throws IOException {
        java.util.Set<Long> known = new java.util.HashSet<>(), beside = new java.util.HashSet<>();
        for (var v : visited) known.add((long) v.x() << 32 | v.z() & 0xFFFFFFFFL);
        for (var v : visited) for (int dz = -BESIDE; dz <= BESIDE; dz++) for (int dx = -BESIDE; dx <= BESIDE; dx++) {
            long key = (long) (v.x() + dx) << 32 | v.z() + dz & 0xFFFFFFFFL;
            if (!known.contains(key)) beside.add(key);
        }
        java.util.concurrent.ConcurrentLinkedQueue<String> lines = new java.util.concurrent.ConcurrentLinkedQueue<>();
        beside.stream().sorted(java.util.Comparator.comparingLong(k -> (k >> 36) * 1_000_000_000L + ((int) (long) k >> 4))).toList().parallelStream().forEach(key -> {
            int cx = (int) (key >> 32), cz = (int) (long) key;
            for (int tries = 0; ; tries++) {
                try {
                    int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, water = Integer.MIN_VALUE, heights = 1;
                    for (int i = 0; i < 256; i++) {
                        int x = (cx << 4) + (i & 15), z = (cz << 4) + (i >> 4), y = gen.surfaceY(x, z), w = gen.waterY(x, z);
                        low = Math.min(low, y); high = Math.max(high, y); water = Math.max(water, w);
                        heights = 31 * (31 * heights + y) + w;
                    }
                    int blocks = 1;
                    for (int y = (low >> 4) - 1; y <= Math.max(high >> 4, gen.highestCube(cx, cz)); y++) {
                        LevelChunkSection cube = gen.generate(cx, y, cz);
                        if (!cube.hasOnlyAir()) for (int b = 0; b < 4096; b++) {
                            BlockState state = cube.getBlockState(b & 15, b >> 8, b >> 4 & 15);
                            if (!state.isAir()) blocks += state.toString().hashCode() * (y * 4096 + b | 1);
                        }
                    }
                    lines.add(cx + " " + cz + " " + high + " " + low + " " + water + " " + heights + " " + blocks);
                    return;
                } catch (RuntimeException failure) {
                    if (!gen.missingData(failure) || tries > 200) { lines.add(cx + " " + cz + " failed " + failure); return; }
                    try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                }
            }
        });
        Files.write(out, lines);
        System.out.printf("[earth] joins: made %d columns beside visited land%n", beside.size());
    }

    /** Reads cube columns, "x z" a line, and writes them with every column of the ruins that stand in them, and of the ruins in those. */
    private static void whole(EarthGenerator gen, Path in, Path out) throws IOException {
        gen.remember(null);
        java.util.Set<Long> all = ConcurrentHashMap.newKeySet();
        for (String line : Files.readAllLines(in)) { String[] w = line.split(" "); all.add(io.github.pirut.chunks3.CubeKey.column(Integer.parseInt(w[0]), Integer.parseInt(w[1]))); }
        java.util.List<Long> next = java.util.List.copyOf(all);
        while (!next.isEmpty()) {
            java.util.Set<Long> more = ConcurrentHashMap.newKeySet();
            next.parallelStream().forEach(column -> {
                for (int tries = 0; ; tries++) {
                    try {
                        for (var whole : gen.wholes(io.github.pirut.chunks3.CubeKey.columnX(column), io.github.pirut.chunks3.CubeKey.columnZ(column))) for (long each : whole.columns()) if (!all.contains(each)) more.add(each);
                        return;
                    } catch (RuntimeException failure) {
                        if (!gen.missingData(failure) || tries > 200) throw failure;
                        try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                    }
                }
            });
            all.addAll(more);
            next = java.util.List.copyOf(more);
        }
        Files.write(out, all.stream().map(c -> io.github.pirut.chunks3.CubeKey.columnX(c) + " " + io.github.pirut.chunks3.CubeKey.columnZ(c)).toList());
        System.out.printf("[earth] joins: %d columns with whole ruins%n", all.size());
    }

    /**
     * What play changed: for each saved cube that differs from what the generator makes there, a line "cube x y z edited", then one for each kind
     * of change: the block that was made, the block that is there, and the places (y * 256 + z * 16 + x within the cube).
     */
    private static void changes(ServerCubeWorld world, EarthGenerator gen, Path out, boolean kept, Path only) throws IOException {
        var visited = world.explored().visited();
        if (only != null) { var some = new java.util.HashSet<>(Files.readAllLines(only)); visited.removeIf(v -> !some.contains(v.x() + " " + v.z())); }
        if (!kept) gen.remember(null);
        visited.sort(java.util.Comparator.comparingInt((io.github.pirut.chunks3.gen.Explored.Visited v) -> v.x() >> 4).thenComparingInt(v -> v.z() >> 4));
        try (var file = new java.io.PrintWriter(new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(Files.newOutputStream(out)), java.nio.charset.StandardCharsets.UTF_8))) {
            visited.parallelStream().forEach(v -> {
                for (int y : saved(world, v.x(), v.z())) {
                    LevelChunkSection was = null, now = null;
                    boolean edited;
                    for (int tries = 0; ; tries++) {
                        try { edited = world.untouched(v.x(), y, v.z()) == null; now = world.peek(v.x(), y, v.z()); was = gen.generate(v.x(), y, v.z()); break; }
                        catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
                        catch (RuntimeException failure) {
                            if (!gen.missingData(failure) || tries > 200) throw failure;
                            try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                        }
                    }
                    java.util.Map<String, StringBuilder> kinds = new java.util.TreeMap<>();
                    for (int b = 0; b < 4096; b++) {
                        BlockState a = was.getBlockState(b & 15, b >> 8, b >> 4 & 15), c = now.getBlockState(b & 15, b >> 8, b >> 4 & 15);
                        if (a != c) kinds.computeIfAbsent(name(a) + " " + name(c), k -> new StringBuilder()).append(' ').append(b);
                    }
                    if (kinds.isEmpty() && !edited) continue;
                    StringBuilder text = new StringBuilder("cube " + v.x() + " " + y + " " + v.z() + " " + (edited ? 1 : 0) + "\n");
                    kinds.forEach((kind, places) -> text.append(kind).append(places).append('\n'));
                    synchronized (file) { file.print(text); }
                }
            });
        }
        System.out.printf("[earth] joins: compared %d columns%n", visited.size());
    }
    /** For cube columns, "x z" a line: how many of each block stand in them from under the ground up, as players would find them. */
    private static void made(EarthGenerator gen, Path in, Path out) throws IOException {
        java.util.concurrent.ConcurrentLinkedQueue<String> lines = new java.util.concurrent.ConcurrentLinkedQueue<>();
        Files.readAllLines(in).parallelStream().forEach(line -> {
            String[] w = line.split(" ");
            int x = Integer.parseInt(w[0]), z = Integer.parseInt(w[1]);
            for (int tries = 0; ; tries++) {
                try {
                    java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
                    for (int y = (gen.lowestGround(x, z) >> 4) - 1; y <= gen.highestCube(x, z); y++) {
                        LevelChunkSection made = gen.generate(x, y, z);
                        for (int b = 0; b < 4096; b++) kinds.merge(BuiltInRegistries.BLOCK.getKey(made.getBlockState(b & 15, b >> 8, b >> 4 & 15).getBlock()).toString(), 1, Integer::sum);
                    }
                    lines.add(line + " " + kinds);
                    return;
                } catch (RuntimeException failure) {
                    if (!gen.missingData(failure) || tries > 200) throw failure;
                    try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                }
            }
        });
        Files.write(out, lines.stream().sorted().toList());
    }

    /** Where old machines may live within so many blocks of visited land: a line with the blocks to that land, the kind and the place. */
    private static void haunts(ServerCubeWorld world, EarthGenerator gen, Path out, int reach) throws IOException {
        var visited = java.util.List.copyOf(world.explored().visited());
        java.util.Set<Long> blocks = new java.util.HashSet<>();
        for (var v : visited) for (int i = Math.floorDiv((v.x() << 4) - reach, 2048); i <= Math.floorDiv((v.x() << 4) + 15 + reach, 2048); i++)
            for (int j = Math.floorDiv((v.z() << 4) - reach, 2048); j <= Math.floorDiv((v.z() << 4) + 15 + reach, 2048); j++) blocks.add((long) i << 32 | j & 0xFFFFFFFFL);
        java.util.List<String> lines = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        blocks.parallelStream().forEach(key -> {
            for (int tries = 0; ; tries++) {
                try {
                    for (var h : gen.haunts().find((int) (key >> 32), (int) (long) key)) {
                        double least = visited.stream().mapToDouble(v -> Math.hypot(Math.max(0, Math.max((v.x() << 4) - h.x(), h.x() - (v.x() << 4) - 15)), Math.max(0, Math.max((v.z() << 4) - h.z(), h.z() - (v.z() << 4) - 15)))).min().orElse(0);
                        if (least <= reach) lines.add(String.format("%6.0f %s %d %d %d", least, h.kind(), h.x(), h.y(), h.z()));
                    }
                    return;
                } catch (RuntimeException failure) {
                    if (!gen.missingData(failure) || tries > 200) throw failure;
                    try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                }
            }
        });
        Files.write(out, lines.stream().sorted().toList());
        System.out.printf("[earth] joins: %d haunts in %d squares%n", lines.size(), blocks.size());
    }

    /**
     * Every ruin and structure within so many cubes of visited land, as players would find them: a line with its distance from that land in
     * cubes (0 stands in it), lowest and highest block, how many cube columns it stands in and which, and what it is called.
     */
    private static void ruins(ServerCubeWorld world, EarthGenerator gen, Path out, int reach) throws IOException {
        java.util.Set<Long> known = new java.util.HashSet<>();
        for (var v : world.explored().visited()) known.add(io.github.pirut.chunks3.CubeKey.column(v.x(), v.z()));
        // Rings about the visited land, a cube wide each.
        java.util.Map<Long, Integer> away = new java.util.HashMap<>();
        java.util.List<Long> ring = new java.util.ArrayList<>(known);
        for (long c : ring) away.put(c, 0);
        for (int d = 1; d <= reach; d++) {
            java.util.List<Long> next = new java.util.ArrayList<>();
            for (long c : ring) for (int i = 0; i < 9; i++) {
                long near = io.github.pirut.chunks3.CubeKey.column(io.github.pirut.chunks3.CubeKey.columnX(c) + i % 3 - 1, io.github.pirut.chunks3.CubeKey.columnZ(c) + i / 3 - 1);
                if (away.putIfAbsent(near, d) == null) next.add(near);
            }
            ring = next;
        }
        java.util.Set<String> lines = ConcurrentHashMap.newKeySet();
        away.keySet().stream().sorted(java.util.Comparator.comparingLong(k -> (k >> 36) * 1_000_000_000L + ((int) (long) k >> 4))).toList().parallelStream().forEach(column -> {
            int x = io.github.pirut.chunks3.CubeKey.columnX(column), z = io.github.pirut.chunks3.CubeKey.columnZ(column);
            for (int tries = 0; ; tries++) {
                try {
                    for (var whole : gen.wholes(x, z)) {
                        long[] stands = whole.columns().longStream().sorted().toArray();
                        // Told by the first of its columns that is looked at.
                        if (Arrays.stream(stands).filter(away::containsKey).findFirst().orElse(column) != column) continue;
                        int least = Arrays.stream(stands).mapToInt(c -> away.getOrDefault(c, reach + 1)).min().orElse(0);
                        long middle = stands[stands.length / 2];
                        int mx = (io.github.pirut.chunks3.CubeKey.columnX(middle) << 4) + 8, mz = (io.github.pirut.chunks3.CubeKey.columnZ(middle) << 4) + 8;
                        lines.add(least + " " + whole.low() + " " + whole.high() + " " + stands.length + " " + Arrays.stream(stands)
                                .mapToObj(c -> io.github.pirut.chunks3.CubeKey.columnX(c) + "," + io.github.pirut.chunks3.CubeKey.columnZ(c)).collect(java.util.stream.Collectors.joining("/"))
                                + " " + gen.structuresAt(mx, whole.low() > whole.high() ? gen.surfaceY(mx, mz) : Math.clamp(gen.surfaceY(mx, mz), whole.low(), whole.high()), mz).replace('\n', ' '));
                    }
                    return;
                } catch (RuntimeException failure) {
                    if (!gen.missingData(failure) || tries > 200) throw failure;
                    try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                }
            }
        });
        // Our own ruins, by what makes them: those past a size are no "whole", such as dams, solar fields and towns.
        for (var maker : gen.makers()) {
            java.util.Set<Long> stands = ConcurrentHashMap.newKeySet();
            away.keySet().parallelStream().forEach(column -> {
                int x = io.github.pirut.chunks3.CubeKey.columnX(column) << 4, z = io.github.pirut.chunks3.CubeKey.columnZ(column) << 4;
                for (int tries = 0; ; tries++) {
                    try { if (maker.top(x, z, x + 15, z + 15) != io.github.pirut.chunks3.gen.Built.NOTHING) stands.add(column); return; }
                    catch (RuntimeException failure) {
                        if (!gen.missingData(failure) || tries > 200) throw failure;
                        try { Thread.sleep(1000); } catch (InterruptedException stop) { return; }
                    }
                }
            });
            while (!stands.isEmpty()) {
                java.util.List<Long> one = new java.util.ArrayList<>(java.util.List.of(stands.iterator().next()));
                stands.remove(one.get(0));
                for (int at = 0; at < one.size(); at++) for (int i = 0; i < 9; i++) {
                    long near = io.github.pirut.chunks3.CubeKey.column(io.github.pirut.chunks3.CubeKey.columnX(one.get(at)) + i % 3 - 1, io.github.pirut.chunks3.CubeKey.columnZ(one.get(at)) + i / 3 - 1);
                    if (stands.remove(near)) one.add(near);
                }
                lines.add(one.stream().mapToInt(away::get).min().orElse(0) + " 0 0 " + one.size() + " " + one.stream().sorted()
                        .map(c -> io.github.pirut.chunks3.CubeKey.columnX(c) + "," + io.github.pirut.chunks3.CubeKey.columnZ(c)).collect(java.util.stream.Collectors.joining("/")) + " " + maker.getClass().getSimpleName());
            }
        }
        Files.write(out, lines.stream().sorted().toList());
        System.out.printf("[earth] joins: %d ruins in %d columns%n", lines.size(), away.size());
    }

    private static int[] saved(ServerCubeWorld world, int x, int z) {
        try { return world.savedIn(x, z); } catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
    }
    private static String name(BlockState state) { return state.toString().replace("Block{", "").replace("}", "").replace(" ", ""); }

    private static String audit(ServerCubeWorld world, EarthGenerator gen, io.github.pirut.chunks3.gen.Explored.Visited v) throws IOException {
        int ground = 0, water = 0, sky = 0, most = Integer.MIN_VALUE;
        for (int i = 0; i < 256; i++) {
            int x = (v.x() << 4) + (i & 15), z = (v.z() << 4) + (i >> 4);
            ground = Math.max(ground, Math.abs(gen.surfaceY(x, z) - v.ground()[i]));
            int now = gen.waterY(x, z);
            if (now != v.water()[i]) water = Math.max(water, now == Integer.MIN_VALUE || v.water()[i] == Integer.MIN_VALUE ? 9999 : Math.abs(now - v.water()[i]));
            sky = Math.max(sky, Math.abs(gen.skyTopY(x, z) - v.sky()[i]));
            most = Math.max(most, Math.max(v.ground()[i], v.water()[i]));
        }
        int[] saved = world.savedIn(v.x(), v.z());
        int played = 0, differ = 0, blocks = 0, missing = 0, held = 0;
        for (int y : saved) {
            LevelChunkSection was = world.untouched(v.x(), y, v.z());
            if (was == null) { played++; continue; }
            LevelChunkSection now = gen.generate(v.x(), y, v.z());
            int n = 0;
            for (int b = 0; b < 4096; b++) if (was.getBlockState(b & 15, b >> 8, b >> 4 & 15) != now.getBlockState(b & 15, b >> 8, b >> 4 & 15)) n++;
            if (n > 0) { differ++; blocks += n; }
        }
        for (int y = (most >> 4) + 1; y <= gen.highestCube(v.x(), v.z()); y++) {
            if (Arrays.binarySearch(saved, y) >= 0) continue;
            LevelChunkSection now = gen.generate(v.x(), y, v.z());
            if (now.hasOnlyAir()) continue;
            missing++;
            for (int b = 0; b < 4096; b++) if (!now.getBlockState(b & 15, b >> 8, b >> 4 & 15).isAir()) held++;
        }
        return String.join(" ", java.util.stream.IntStream.of(v.x(), v.z(), v.edition(), ground, water, sky, saved.length, played, differ, blocks, missing, held).mapToObj(Integer::toString).toList());
    }

    private static int kind(BlockState state) {
        if (state.isAir()) return AIR;
        if (state.getBlock() instanceof LiquidBlock) return WATER;
        return !state.blocksMotion() || state.getBlock() instanceof LeavesBlock || state.is(BlockTags.LOGS)
                || BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("elysium_flora") && !state.isSolidRender() ? PLANT : GROUND;
    }

    private static void look(ServerCubeWorld world, EarthGenerator gen, int cx, int cz, int reach, Path out) throws IOException {
        int around = reach + PAST, side = 2 * around, low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        int[][] saved = new int[side * side][];
        for (int i = 0; i < saved.length; i++) {
            int x = cx - around + i % side, z = cz - around + i / side, y = gen.surfaceY((x << 4) + 8, (z << 4) + 8) >> 4;
            saved[i] = world.savedIn(x, z);
            low = Math.min(low, y); high = Math.max(high, y);
            for (int cy : saved[i]) { low = Math.min(low, cy); high = Math.max(high, cy); }
        }
        int bottom = low - 2, tall = high + 3 - bottom, wide = side * 16;
        byte[] blocks = new byte[wide * wide * tall * 16];
        IntStream.range(0, side * side).parallel().forEach(i -> {
            for (int c = 0; c < tall; c++) {
                LevelChunkSection cube;
                try { cube = world.peek(cx - around + i % side, bottom + c, cz - around + i / side); }
                catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
                if (cube.hasOnlyAir()) continue;
                int flag = Arrays.binarySearch(saved[i], bottom + c) >= 0 ? 4 : 0;
                for (int b = 0; b < 4096; b++) {
                    int x = i % side * 16 + (b & 15), z = i / side * 16 + (b >> 4 & 15), y = c * 16 + (b >> 8);
                    blocks[(y * wide + z) * wide + x] = (byte) (kind(cube.getBlockState(b & 15, b >> 8, b >> 4 & 15)) | flag);
                }
            }
        });
        // The far view's own top of the ground, from its 2-block voxels.
        short[] far = new short[wide * wide / 4];
        ConcurrentHashMap<Long, FarColumn> made = new ConcurrentHashMap<>();
        IntStream.range(0, far.length).parallel().forEach(i -> {
            int x = (cx - around) * 8 + i % (wide / 2), z = (cz - around) * 8 + i / (wide / 2);
            FarColumn column = made.computeIfAbsent((long) (x >> 4) << 32 | (z >> 4) & 0xFFFFFFFFL, k -> world.far().peek(1, x >> 4, z >> 4));
            far[i] = Short.MIN_VALUE;
            for (int s = column.sections.size() - 1; s >= 0 && far[i] == Short.MIN_VALUE; s--) {
                LevelChunkSection section = column.sections.get(s);
                if (section != null) for (int y = 15; y >= 0; y--) if (kind(section.getBlockState(x & 15, y, z & 15)) == GROUND) {
                    far[i] = (short) Math.round((column.bottom + s) * 32 + (y + 1) * 2 - (column.drops[(z & 15) * 16 + (x & 15)] & 0xFFFF) / 256.0 - 1);
                    break;
                }
            }
        });
        Files.createDirectories(out.toAbsolutePath().getParent());
        try (DataOutputStream file = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(out)))) {
            for (int n : new int[]{wide, tall * 16, bottom * 16, PAST * 16, cx - around << 4, cz - around << 4}) file.writeInt(n);
            file.write(blocks);
            for (short y : far) file.writeShort(y);
        }
    }
}
