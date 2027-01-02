package dev.elysium.map;

import folk.sisby.surveyor.ServerSummary;
import folk.sisby.surveyor.Surveyor;
import folk.sisby.surveyor.SurveyorExploration;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.config.NetworkMode;
import folk.sisby.surveyor.config.SystemMode;
import folk.sisby.surveyor.landmark.Landmark;
import folk.sisby.surveyor.landmark.WorldLandmarks;
import folk.sisby.surveyor.landmark.component.LandmarkComponentTypes;
import folk.sisby.surveyor.mixin.AccessAbstractBlock;
import folk.sisby.surveyor.structure.WorldStructures;
import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.surveyor.terrain.RegionSummary;
import folk.sisby.surveyor.terrain.WorldTerrain;
import folk.sisby.surveyor.util.RegionPos;
import folk.sisby.surveyor.util.RegistryPalette;
import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeKey;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.CubeGenerator;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

/**
 * Records a cubic world, whose vanilla chunks are empty. {@link dev.elysium.map.mixin.CubeWorldMixin} reports cubes that
 * arrive and blocks that change; a moment later the 16 x 16 column is read from the top down to its first floor, by the
 * rules {@link ChunkSummary} has for a world with a sky. Unlike ordinary chunks, the server records for everyone and sends
 * the result, so an edit reaches the map without a reload. Server thread only.
 *
 * <p>Cubes load only near a player's own height, so part of a column may be out of reach. What was known there is kept.
 * Block light is not recorded (always 0): nothing draws it, and asking the engine makes it light the cube.
 */
public final class CubicSurvey {
	/** Ticks between a change and reading it, so a burst is read once. */
	private static final int ARRIVED = 20, EDITED = 40;
	/** Time per tick for reading columns. At least one is read. */
	private static final long BUDGET = 1_000_000;
	private static final int SEND_PERIOD = 10, PRUNE_PERIOD = 200;
	/** Columns of blocks that must be readable before a chunk counts as seen. */
	private static final int ENOUGH = 128;

	private static final Map<ServerLevel, CubicSurvey> LEVELS = new HashMap<>();

	private static final class Column {
		int high = CubeWorld.MIN_Y >> 4; // highest cube seen with blocks in it
		int low = Integer.MIN_VALUE;     // lowest floor recorded; changes under it don't show
		boolean edited;
	}

	private final ServerLevel level;
	private final Long2ObjectMap<Column> columns = new Long2ObjectOpenHashMap<>();
	private final Map<Long, Long> due = new LinkedHashMap<>(); // column to game tick
	private final Set<ChunkPos> changed = new LinkedHashSet<>();
	private long recorded, nanos, slowest, slowestTick;

	private CubicSurvey(ServerLevel level) {
		this.level = level;
	}

	private static CubicSurvey of(ServerLevel level) {
		return LEVELS.computeIfAbsent(level, CubicSurvey::new);
	}

	/** On server stop. */
	public static void clear() {
		LEVELS.clear();
	}

	/** Chunks recorded, chunks waiting, then in microseconds: average and slowest time to record one, and the slowest tick. */
	public static double[] stats(ServerLevel level) {
		CubicSurvey survey = of(level);
		return new double[]{survey.recorded, survey.due.size(), survey.recorded == 0 ? 0 : survey.nanos / 1e3 / survey.recorded, survey.slowest / 1e3, survey.slowestTick / 1e3};
	}

	// ---- what the engine reports

	public static void cubeArrived(ServerLevel level, Cube cube) {
		CubicSurvey survey = of(level);
		long key = CubeKey.column(cube.x, cube.z);
		Column column = survey.columns.computeIfAbsent(key, k -> new Column());
		boolean empty = cube.isEmpty();
		if (!empty) column.high = Math.max(column.high, cube.y);
		// Once every floor is known, air and buried rock say nothing new.
		if (column.low != Integer.MIN_VALUE && (empty || (cube.y << 4) + 15 < column.low)) return;
		survey.due.putIfAbsent(key, survey.now() + ARRIVED);
	}

