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
 * -Delysium.earth.joins=visit;PLACES, look;PLACES;FOLDER or find;PLACES, with PLACES as name,x,z,cubes/name,x,z,cubes...: what a changed map or
 * generator does to a world that was played in. "visit" saves the land within so many cubes of each place as a player's visit
 * would. "find" lists the ruins about each place. "look", in a later start with other tiles or another build, writes FOLDER/name.bin: every block about the edge of
 * that land as a player would find it, and the far view of it. tools/joins.py runs both and judges the result.
 */
final class Joins {
    /** Cubes looked at past the edge of the visited land. */
    private static final int PAST = 14;
    static final int AIR = 0, GROUND = 1, WATER = 2, PLANT = 3;

    static void run(MinecraftServer server, String set) throws IOException {
        String[] parts = set.split(";");
        for (ServerLevel level : server.getAllLevels()) {
            if (!(CubicLevel.of(level) instanceof ServerCubeWorld world) || !(world.generator() instanceof EarthGenerator gen)) continue;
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
                    IntStream.range(0, side * side).parallel().forEach(i -> world.pregenerate(cx - reach + i % side, cz - reach + i / side));
                    IntStream.range(0, 4).parallel().forEach(i -> world.finishAll());
                } else look(world, gen, cx, cz, reach, Path.of(parts[2]).resolve(p[0] + ".bin"));
                System.out.printf("[earth] joins: %s %s in %.1f s%n", parts[0], p[0], (System.nanoTime() - start) / 1e9);
            }
        }
        // What was handed to the server's thread is stored before it stops.
        server.managedBlock(() -> server.getPendingTasksCount() == 0);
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
