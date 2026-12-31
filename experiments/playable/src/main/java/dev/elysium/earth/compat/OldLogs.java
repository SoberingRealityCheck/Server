package dev.elysium.earth.compat;

import dev.elysium.earth.gen.EarthGenerator;
import dev.elysium.timber.PlacedLogs;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Once in a world: which logs did players put down before elysium_timber was there to remember them? Every cube that play has
 * changed is made again as the generator makes it, and a log that only the save has was placed. Until this is done no tree
 * falls. If it fails, for want of map tiles say, the next start tries again. Trees grown from saplings before then, and those that
 * an earlier version of the generator planted where this one does not, count as placed too and have to be cut log by log:
 * nothing in the save tells them from a build for certain.
 */
public final class OldLogs {
    private static final int THREADS = Math.max(2, Runtime.getRuntime().availableProcessors() / 2), MOST_TRIES = 300;
    private static volatile boolean stopping;

    private OldLogs() {}

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            stopping = false;
            for (ServerLevel level : server.getAllLevels()) {
                if (CubicLevel.of(level) instanceof ServerCubeWorld world && world.generator() instanceof EarthGenerator gen && !PlacedLogs.of(level).olderFound()) {
                    look(server, level, world, gen);
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> stopping = true);
    }

    private static void look(MinecraftServer server, ServerLevel level, ServerCubeWorld world, EarthGenerator gen) {
        PlacedLogs.of(level).lookForOlder();
        var columns = new ConcurrentLinkedQueue<>(world.explored().visited());
        Queue<BlockPos> found = new ConcurrentLinkedQueue<>();
        AtomicInteger done = new AtomicInteger(), changed = new AtomicInteger(), wooded = new AtomicInteger(), failed = new AtomicInteger(), running = new AtomicInteger(THREADS);
        long start = System.nanoTime();
        System.out.printf("[earth] old logs: looking through %d visited columns%n", columns.size());
        for (int i = 0; i < THREADS; i++) {
            Thread thread = new Thread(() -> {
                for (var column = columns.poll(); column != null && !stopping; column = columns.poll()) {
                    if (done.incrementAndGet() % 5000 == 0) System.out.printf("[earth] old logs: %d columns looked through%n", done.get());
                    try {
                        for (int y : world.savedIn(column.x(), column.z())) {
                            LevelChunkSection saved = world.played(column.x(), y, column.z());
                            if (saved == null) continue;
                            changed.incrementAndGet();
                            if (!saved.maybeHas(state -> state.is(BlockTags.LOGS))) continue;
                            wooded.incrementAndGet();
                            compare(saved, gen, column.x(), y, column.z(), found);
                        }
                    } catch (Exception failure) {
                        if (failed.getAndIncrement() == 0) failure.printStackTrace();
                    }
                }
                if (running.decrementAndGet() > 0 || stopping) return;
                System.out.printf("[earth] old logs: %d placed logs in %d changed cubes, %d of them with logs, %d columns failed, %.0f s%n", found.size(), changed.get(), wooded.get(), failed.get(), (System.nanoTime() - start) / 1e9);
                if (failed.get() == 0) server.execute(() -> PlacedLogs.of(level).found(List.copyOf(found)));
            }, "Old logs " + i);
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            thread.start();
        }
    }

    private static void compare(LevelChunkSection saved, EarthGenerator gen, int cx, int cy, int cz, Queue<BlockPos> found) throws Exception {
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
            int x = b & 15, y = b >> 8, z = b >> 4 & 15;
            if (placed(saved.getBlockState(x, y, z), made.getBlockState(x, y, z))) {
                found.add(new BlockPos((cx << 4) + x, (cy << 4) + y, (cz << 4) + z));
            }
        }
    }

    /** Not told by the kind of wood, since an update may give a tree another. */
    private static boolean placed(BlockState is, BlockState made) {
        if (!is.is(BlockTags.LOGS)) return false;
        return !made.is(BlockTags.LOGS) || stripped(is) != stripped(made) || thin(is) != thin(made)
                || is.hasProperty(BlockStateProperties.AXIS) && made.hasProperty(BlockStateProperties.AXIS) && is.getValue(BlockStateProperties.AXIS) != made.getValue(BlockStateProperties.AXIS);
    }

    private static boolean thin(BlockState state) { return state.hasProperty(BlockStateProperties.NORTH); }

    private static boolean stripped(BlockState state) { return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("stripped"); }
}