	public static void blockChanged(ServerLevel level, BlockPos pos) {
		CubicSurvey survey = of(level);
		long key = CubeKey.column(pos.getX() >> 4, pos.getZ() >> 4);
		Column column = survey.columns.computeIfAbsent(key, k -> new Column());
		column.high = Math.max(column.high, pos.getY() >> 4);
		if (pos.getY() < column.low) return;
		column.edited = true;
		survey.due.putIfAbsent(key, survey.now() + EDITED);
	}

	/** Called before the cube goes, so an edit still waiting is read while it can be. */
	public static void cubeLeaving(ServerLevel level, Cube cube) {
		CubicSurvey survey = LEVELS.get(level);
		if (survey == null) return;
		long key = CubeKey.column(cube.x, cube.z);
		Column column = survey.columns.get(key);
		if (column == null || !column.edited) return;
		survey.due.remove(key);
		survey.record(key);
	}

	/** Reads every edit still waiting, before a save. */
	public static void flush(ServerLevel level) {
		CubicSurvey survey = LEVELS.get(level);
		if (survey == null) return;
		for (long key : new ArrayList<>(survey.due.keySet())) {
			Column column = survey.columns.get(key);
			if (column == null || !column.edited) continue;
			survey.due.remove(key);
			survey.record(key);
		}
	}

	private long now() {
		return level.getServer().getTickCount();
	}

	public static void onTick(ServerLevel level) {
		if (!CubicWorld.is(level)) return;
		CubicSurvey survey = of(level);
		long now = survey.now(), start = System.nanoTime();
		Iterator<Map.Entry<Long, Long>> waiting = survey.due.entrySet().iterator();
		List<Long> ready = new ArrayList<>();
		// Edits wait longer than arrivals, so the list is only nearly in order. Look a little past the first that is not due.
		for (int early = 0; waiting.hasNext() && early < 64 && ready.size() < 64; ) {
			Map.Entry<Long, Long> next = waiting.next();
			if (next.getValue() <= now) ready.add(next.getKey());
			else early++;
		}
		WorldSummary summary = WorldSummary.of(level);
		WorldTerrain terrain = summary == null ? null : summary.terrain();
		if (terrain == null) return;
		for (long key : ready) {
			// Land recorded before may have to be read back from disk first.
			if (!terrain.getRegion(RegionPos.of(new ChunkPos(CubeKey.columnX(key), CubeKey.columnZ(key)))).prepare().isDone()) continue;
			survey.due.remove(key);
			survey.record(key);
			if (System.nanoTime() - start > BUDGET) break;
		}
		if (now % SEND_PERIOD == 0) survey.send();
		survey.slowestTick = Math.max(survey.slowestTick, System.nanoTime() - start);
		if (now % PRUNE_PERIOD == 0 && CubicLevel.of(level) instanceof CubeWorld cubes) {
			survey.columns.long2ObjectEntrySet().removeIf(e -> !survey.due.containsKey(e.getLongKey())
				&& cubes.columnTops(CubeKey.columnX(e.getLongKey()), CubeKey.columnZ(e.getLongKey())) == null);
		}
	}

	// ---- reading a column

