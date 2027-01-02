package dev.elysium.map;

import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.net.Throttle;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Whether a world keeps its blocks in Chunks3's cubes. Its vanilla chunks are then empty, so nothing may be read from
 * them. Safe to ask without Chunks3 installed; every other use of the engine must be behind {@link #is}.
 */
public final class CubicWorld {
	private static final boolean INSTALLED = FabricLoader.getInstance().isModLoaded("chunks3");
	/** One layer over the engine's whole height. Depths below its top stay under 32768, so they fit saved shorts. */
	public static final int[] LAYERS = {CubeWorld.MAX_Y, CubeWorld.MIN_Y};

	private CubicWorld() {
	}

	public static boolean is(ResourceKey<Level> dimension) {
		return INSTALLED && Cubic.isCubic(dimension);
	}

	public static boolean is(@Nullable Level level) {
		return level != null && is(level.dimension());
	}

	/** Whether a player's connection or the land around them has more to send, which the map lets go first. */
	public static boolean landFirst(ServerPlayer player) {
		return INSTALLED && (Throttle.allowance(player) <= 0 || CubicLevel.of(player.level()) instanceof ServerCubeWorld cubes && cubes.landWaiting());
	}

	/** Whether a block of a cubic world can be read. */
	public static boolean isLoaded(Level level, BlockPos pos) {
		CubeWorld cubes = CubicLevel.of(level);
		return cubes != null && cubes.isLoaded(pos);
	}
}
