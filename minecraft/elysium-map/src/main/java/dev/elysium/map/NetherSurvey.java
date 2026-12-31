package dev.elysium.map;

import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.DimensionSupport;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.surveyor.util.RegistryPalette;
import folk.sisby.surveyor.util.ChunkUtil;
import java.util.BitSet;
import java.util.Set;
import java.util.function.IntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

/**
 * The record of a Nether chunk in an atlas world. The Nether there is the overworld inverted, and the map shows that
 * layout alone: each column is lava or ground, read from elysium_atlas's Nether map. Its blocks are not scanned, so the roof,
 * caverns and islets of loose rock stay off the map and the coasts stay clean. {@link NetherPage} is the client's side.
 */
public final class NetherSurvey {
	/** Stand-ins that only this class records, so the map can tell its own records from scanned land. */
	public static final Block LAVA = Blocks.STRUCTURE_VOID, GROUND = Blocks.BARRIER, RISEN = Blocks.LIGHT;
	/** The top of the lava, as in elysium_atlas (NetherMap.LAVA_Y). */
	private static final int LAVA_Y = 32;
	/** How far above the lava something to stand on still counts as rising out of it, and not as hanging over it. */
	private static final int RISE = 16;
	/** One height for all, which takes less room. Antique Atlas's tiles read the Nether from floors at or below y 50. */
	private static final int FLOOR = 39;
	/** The height biomes are read at, in fours: where one walks, below the roof's own biomes. */
	static final int BIOME_QUART = 10;

	/** Biomes drawn over lava as well as ground, because what stands there is built over or across the lava. */
	private static final Set<String> OVER_LAVA = Set.of("ice_line", "hanging_city");
	private static final Set<String> ATLAS_BIOMES = Set.of("ice_line", "hanging_city", "star_cavern", "spore_field", "great_roots",
		"folded_ground", "slag_terraces", "alpha_islands");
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

	/** The frozen river that travellers ride. */
	static boolean isLine(Identifier biome) {
		return biome.getNamespace().equals("elysium_atlas") && biome.getPath().equals("ice_line");
	}

	/** A place, so it must not show before somebody has been there. */
	static boolean isCity(Identifier biome) {
		return biome.getNamespace().equals("elysium_atlas") && biome.getPath().equals("hanging_city");
	}

	private NetherSurvey() {
	}

	public static boolean applies(Level level) {
		return level.dimension() == Level.NETHER && AtlasTerrain.netherActive();
	}

	/** Whether the server alone records this level: a player's own game does not have the map of a 1:1 world's Nether. */
	public static boolean leftToServer(Level level) {
		return level.dimension() == Level.NETHER && CubicWorld.is(Level.OVERWORLD);
	}

	/**
	 * Lava or ground for every column, and the biome of every 4 x 4 of them, by the middle of each.
	 *
	 * @param risen which columns, x * 16 + z, have footing over the lava, or null where nobody has been to see
	 * @param airCount the loaded chunk's, or {@link ChunkSummary#SURVEYED} for one nobody has been near
	 */
	public static ChunkSummary record(int[] layers, ChunkPos pos, IntFunction<Biome> biomeOf, @Nullable BitSet risen, int airCount, RegistryPalette<Biome> biomes, RegistryPalette<Block> blocks) {
		int lava = blocks.findOrAdd(LAVA), ground = blocks.findOrAdd(GROUND), stand = risen == null || risen.isEmpty() ? lava : blocks.findOrAdd(RISEN);
		int[] biome = new int[16];
		for (int i = 0; i < 16; i++) biome[i] = biomes.findOrAdd(biomeOf.apply(i));
		LayerSummary.FloorSummary[] floors = new LayerSummary.FloorSummary[256];
		for (int i = 0; i < 256; i++) { // x * 16 + z
			double weight = AtlasTerrain.netherGround(pos.getMinBlockX() + (i >> 4), pos.getMinBlockZ() + (i & 15));
			if (weight < 0) continue; // Off the map is solid rock: no floor, which stays blank
			floors[i] = new LayerSummary.FloorSummary(FLOOR, biome[(i >> 6) * 4 + ((i & 15) >> 2)], weight >= 0.5 ? ground : risen != null && risen.get(i) ? stand : lava, 0, 0, 0);
		}
		return new ChunkSummary(layers, floors, airCount);
	}

	/** The columns, x * 16 + z, where one can stand a little above the height of the lava: folded ground, slag, a wreck. */
	private static BitSet risen(LevelChunk chunk) {
		BitSet risen = new BitSet(256);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < 256; i++) {
			int open = 0;
			for (int y = LAVA_Y + RISE + 2; y >= LAVA_Y - 1; y--) {
				BlockState state = chunk.getBlockState(at.set(chunk.getPos().getMinBlockX() + (i >> 4), y, chunk.getPos().getMinBlockZ() + (i & 15)));
				if (!state.isSolidRender()) open = state.getFluidState().isEmpty() ? open + 1 : 0;
				else if (open >= 2) {
					risen.set(i);
					break;
				} else open = 0;
			}
		}
		return risen;
	}

	/** The record of a loaded chunk. */
	public static ChunkSummary record(Level level, LevelChunk chunk, RegistryPalette<Biome> biomes, RegistryPalette<Block> blocks) {
		int x = QuartPos.fromBlock(chunk.getPos().getMinBlockX()), z = QuartPos.fromBlock(chunk.getPos().getMinBlockZ());
		return record(DimensionSupport.getSummaryLayers(level), chunk.getPos(), i -> chunk.getNoiseBiome(x + (i >> 2), BIOME_QUART, z + (i & 3)).value(), risen(chunk),
			ChunkUtil.airCount(chunk), biomes, blocks);
	}
}
