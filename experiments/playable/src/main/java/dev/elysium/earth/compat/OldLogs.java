package dev.elysium.earth.compat;

import dev.elysium.earth.gen.EarthGenerator;
import dev.elysium.timber.PlacedLogs;
import io.github.pirut.chunks3.CubeKey;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Once in a world: keeps what players built before elysium_timber was there to remember their logs. Where the save has
 * something only people use and the generator has nothing of the kind, somebody lived. All logs near it in land that play
 * changed count as placed, also those that stand where a tree's own would, since a build may use them. Until this is done no tree
 * falls. If it fails, for want of map tiles say, the next start tries again.
 */
public final class OldLogs {
    private static final int THREADS = Math.max(2, Runtime.getRuntime().availableProcessors() / 2), MOST_TRIES = 300;
    /** Cubes each way from a sign of people: 48 blocks or more. */
    private static final int NEAR = 3;
    private static volatile boolean stopping;

    private OldLogs() {}

    public static void register() {
        CubeWorld.listener = PlacedLogs::changed;
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            stopping = false;
            for (ServerLevel level : server.getAllLevels()) {
                if (CubicLevel.of(level) instanceof ServerCubeWorld world && world.generator() instanceof EarthGenerator gen && !PlacedLogs.of(level).olderFound()) {
                    PlacedLogs.of(level).lookForOlder();
                    thread(() -> look(server, level, world, gen), "Old logs");
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> stopping = true);
    }

    private static Thread thread(Runnable work, String name) {
        Thread thread = new Thread(work, name);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
        return thread;
    }

    private static void look(MinecraftServer server, ServerLevel level, ServerCubeWorld world, EarthGenerator gen) {
        long start = System.nanoTime();
        var columns = List.copyOf(world.explored().visited());
        System.out.printf("[earth] old logs: looking through %d visited columns%n", columns.size());
        AtomicInteger next = new AtomicInteger(), failed = new AtomicInteger();
        Set<Long> wooded = ConcurrentHashMap.newKeySet(), lived = ConcurrentHashMap.newKeySet();
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) threads.add(thread(() -> {
            for (int at = next.getAndIncrement(); at < columns.size() && !stopping; at = next.getAndIncrement()) {
                var column = columns.get(at);
                try {
                    for (int y : world.savedIn(column.x(), column.z())) {
                        LevelChunkSection saved = world.played(column.x(), y, column.z());
                        if (saved == null) continue;
                        long key = CubeKey.pack(column.x(), y, column.z());
                        if (saved.maybeHas(state -> state.is(BlockTags.LOGS))) wooded.add(key);
                        if (saved.maybeHas(OldLogs::peoples) && livedIn(saved, gen, column.x(), y, column.z())) lived.add(key);
                    }
                } catch (Exception failure) {
                    if (failed.getAndIncrement() == 0) failure.printStackTrace();
                }
            }
        }, "Old logs " + i));
        List<BlockPos> found = new ArrayList<>();
        int near = 0;
        try {
            for (Thread thread : threads) thread.join();
            for (long key : wooded) {
                int cx = CubeKey.x(key), cy = CubeKey.y(key), cz = CubeKey.z(key);
                if (!anyNear(lived, cx, cy, cz)) continue;
                near++;
                LevelChunkSection saved = world.played(cx, cy, cz);
                for (int b = 0; saved != null && b < 4096; b++) {
                    if (saved.getBlockState(b & 15, b >> 8, b >> 4 & 15).is(BlockTags.LOGS)) found.add(new BlockPos((cx << 4) + (b & 15), (cy << 4) + (b >> 8), (cz << 4) + (b >> 4 & 15)));
                }
            }
        } catch (Exception failure) {
            failure.printStackTrace();
            return;
        }
        if (stopping) return;
        System.out.printf("[earth] old logs: %d count as placed, in %d of %d changed cubes with logs, round %d cubes people used; %d columns failed, %.0f s%n",
                found.size(), near, wooded.size(), lived.size(), failed.get(), (System.nanoTime() - start) / 1e9);
        if (failed.get() == 0) server.execute(() -> PlacedLogs.of(level).found(found));
    }

    private static boolean anyNear(Set<Long> lived, int cx, int cy, int cz) {
        for (int x = -NEAR; x <= NEAR; x++) for (int y = -NEAR; y <= NEAR; y++) for (int z = -NEAR; z <= NEAR; z++) if (lived.contains(CubeKey.pack(cx + x, cy + y, cz + z))) return true;
        return false;
    }

    private static boolean livedIn(LevelChunkSection saved, EarthGenerator gen, int cx, int cy, int cz) throws Exception {
        LevelChunkSection made = null;
        for (int tries = 0; made == null; tries++) {
            try {
                made = gen.generate(cx, cy, cz);
            } catch (RuntimeException failure) {
                if (!gen.missingData(failure) || tries > MOST_TRIES || stopping) throw failure;
                Thread.sleep(1000);
            }
        }
        for (int b = 0; b < 4096; b++) {
            BlockState is = saved.getBlockState(b & 15, b >> 8, b >> 4 & 15);
            if (peoples(is) && is.getBlock() != made.getBlockState(b & 15, b >> 8, b >> 4 & 15).getBlock()) return true;
        }
        return false;
    }

    /** What nobody builds or camps without. Ruins have some of it too, hence the look at what the generator makes. */
    private static boolean peoples(BlockState state) {
        return state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_SLABS) || state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES)
                || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.BEDS) || state.is(BlockTags.ALL_SIGNS) || state.is(BlockTags.CAMPFIRES)
                || state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_CARPETS) || state.getBlock() instanceof BaseTorchBlock || state.getBlock() instanceof AbstractFurnaceBlock
                || state.is(Blocks.CHEST) || state.is(Blocks.BARREL) || state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.LADDER) || state.is(Blocks.FARMLAND) || state.is(Blocks.GLASS);
    }
}
