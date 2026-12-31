package dev.elysium.map;

import folk.sisby.surveyor.Surveyor;
import folk.sisby.surveyor.SurveyorExploration;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.DimensionSupport;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.surveyor.terrain.RegionSummary;
import folk.sisby.surveyor.terrain.WorldTerrain;
import folk.sisby.surveyor.util.RegionPos;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Puts land on the map as far as a player can see it, which with Distant Horizons is much further than the chunks the
 * server loads. No chunk is generated: the biome and ground height at points across each chunk come from the atlas data
 * (or, in other worlds, from the world generator at one point), on one low-priority thread. A chunk that is later loaded is recorded properly and replaces this.
 * In a cubic world the heights come from its generator, at the same points.
 * In an atlas world's Nether the survey is {@link NetherSurvey}'s, over its own, shorter radius.
 */
public final class FarSurvey {
	private static final int BATCH = 256, PERIOD = 10;
	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Elysium far survey");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});
	private static List<int[]> offsets = List.of();
	private static int offsetsRadius = -1;
	private static volatile boolean busy;

	private record Point(int floor, int surface, Holder<Biome> biome) {
	}

	private record Surveyed(ChunkPos pos, Point[] points) {
	}

	private FarSurvey() {
	}

	/** Chunk offsets within the radius, nearest first. */
	private static List<int[]> offsets(int radius) {
		if (radius != offsetsRadius) {
			List<int[]> list = new ArrayList<>();
			for (int x = -radius; x <= radius; x++) {
				for (int z = -radius; z <= radius; z++) {
					if (x * x + z * z <= radius * radius) list.add(new int[]{x, z});
				}
			}
			list.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
			offsets = list;
			offsetsRadius = radius;
		}
		return offsets;
	}

	public static void onTick(ServerLevel level) {
		if (busy || level.getGameTime() % PERIOD != 0) return;
		boolean nether = NetherSurvey.applies(level);
		if (!nether && level.dimension() != Level.OVERWORLD) return;
		boolean cubic = CubicWorld.is(level);
		int radius = nether ? Surveyor.CONFIG.netherRevealRadius : Surveyor.CONFIG.revealRadius;
		if (radius <= 0) return;
		ResourceKey<Level> dimension = level.dimension();
		WorldSummary summary = WorldSummary.of(level);
		WorldTerrain terrain = summary == null ? null : summary.terrain();
		if (terrain == null) return;

		for (ServerPlayer player : level.players()) {
			SurveyorExploration exploration = SurveyorExploration.of(player);
			ChunkPos here = player.chunkPosition();
			List<ChunkPos> known = new ArrayList<>(), unknown = new ArrayList<>();
			for (int[] offset : offsets(radius)) {
				ChunkPos pos = new ChunkPos(here.x() + offset[0], here.z() + offset[1]);
				if (exploration.exploredChunk(dimension, pos)) continue;
				boolean surveyed = terrain.contains(pos);
				if (surveyed && cubic && !terrain.getRegion(RegionPos.of(pos)).prepare().isDone()) continue; // Next time
				(surveyed ? known : unknown).add(pos);
				if (unknown.size() >= BATCH || known.size() >= 1024) break;
			}
			reveal(exploration, dimension, known); // Someone else's land, or a chunk surveyed before
			if (unknown.isEmpty()) continue;
			busy = true;
			ChunkGenerator generator = level.getChunkSource().getGenerator();
			RandomState random = level.getChunkSource().randomState();
			WORKER.execute(() -> {
				try {
					long start = System.nanoTime();
					List<Surveyed> surveyed = new ArrayList<>(unknown.size());
					for (ChunkPos pos : unknown) surveyed.add(nether ? netherSurvey(generator, random, pos) : survey(level, generator, random, pos));
					Surveyor.LOGGER.debug("[Elysium Map] Surveyed {} chunks in {} ms", surveyed.size(), (System.nanoTime() - start) / 1_000_000);
					if (cubic) for (ChunkPos pos : unknown) terrain.getRegion(RegionPos.of(pos)).prepare().join(); // so storing does not wait for the disk
					level.getServer().execute(() -> store(level, player, surveyed));
				} catch (Throwable e) {
					Surveyor.LOGGER.error("[Elysium Map] Far survey failed", e);
				} finally {
					busy = false;
				}
			});
			return; // One batch at a time
		}
	}

	/** Ground and water are sampled every 4 blocks, so rivers narrower than a chunk still show. */
	private static final int CELLS = 4, CELL = 16 / CELLS;

	private static Surveyed survey(ServerLevel level, ChunkGenerator generator, RandomState random, ChunkPos pos) {
		Point[] points = new Point[CELLS * CELLS]; // x * CELLS + z
		if (CubicWorld.is(level)) {
			for (int i = 0; i < points.length; i++) {
				CubicSurvey.Ground ground = CubicSurvey.ground(level, pos.getMinBlockX() + CELL / 2 + CELL * (i / CELLS), pos.getMinBlockZ() + CELL / 2 + CELL * (i % CELLS));
				if (ground == null) return null; // Asked again later
				points[i] = new Point(ground.floor(), ground.surface(), ground.biome());
			}
			return new Surveyed(pos, points);
		}
		Holder<Biome>[] biomes = null;
		for (int i = 0; i < points.length; i++) {
			int x = pos.getMinBlockX() + CELL / 2 + CELL * (i / CELLS), z = pos.getMinBlockZ() + CELL / 2 + CELL * (i % CELLS);
			int[] heights = AtlasTerrain.column(x, z, level.getSeaLevel());
			if (heights == null) {
				// Without the atlas one column of the generator stands for the whole chunk, because each is slow.
				heights = generatorColumn(level, generator, random, pos.getMiddleBlockX(), pos.getMiddleBlockZ());
				Arrays.fill(points, point(generator, random, pos.getMiddleBlockX(), pos.getMiddleBlockZ(), heights));
				break;
			}
			// The biome is the dearest lookup, and changes slowly: one for each quarter of the chunk.
			int quarter = (i / CELLS / 2) * 2 + (i % CELLS) / 2;
			if (biomes == null) biomes = quarterBiomes(level, generator, random, pos);
			points[i] = new Point(heights[0], heights[1], biomes[quarter]);
		}
		return new Surveyed(pos, points);
	}

