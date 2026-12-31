package dev.elysium.earth;

import io.github.pirut.chunks3.CubicEvents;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.CubeGenerator;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/**
 * Spawn points on cubes. Vanilla looks for them in chunks, which hold nothing in a cubic level.
 * Server thread only, but for {@link #ready} and {@link #find}.
 */
public final class EarthSpawn {
    /** Spots tried before falling back on the engine's own arrival search. */
    private static final int ATTEMPTS = 24;
    /** Blocks above the generated ground searched for something players built to stand on. */
    private static final int BUILT = 32;
    /** Longest that a joining player waits for the workers, in nanoseconds, before the land is made at once. */
    private static final long PATIENCE = 30_000_000_000L;

    private EarthSpawn() {}

    public static ServerCubeWorld cubes(ServerLevel level) {
        return CubicLevel.of(level) instanceof ServerCubeWorld cubes ? cubes : null;
    }

    /** The world's first spawn point: dry, open ground about the generator's arrival point. */
    public static BlockPos initial(ServerCubeWorld cubes) {
        int[] start = cubes.generator().arrival();
        ready(cubes, start[0], start[1], ATTEMPTS);
        return BlockPos.containing(Land.await(cubes.generator(), () -> CubicEvents.arrival(cubes)));
    }

    /** Waits for the land's tiles about a place. Any thread; best one that may wait. */
    public static void ready(ServerCubeWorld cubes, int x, int z, int reach) {
        CubeGenerator generator = cubes.generator();
        for (int i = 0; i < 4; i++) {
            int px = x + (i % 2 * 2 - 1) * reach, pz = z + (i / 2 * 2 - 1) * reach;
            Land.await(generator, () -> generator.surfaceY(px, pz) + generator.waterY(px, pz));
        }
    }

    /**
     * As {@link #near}, for a player who is still joining. The workers make the land of each spot while the game goes on:
     * made at once, it held everyone up for 13 seconds when a new player joined just after a start.
     */
    public static CompletableFuture<Vec3> find(ServerLevel level, ServerCubeWorld cubes, BlockPos spawn) {
        long giveUp = System.nanoTime() + PATIENCE;
        return CompletableFuture.runAsync(() -> ready(cubes, spawn.getX(), spawn.getZ(), 16), Util.ioPool())
                .thenCompose(done -> cubes.readyGround(spawn.getX(), spawn.getZ()))
                .thenComposeAsync(done -> attempt(level, cubes, spawn, 0, giveUp), level.getServer());
    }

    /** Server thread. */
    private static CompletableFuture<Vec3> attempt(ServerLevel level, ServerCubeWorld cubes, BlockPos spawn, int attempt, long giveUp) {
        if (attempt == ATTEMPTS) return CompletableFuture.completedFuture(near(level, cubes, spawn));
        BlockPos column = pick(level, spawn, attempt);
        return whenLoaded(level, cubes, column, spawn.getY(), giveUp).thenComposeAsync(done -> {
            Vec3 spot = stand(level, cubes, column.getX(), column.getZ(), spawn.getY());
            return spot != null ? CompletableFuture.completedFuture(spot) : attempt(level, cubes, spawn, attempt + 1, giveUp);
        }, level.getServer());
    }

    /** Server thread. Done once all that {@link #stand} looks at is loaded, or when it is time to stop waiting. */
    private static CompletableFuture<Void> whenLoaded(ServerLevel level, ServerCubeWorld cubes, BlockPos column, int spawnY, long giveUp) {
        int x = column.getX(), z = column.getZ();
        int ground = Land.await(cubes.generator(), () -> cubes.generator().surfaceY(x, z));
        int from = highest(ground, spawnY), to = lowest(ground, spawnY);
        boolean ready = cubes.readyAround(new BlockPos(x, Math.clamp(ground, to, from), z));
        for (int y = to; y < from + 32; y += 32) ready &= cubes.readyAround(new BlockPos(x, Math.min(y, from), z));
        if (ready || System.nanoTime() > giveUp) return CompletableFuture.completedFuture(null);
        return CompletableFuture.runAsync(() -> {}, CompletableFuture.delayedExecutor(50, TimeUnit.MILLISECONDS))
                .thenComposeAsync(done -> whenLoaded(level, cubes, column, spawnY, giveUp), level.getServer());
    }

    /** A block column to try within the respawn radius. The last try is the spawn point itself. */
    private static BlockPos pick(ServerLevel level, BlockPos spawn, int attempt) {
        if (attempt == ATTEMPTS - 1) return spawn;
        int radius = Math.max(0, level.getGameRules().get(GameRules.RESPAWN_RADIUS));
        radius = Math.min(radius, Math.max(0, Mth.floor(level.getWorldBorder().getDistanceToBorder(spawn.getX(), spawn.getZ()))));
        RandomSource random = level.getRandom();
        return spawn.offset(random.nextInt(radius * 2 + 1) - radius, 0, random.nextInt(radius * 2 + 1) - radius);
    }

    /** A place to stand within the respawn radius of a spawn point, on the blocks as they are now. */
    public static Vec3 near(ServerLevel level, ServerCubeWorld cubes, BlockPos spawn) {
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            BlockPos column = pick(level, spawn, attempt);
            Vec3 spot = stand(level, cubes, column.getX(), column.getZ(), spawn.getY());
            if (spot != null) return spot;
        }
        return Land.await(cubes.generator(), () -> CubicEvents.arrivalAt(cubes, new int[]{spawn.getX(), spawn.getZ()}));
    }

    /** The heights searched. A spawn set in a mine or on a tower is kept near its own height. */
    private static int highest(int ground, int spawnY) { return Math.abs(spawnY - ground) <= BUILT ? ground + BUILT : spawnY + 8; }
    private static int lowest(int ground, int spawnY) { return Math.min(ground, spawnY) - 8; }

    /** The highest dry floor of a column that is not a tree, or null. */
    private static Vec3 stand(ServerLevel level, ServerCubeWorld cubes, int x, int z, int spawnY) {
        CubeGenerator generator = cubes.generator();
        int ground = Land.await(generator, () -> generator.surfaceY(x, z)), water = Land.await(generator, () -> generator.waterY(x, z));
        if (water >= ground) return null;
        int from = highest(ground, spawnY), to = lowest(ground, spawnY);
        for (int cy = (to >> 4) - 1; cy <= (from >> 4) + 1; cy++) cubes.loadNow(x >> 4, cy, z >> 4);
        BlockPos feet = new BlockPos(x, Math.clamp(ground, to, from), z);
        cubes.loadAround(feet);
        // A cube whose land cover is still on its way stays away.
        for (int wait = 0; wait < 100 && !cubes.isLoaded(feet); wait++) {
            LockSupport.parkNanos(50_000_000);
            for (int cy = (to >> 4) - 1; cy <= (from >> 4) + 1; cy++) cubes.loadNow(x >> 4, cy, z >> 4);
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = from; y >= to; y--) {
            BlockState state = level.getBlockState(pos.set(x, y, z));
            if (!state.getFluidState().isEmpty()) return null;
            if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) return null;
            if (!Block.isFaceFull(state.getCollisionShape(level, pos), Direction.UP)) continue;
            Vec3 spot = new Vec3(x + 0.5, y + 1, z + 0.5);
            return level.noCollision(null, EntityTypes.PLAYER.getDimensions().makeBoundingBox(spot), true) ? spot : null;
        }
        return null;
    }
}
