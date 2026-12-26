package folk.sisby.surveyor.terrain;

import dev.elysium.map.CubicWorld;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;

public class DimensionSupport {
	public static final Map<ResourceKey<Level>, int[]> cache = new HashMap<>();

	private static void softAdd(DimensionType dimension, List<Integer> layers, int y) {
		if (dimension.minY() < y && y < dimension.minY() + dimension.height()) {
			layers.add(y);
		}
	}

	private static int[] getSummaryLayersInternal(Level world) {
		List<Integer> layers = new ArrayList<>();
		DimensionType dimension = world.dimensionType();
		layers.add(dimension.minY() + dimension.height() - 1);
		if (dimension.logicalHeight() != dimension.height()) {
			softAdd(dimension, layers, dimension.minY() + dimension.logicalHeight() - 2);
		}

		if (dimension.minY() + dimension.height() > 256) {
			softAdd(dimension, layers, 256);
		}

		if (dimension.hasSkyLight()) {
			softAdd(dimension, layers, world.getSeaLevel() - 2);
		}

		if (dimension.minY() < 0) {
			softAdd(dimension, layers, 0);
		}

		if (world.dimensionTypeRegistration().unwrapKey().orElseThrow() == BuiltinDimensionTypes.NETHER) {
			softAdd(dimension, layers, 70);
			softAdd(dimension, layers, 40);
		}

		layers.add(dimension.minY());
		layers.sort(Comparator.<Integer>comparingInt(ix -> ix).reversed());
		int[] outLayers = new int[layers.size()];

		for (int i = 0; i < outLayers.length; i++) {
			outLayers[i] = layers.get(i);
		}

		return outLayers;
	}

	public static int[] getSummaryLayers(Level world) {
		if (CubicWorld.is(world)) return CubicWorld.LAYERS;
		return cache.computeIfAbsent(world.dimension(), k -> getSummaryLayersInternal(world));
	}
}
