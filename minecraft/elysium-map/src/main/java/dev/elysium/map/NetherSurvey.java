package dev.elysium.map;

import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.surveyor.util.RegistryPalette;
import java.util.Arrays;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The record of a Nether chunk in an atlas world. The Nether there is the overworld inverted, and the map shows that
 * layout alone: a chunk is lava or ground, read from elysium_atlas's Nether map. Its blocks are not scanned, so the roof,
 * caverns and biome clutter stay off the map and the coasts stay clean.
 */
public final class NetherSurvey {
	/** Stand-ins that only this class records, so the map can tell its own records from scanned land. */
	public static final Block LAVA = Blocks.STRUCTURE_VOID, GROUND = Blocks.BARRIER;
	// Below the lava surface and above it. Antique Atlas draws the Nether from floors at or below y 50.
	private static final int LAVA_FLOOR = 31, GROUND_FLOOR = 39;
	// Of 16 samples. Under half, so the rivers, which are narrow causeways through the lava, survive.
	private static final int GROUND_SAMPLES = 5;

	/** Biomes drawn over lava as well as ground, because what stands there is built over or across the lava. */
	private static final Set<String> OVER_LAVA = Set.of("ice_line", "hanging_city");
	private static final Set<String> ATLAS_BIOMES = Set.of("ice_line", "hanging_city", "star_cavern", "spore_field", "great_roots");
	private static final Set<String> VANILLA_BIOMES = Set.of("nether_wastes", "crimson_forest", "warped_forest", "soul_sand_valley", "basalt_deltas");
	private static final Set<String> BOP_BIOMES = Set.of("crystalline_chasm", "erupting_inferno", "undergrowth", "visceral_heap", "withered_abyss");

	static boolean isNetherBiome(Identifier biome) {
		return switch (biome.getNamespace()) {
			case "minecraft" -> VANILLA_BIOMES.contains(biome.getPath());
			case "elysium_atlas" -> ATLAS_BIOMES.contains(biome.getPath());
			case "biomesoplenty" -> BOP_BIOMES.contains(biome.getPath());
			default -> false;
		};
	}

	/** Whether a chunk of this biome gets the biome's own drawing instead of bare ground or lava. */
	public static boolean drawsBiome(Identifier biome, boolean lava) {
		if (biome.getNamespace().equals("elysium_atlas") && OVER_LAVA.contains(biome.getPath())) return true;
		return !lava && isNetherBiome(biome) && !biome.getPath().equals("nether_wastes");
	}

	private NetherSurvey() {
	}

	public static boolean applies(Level level) {
		return level.dimension() == Level.NETHER && AtlasTerrain.netherActive();
	}

	public static ChunkSummary record(int[] layers, ChunkPos pos, Biome biome, RegistryPalette<Biome> biomes, RegistryPalette<Block> blocks) {
		int ground = 0, inside = 0;
		for (int x = 2; x < 16; x += 4) {
			for (int z = 2; z < 16; z += 4) {
				double weight = AtlasTerrain.netherGround(pos.getMinBlockX() + x, pos.getMinBlockZ() + z);
				if (weight >= 0) inside++;
				if (weight >= 0.5) ground++;
			}
		}
		LayerSummary.FloorSummary[] floors = new LayerSummary.FloorSummary[256];
		if (inside > 0) { // Off the map is solid rock: no floor at all, which draws as bedrock
			boolean land = ground >= GROUND_SAMPLES;
			Arrays.fill(floors, new LayerSummary.FloorSummary(land ? GROUND_FLOOR : LAVA_FLOOR, biomes.findOrAdd(biome), blocks.findOrAdd(land ? GROUND : LAVA), 0, 0, 0));
		}
		return new ChunkSummary(layers, floors);
	}
}