	private void record(long key) {
		Column column = columns.get(key);
		CubeWorld cubes = CubicLevel.of(level);
		WorldSummary summary = WorldSummary.of(level);
		WorldTerrain terrain = summary == null ? null : summary.terrain();
		if (column == null || cubes == null || terrain == null || Surveyor.CONFIG.terrain == SystemMode.FROZEN) return;
		long start = System.nanoTime();
		column.edited = false;
		ChunkPos pos = new ChunkPos(CubeKey.columnX(key), CubeKey.columnZ(key));
		RegionSummary region = terrain.getRegion(RegionPos.of(pos));
		ChunkSummary old = region.get(pos);
		boolean guess = old != null && old.mayBeGuess();
		LayerSummary.Raw before = old == null ? null : old.toSingleLayer(null, null, 0); // depths are then minus the height
		RegistryPalette<Biome> biomes = region.surveyBiomes();
		RegistryPalette<Block> blocks = region.surveyBlocks();

		LayerSummary.FloorSummary[] floors = new LayerSummary.FloorSummary[256];
		int seen = 0, low = Integer.MAX_VALUE;
		for (int i = 0; i < 256; i++) { // x * 16 + z
			int x = pos.getMinBlockX() + (i >> 4), z = pos.getMinBlockZ() + (i & 15);
			LayerSummary.FloorSummary known = before == null || !before.exists().get(i) ? null
				: new LayerSummary.FloorSummary(-before.depths()[i], before.biomes()[i], before.blocks()[i], 0, before.waterDepths()[i], 0);
			int top = cubes.skyTop(x, z);
			if (known != null && !guess) top = Math.max(top, known.y());
			LayerSummary.FloorSummary floor = floor(cubes, x, z, column.high, top, known, biomes, blocks);
			if (floor != null) {
				seen++;
				low = Math.min(low, floor.y());
			}
			floors[i] = floor == null ? known : floor;
		}
		if (seen >= ENOUGH) {
			// What stands here may still have to be worked out, as in land from before a restart.
			boolean placed = old != null && !guess || !(cubes instanceof ServerCubeWorld server) || server.generator().structuresKnown(pos.x(), pos.z());
			if (!placed || !markBuildings(pos, floors, biomes, blocks)) {
				due.putIfAbsent(key, now() + EDITED);
				return;
			}
			column.low = seen == 256 ? low : Integer.MIN_VALUE;
			ChunkSummary fresh = new ChunkSummary(CubicWorld.LAYERS, floors, null);
			if (old == null || guess || !fresh.sameAs(old)) {
				terrain.put(pos, fresh);
				changed.add(pos);
			}
			if (old == null || guess) addStructures(pos);
		}
		long took = System.nanoTime() - start;
		recorded++;
		nanos += took;
		slowest = Math.max(slowest, took);
	}