	@SuppressWarnings("unchecked")
	private static Holder<Biome>[] quarterBiomes(ServerLevel level, ChunkGenerator generator, RandomState random, ChunkPos pos) {
		Holder<Biome>[] biomes = new Holder[4];
		for (int i = 0; i < biomes.length; i++) {
			int x = pos.getMinBlockX() + 4 + 8 * (i / 2), z = pos.getMinBlockZ() + 4 + 8 * (i % 2);
			int[] heights = AtlasTerrain.column(x, z, level.getSeaLevel());
			biomes[i] = point(generator, random, x, z, heights).biome;
		}
		return biomes;
	}

	private static final int[] NETHER_FLOOR = {NetherSurvey.BIOME_QUART * 4, NetherSurvey.BIOME_QUART * 4};

	/** Only biomes are looked up here: {@link NetherSurvey} reads the ground itself when the chunk is stored. */
	private static Surveyed netherSurvey(ChunkGenerator generator, RandomState random, ChunkPos pos) {
		Point[] points = new Point[CELLS * CELLS]; // x * CELLS + z
		for (int i = 0; i < points.length; i++) points[i] = point(generator, random, pos.getMinBlockX() + CELL * (i / CELLS), pos.getMinBlockZ() + CELL * (i % CELLS), NETHER_FLOOR);
		return new Surveyed(pos, points);
	}

	private static int[] generatorColumn(ServerLevel level, ChunkGenerator generator, RandomState random, int x, int z) {
		NoiseColumn column = generator.getBaseColumn(x, z, level, random);
		int y = level.getMaxY(), surface = Integer.MIN_VALUE;
		for (; y > level.getMinY(); y--) {
			BlockState state = column.getBlock(y);
			if (state.isAir()) continue;
			if (surface == Integer.MIN_VALUE) surface = y;
			if (state.getFluidState().isEmpty()) break;
		}
		return new int[]{y, surface == Integer.MIN_VALUE ? y : surface};
	}

	private static Point point(ChunkGenerator generator, RandomState random, int x, int z, int[] heights) {
		Holder<Biome> biome = generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(heights[1]), QuartPos.fromBlock(z), random.sampler());
		return new Point(heights[0], heights[1], biome);
	}

	private static void store(ServerLevel level, ServerPlayer player, List<Surveyed> surveyed) {
		WorldSummary summary = WorldSummary.of(level);
		WorldTerrain terrain = summary == null ? null : summary.terrain();
		if (terrain == null) return;
		int[] layers = DimensionSupport.getSummaryLayers(level);
		List<ChunkPos> stored = new ArrayList<>(surveyed.size());
		for (Surveyed chunk : surveyed) {
			if (chunk == null) continue;
			RegionSummary region = terrain.getRegion(RegionPos.of(chunk.pos));
			region.putSurveyed(chunk.pos, NetherSurvey.applies(level)
				? NetherSurvey.record(layers, chunk.pos, i -> chunk.points[i].biome.value(), null, ChunkSummary.SURVEYED, region.surveyBiomes(), region.surveyBlocks())
				: new ChunkSummary(layers, floors(region, chunk.points)));
			stored.add(chunk.pos);
		}
		if (!player.hasDisconnected()) reveal(SurveyorExploration.of(player), level.dimension(), stored);
	}

	/** Spreads each sample over its cell of the chunk. */
	private static LayerSummary.FloorSummary[] floors(RegionSummary region, Point[] points) {
		var biomes = region.surveyBiomes();
		var blocks = region.surveyBlocks();
		LayerSummary.FloorSummary[] floors = new LayerSummary.FloorSummary[256];
		for (int i = 0; i < 256; i++) { // x * 16 + z
			Point point = points.length == 1 ? points[0] : points[(i >> 4) / CELL * CELLS + (i & 15) / CELL];
			boolean water = point.surface > point.floor;
			int depth = water ? point.surface - point.floor : 0;
			Block block = water ? Blocks.GRAVEL : Blocks.GRASS_BLOCK;
			floors[i] = new LayerSummary.FloorSummary(point.floor, biomes.findOrAdd(point.biome.value()), blocks.findOrAdd(block), 0, depth, 0);
		}
		return floors;
	}

	/** Marks chunks as explored and sends them to the player and everyone sharing with them. */
	private static void reveal(SurveyorExploration exploration, ResourceKey<Level> dimension, List<ChunkPos> chunks) {
		Map<RegionPos, BitSet> regions = new HashMap<>();
		for (ChunkPos pos : chunks) regions.computeIfAbsent(RegionPos.of(pos), k -> new BitSet(1024)).set(RegionPos.chunkToBit(pos));
		regions.forEach((region, set) -> exploration.mergeRegion(dimension, region, set, false));
	}
}
