package dev.elysium.map;

import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeKey;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/** Reads of the client's cubes. Only for a cubic world. */
final class CubicClient {
	/** Cubes above and below the ground looked through. */
	private static final int REACH = 2;

	private CubicClient() {
	}

	/** The block entities near the ground of a chunk column, or null while its ground isn't loaded. */
	static @Nullable Map<BlockPos, BlockEntity> blockEntities(Level level, int x, int z) {
		CubeWorld cubes = CubicLevel.of(level);
		int[] tops = cubes == null ? null : cubes.columnTops(x, z);
		if (tops == null) return null;
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		for (int top : tops) {
			low = Math.min(low, top >> 4);
			high = Math.max(high, top >> 4);
		}
		Map<BlockPos, BlockEntity> found = new HashMap<>();
		for (int y = low - REACH; y <= high + REACH; y++) {
			Cube cube = cubes.cube(CubeKey.pack(x, y, z));
			if (cube != null) found.putAll(cube.blockEntities());
			else if (y >= low && y <= high) return null;
		}
		return found;
	}
}