	/**
	 * The first floor under the sky, or null if a cube that may hold it isn't loaded.
	 * {@code top} is the highest block known to stand in the column: unloaded cubes above it are taken for air.
	 */
	private LayerSummary.@Nullable FloorSummary floor(CubeWorld cubes, int x, int z, int high, int top, LayerSummary.@Nullable FloorSummary known, RegistryPalette<Biome> biomes, RegistryPalette<Block> blocks) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int open = 2, water = 0; // as ChunkSummary: air above, water above
		int coverY = Integer.MAX_VALUE;
		Block cover = null;
		for (int cy = Math.max(high, top >> 4); cy >= CubeWorld.MIN_Y >> 4; cy--) {
			Cube cube = cubes.cube(CubeKey.pack(x >> 4, cy, z >> 4));
			if (cube == null) {
				if (cy > top >> 4) continue;
				if (water == 0) return null;
				// A lake too deep to see the bottom of
				if (known != null && known.fluidDepth() >= water) return known;
				int y = (cy << 4) + 15;
				return new LayerSummary.FloorSummary(y, biomes.findOrAdd(level.getBiome(pos.set(x, y + 1, z)).value()), blocks.findOrAdd(Blocks.GRAVEL), 0, water, 0);
			}
			if (cube.isEmpty()) {
				open += 16;
				water = 0;
				continue;
			}
			for (int y = (cy << 4) + 15; y >= cy << 4; y--) {
				BlockState state = cube.get(x, y, z);
				Fluid fluid = state.getFluidState().getType();
				if (fluid.isSame(Fluids.WATER) || fluid.isSame(Fluids.FLOWING_WATER)) {
					water++;
					continue;
				}
				boolean shows = !state.isAir() && state.getMapColor(level, pos.set(x, y, z)) != MapColor.NONE;
				if (fluid.isSame(Fluids.EMPTY) && !((AccessAbstractBlock) state.getBlock()).isCollidable()) {
					open++;
					water = 0;
					if (open >= 2 && shows) {
						coverY = y;
						cover = state.getBlock();
					}
				} else if (coverY == y + 1) { // snow, grass or a carpet on it
					return new LayerSummary.FloorSummary(coverY, biome(cubes, x, coverY, z, cube, biomes), blocks.findOrAdd(cover), 0, water, 0);
				} else if (shows) {
					if (open >= 2) return new LayerSummary.FloorSummary(y, biome(cubes, x, y, z, cube, biomes), blocks.findOrAdd(state.getBlock()), 0, water, 0);
					open = 0;
					water = 0;
				}
			}
		}
		return null;
	}

	/** Blocks above its ground floor to which some part of a building must reach to count as standing. */
	private static final int STANDING = 3;
	private static final ResourceKey<Biome> CITY = ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("elysium_atlas", "ruined_city"));

	/** The same for what players have raised; this world has no such biome either. */
	static final String MADE = "drowned_city";
	private static final ResourceKey<Biome> RAISED = ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("elysium_atlas", MADE));
	/** Columns of a chunk that must be roofed to count: fewer is a fence, a lamp post or a heap. */
	private static final int ROOFED = 6;
	/** Blocks that lie nowhere by themselves, by name. Stone, wood and clay that the land is made of are left out. */
	private static final Pattern CRAFTED = Pattern.compile(".*(plank|brick|slab|stairs|tile|shingle|polished|smooth_|cut_|chiseled|cobble|concrete|wool|thatch|hay_block|stripped_|trapdoor|_wall|copper_block|iron_block|plaster).*");
	private static final Map<Block, Boolean> KNOWN_CRAFTED = new ConcurrentHashMap<>();

	private static boolean crafted(Block block) {
		return KNOWN_CRAFTED.computeIfAbsent(block, b -> CRAFTED.matcher(BuiltInRegistries.BLOCK.getKey(b).getPath()).matches());
	}

	/**
	 * Records the columns inside buildings as {@code ruined_city}, a biome this world doesn't otherwise have, so that maps
	 * can tell them from hills, and roofs that neither the land nor a town came with as {@link #MADE}, or as the former where
	 * they belong to a structure. Returns false if the generator can't say yet.
	 */
	private boolean markBuildings(ChunkPos pos, LayerSummary.@Nullable FloorSummary[] floors, RegistryPalette<Biome> biomes, RegistryPalette<Block> blocks) {
		if (!(CubicLevel.of(level) instanceof ServerCubeWorld cubes)) return true;
		Biome city = level.registryAccess().lookupOrThrow(Registries.BIOME).getValue(CITY);
		if (city == null) return true;
		CubeGenerator generator = cubes.generator();
		BitSet inside = new BitSet(256), roofs = new BitSet(256);
		boolean stands = false;
		try {
			for (int i = 0; i < 256; i++) {
				int ground = generator.buildingFloor(pos.getMinBlockX() + (i >> 4), pos.getMinBlockZ() + (i & 15));
				if (floors[i] == null || floors[i].fluidDepth() > 0) continue;
				if (ground == Integer.MIN_VALUE) {
					int x = pos.getMinBlockX() + (i >> 4), z = pos.getMinBlockZ() + (i & 15);
					if (crafted(blocks.view().byId(floors[i].block())) && floors[i].y() >= generator.surfaceY(x, z) + STANDING && floors[i].y() > generator.skyTopY(x, z)) roofs.set(i);
					continue;
				}
				inside.set(i);
				stands |= floors[i].y() >= ground + STANDING;
			}
		} catch (RuntimeException failure) {
			if (generator.missingData(failure)) return false;
			throw failure;
		}
		if (stands) inside.stream().forEach(i -> mark(floors, i, biomes.findOrAdd(city)));
		Biome raised = level.registryAccess().lookupOrThrow(Registries.BIOME).getValue(RAISED);
		if (raised == null || roofs.cardinality() < ROOFED) return true;
		List<BoundingBox> generated = new ArrayList<>();
		for (StructureStart start : level.structureManager().startsForStructure(pos, structure -> true)) if (start.isValid()) start.getPieces().forEach(piece -> generated.add(piece.getBoundingBox()));
		roofs.stream().forEach(i -> {
			int x = pos.getMinBlockX() + (i >> 4), z = pos.getMinBlockZ() + (i & 15);
			mark(floors, i, biomes.findOrAdd(generated.stream().anyMatch(box -> box.intersects(x, z, x, z)) ? city : raised));
		});
		return true;
	}

	private static void mark(LayerSummary.FloorSummary[] floors, int i, int biome) {
		floors[i] = new LayerSummary.FloorSummary(floors[i].y(), biome, floors[i].block(), 0, floors[i].fluidDepth(), 0);
	}

	private static int biome(CubeWorld cubes, int x, int y, int z, Cube near, RegistryPalette<Biome> biomes) {
		Holder<Biome> biome = cubes.getNoiseBiome(x >> 2, y >> 2, z >> 2);
		return biomes.findOrAdd((biome == null ? near.section.getNoiseBiome(x >> 2 & 3, 0, z >> 2 & 3) : biome).value());
	}

	private void addStructures(ChunkPos pos) {
		WorldStructures structures = WorldStructures.of(level);
		if (structures == null) return;
		for (StructureStart start : level.structureManager().startsForStructure(pos, structure -> true)) {
			if (start.isValid() && start.getChunkPos().equals(pos) && !structures.contains(level, start)) structures.put(level, start);
		}
	}

	/** Rounds in which the chunks about a player are gone through for structures. */
	private static final int ROUNDS = 8;

	/**
	 * Puts what stands about a player on their map: surface structures of which some piece is loaded. Buried ones are left
	 * for whoever goes in or looks at them, as {@link Surveyor#checkStructureExploration} finds; a few that data packs file
	 * under surface structures come along, and the sketch leaves those out by name.
	 */
	public static void visit(ServerLevel level, ServerPlayer player) {
		WorldSummary summary = WorldSummary.of(level);
		if (summary == null || summary.terrain() == null || summary.structures() == null) return;
		SurveyorExploration exploration = SurveyorExploration.of(player);
		Registry<Structure> kinds = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		ChunkPos centre = player.chunkPosition();
		int reach = Math.min(Cubic.MAX_HORIZONTAL_RADIUS, level.getServer().getPlayerList().getViewDistance());
		int round = (int) (level.getGameTime() / 8 % ROUNDS);
		if (round == 0) places(level, player, reach * 16);
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				if (dx * dx + dz * dz > reach * reach || Math.floorMod(dx + 3 * dz, ROUNDS) != round) continue;
				ChunkPos pos = new ChunkPos(centre.x() + dx, centre.z() + dz);
				if (!seen(summary.terrain(), pos)) continue;
				for (StructureStart start : level.structureManager().startsForStructure(pos, s -> s.step() == GenerationStep.Decoration.SURFACE_STRUCTURES)) {
					ResourceKey<Structure> key = kinds.getResourceKey(start.getStructure()).orElseThrow();
					if (!start.isValid() || exploration.exploredStructure(level.dimension(), key, start.getChunkPos())) continue;
					if (start.getPieces().stream().noneMatch(piece -> pos.equals(ChunkPos.containing(piece.getBoundingBox().getCenter())))) continue;
					if (!summary.structures().contains(level, start)) summary.structures().put(level, start);
					exploration.addStructure(level.dimension(), key, start.getChunkPos());
				}
			}
		}
	}

	/** Marks on the map everyone shares what the generator says it has built about a player, once the middle of it is loaded. */
	private static void places(ServerLevel level, ServerPlayer player, int reach) {
		WorldLandmarks marks = WorldLandmarks.of(level);
		if (marks == null || !(CubicLevel.of(level) instanceof ServerCubeWorld cubes)) return;
		int x = player.getBlockX(), z = player.getBlockZ();
		for (CubeGenerator.Place place : cubes.generator().places(x - reach, z - reach, x + reach, z + reach)) {
			BlockPos at = place.at();
			Identifier id = Identifier.fromNamespaceAndPath("elysium_map", "place/" + place.kind() + "/" + at.getX() + "/" + at.getZ());
			if (!level.isLoaded(at) || marks.get(WorldLandmarks.GLOBAL, id) != null) continue;
			marks.put(Landmark.global(id, b -> b.add(LandmarkComponentTypes.POS, at).add(LandmarkComponentTypes.NAME, Component.translatable("map.elysium_map." + place.kind()))));
		}
	}

	/** Whether a chunk's blocks have been read, not only surveyed. */
	private static boolean seen(WorldTerrain terrain, ChunkPos pos) {
		if (!terrain.getRegion(RegionPos.of(pos)).prepare().isDone()) return false;
		ChunkSummary known = terrain.get(pos);
		return known != null && !known.mayBeGuess();
	}

	// ---- telling players

	/** Marks new columns as explored by the players near them, and sends every change to all who have it on their map. */
	private void send() {
		if (changed.isEmpty()) return;
		ServerSummary server = ServerSummary.of(level.getServer());
		NetworkMode mode = Surveyor.CONFIG.networking.terrain;
		int reach = Math.min(Cubic.MAX_HORIZONTAL_RADIUS, level.getServer().getPlayerList().getViewDistance()) + 1;
		Map<ServerPlayer, Map<RegionPos, BitSet>> sending = new HashMap<>();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			SurveyorExploration exploration = SurveyorExploration.of(player);
			Map<RegionPos, BitSet> known = new HashMap<>();
			for (ChunkPos pos : changed) {
				int dx = pos.x() - player.chunkPosition().x(), dz = pos.z() - player.chunkPosition().z();
				if (player.level() == level && dx * dx + dz * dz <= reach * reach || exploration.exploredChunk(level.dimension(), pos)) {
					known.computeIfAbsent(RegionPos.of(pos), k -> new BitSet(1024)).set(RegionPos.chunkToBit(pos));
				}
			}
			if (known.isEmpty()) continue;
			known.forEach((region, set) -> {
				BitSet explored = exploration.chunks().get(level.dimension(), region);
				if (explored == null) exploration.chunks().put(level.dimension(), region, explored = new BitSet(1024));
				explored.or(set);
			});
			if (!mode.atLeast(NetworkMode.SOLO)) {
				sending.put(player, Map.of());
				continue;
			}
			for (ServerPlayer friend : server.getSharingPlayers(Surveyor.getUuid(player), mode, true)) {
				Map<RegionPos, BitSet> all = sending.computeIfAbsent(friend, k -> new HashMap<>());
				known.forEach((region, set) -> all.computeIfAbsent(region, k -> new BitSet(1024)).or(set));
			}
		}
		WorldSummary summary = WorldSummary.of(level);
		sending.forEach((player, regions) -> regions.forEach((region, set) -> {
			// The host of a single player world reads the server's own records.
			if (level.getServer().isSingleplayerOwner(player.nameAndId())) SurveyorExploration.of(player).updateClientForMergeRegion(summary, region, set);
			else summary.terrain().sendUpdateForRegion(region, player, set);
		}));
		changed.clear();
	}

	// ---- land nobody has loaded

	/** Ground height, top of any water over it, and biome of a column from the generator. Any thread. */
	record Ground(int floor, int surface, Holder<Biome> biome) {
	}

	/** Null while the generator's data can't be had. */
	static @Nullable Ground ground(ServerLevel level, int x, int z) {
		if (!(CubicLevel.of(level) instanceof ServerCubeWorld cubes)) return null;
		CubeGenerator generator = cubes.generator();
		try {
			int floor = generator.surfaceY(x, z), surface = Math.max(floor, generator.waterY(x, z));
			Holder<Biome> biome = generator.biome(x, surface, z);
			return new Ground(floor, surface, biome != null ? biome : level.getUncachedNoiseBiome(x >> 2, 0, z >> 2));
		} catch (RuntimeException failure) {
			if (generator.missingData(failure)) return null;
			throw failure;
		}
	}
}
