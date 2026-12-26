package dev.elysium.earth;

import io.github.pirut.chunks3.CubicEvents;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.CubeGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/**
 * Spawn points on cubes. Vanilla looks for them in chunks, which hold nothing in a cubic level.
 * Server thread only: the cubes of each spot tried are loaded at once.
 */
public final class EarthSpawn {
    /** Spots tried before falling back on the engine's own arrival search. */
    private static final int ATTEMPTS = 24;
    /** Blocks above the generated ground searched for something players built to stand on. */
    private static final int BUILT = 32;

    private EarthSpawn() {}

    public static ServerCubeWorld cubes(ServerLevel level) {
        return CubicLevel.of(level) instanceof ServerCubeWorld cubes ? cubes : null;
    }

    /** The world's first spawn point: dry, open ground about the generator's arrival point. */
    public static BlockPos initial(ServerCubeWorld cubes) {
        return BlockPos.containing(CubicEvents.arrival(cubes));
    }

    /** A place to stand within the respawn radius of a spawn point, on the blocks as they are now. */
    public static Vec3 near(ServerLevel level, ServerCubeWorld cubes, BlockPos spawn) {
        int radius = Math.max(0, level.getGameRules().get(GameRules.RESPAWN_RADIUS));
        radius = Math.min(radius, Math.max(0, Mth.floor(level.getWorldBorder().getDistanceToBorder(spawn.getX(), spawn.getZ()))));
        RandomSource random = level.getRandom();
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            int x = spawn.getX(), z = spawn.getZ();
            // The last try is the spawn point itself.
            if (attempt < ATTEMPTS - 1) {
                x += random.nextInt(radius * 2 + 1) - radius;
                z += random.nextInt(radius * 2 + 1) - radius;
            }
            Vec3 spot = stand(level, cubes, x, z, spawn.getY());
            if (spot != null) return spot;
        }
        return CubicEvents.arrivalAt(cubes, new int[]{spawn.getX(), spawn.getZ()});
    }

    /** The highest dry floor of a column that is not a tree, or null. */
    private static Vec3 stand(ServerLevel level, ServerCubeWorld cubes, int x, int z, int spawnY) {
        CubeGenerator generator = cubes.generator();
        int ground = generator.surfaceY(x, z);
        if (generator.waterY(x, z) >= ground) return null;
        // A spawn set in a mine or on a tower is kept near its own height.
        int from = Math.abs(spawnY - ground) <= BUILT ? ground + BUILT : spawnY + 8, to = Math.min(ground, spawnY) - 8;
        for (int cy = (to >> 4) - 1; cy <= (from >> 4) + 1; cy++) cubes.loadNow(x >> 4, cy, z >> 4);
        cubes.loadAround(new BlockPos(x, Math.clamp(ground, to, from), z));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = from; y >= to; y--) {
            BlockState state = level.getBlockState(pos.set(x, y, z));
            if (!state.getFluidState().isEmpty()) return null;
            if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) return null;
            if (!Block.isFaceFull(state.getCollisionShape(level, pos), Direction.UP)) continue;
            Vec3 feet = new Vec3(x + 0.5, y + 1, z + 0.5);
            return level.noCollision(null, EntityTypes.PLAYER.getDimensions().makeBoundingBox(feet), true) ? feet : null;
        }
        return null;
    }
}
