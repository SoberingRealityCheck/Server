package dev.elysium.map;

import folk.sisby.antique_atlas.FeatureTiles;
import folk.sisby.antique_atlas.TerrainTileProvider;
import folk.sisby.antique_atlas.TerrainTiling;
import folk.sisby.antique_atlas.TileElevation;
import folk.sisby.antique_atlas.reloader.BiomeTileProviders;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.surveyor.terrain.WorldTerrain;
import folk.sisby.surveyor.util.RegistryPalette;
import it.unimi.dsi.fastutil.Pair;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Chooses overworld tiles for our terrain.
 * The original rule sorts land by height above the sea, which puts nearly all of our land in the top step. Here the step is
 * the relief (highest minus lowest ground) of a chunk's own cell of 4 x 4 chunks. Mountain drawings are kept for crests:
 * cells with ground falling away on two opposite sides, in a deep 3 x 3 window. A tile therefore depends on its neighbours, so chunks are read first and
 * tiles are chosen after.
 */
public final class SurfaceTiling {
	private static final int CELL_SHIFT = 2; // 4 x 4 chunks
	private static final int TOP_Y = 999;
	/** Land at its true height, one block to the metre. */
	private static final boolean TALL = CubicWorld.is(Level.OVERWORLD);
	private static final int SEA_LEVEL = TALL ? 0 : 63;
	/** Blocks of relief within a cell (64 blocks) at which land becomes LOW, MID, HIGH and PEAK. */
	private static final int[] RELIEF_STEPS = {5, 10, 20, 32};
	/** A crest is drawn as mountains if the window around it spans this much (about 700 m) and its top is this far above both opposite neighbours. */
	private static final int RIDGE_SPAN = 48, RIDGE_FALL = 3;
	private static final int[][] SIDES = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
	/** Heights above the sea at which the steepest land is drawn as mountains, whatever its biome. About 800, 1500, 1900 and 2600 m. */
	private static final int DRY_ROCK = TALL ? 800 : 53, HIGH_FOREST = TALL ? 1500 : 100, ROCK = TALL ? 1900 : 127, SNOW_PEAKS = TALL ? 2600 : 173;
	/** Water columns from which a chunk is a lake or sea, and from which its water is worth drawing. Our widest rivers are 14 blocks (224). */
	private static final int OPEN_WATER = 240, MIN_CHANNEL = 4, MIN_MOUTH = 48, MAX_BROKEN = 40;

	private static final Set<String> WOODS = Set.of("forest", "birch_forest", "old_growth_birch_forest", "dark_forest", "flower_forest");
	private static final Set<String> CONIFERS = Set.of("taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga", "windswept_forest", "windswept_hills", "grove", "snowy_taiga", "snowy_slopes");
	private static final Set<String> DRY = Set.of("plains", "sunflower_plains", "meadow", "savanna", "desert", "badlands");

	/** What one chunk holds. water has a bit per column (z * 16 + x) and is null without water. */
	private record Chunk(Identifier look, boolean land, short low, short high, short middle, int waterCount, boolean waterWins, boolean icy, long @Nullable [] water, short @Nullable [] roofs, boolean guess, @Nullable Identifier biome, short @Nullable [] cells, float trees, long @Nullable [] built, int roof, int made) {
	}

	/** Blocks above the streets at which a column counts as a building. */
	private static final int STOREY = 4;
	/** From this many chunks per tile, a city is a tile drawing like any forest. */
	public static final int CITY_TILE_CHUNKS = 32;
	/** City chunks a tile needs, so a stray corner of a city does not claim it. */
	private static final int CITY_TILE_MIN = 48, REGION_SHIFT = 5;
	private static final Identifier CITY_GROUND = Identifier.fromNamespaceAndPath("antique_atlas", "feature/city_ground");
	private static final Set<String> CITY = Set.of("ruined_city", "drowned_city"); // city_park keeps its trees

	private final Long2ObjectMap<Chunk> chunks = new Long2ObjectOpenHashMap<>();
	private final Long2ObjectMap<int[]> cells = new Long2ObjectOpenHashMap<>(); // lowest and highest ground
	private final LongLinkedOpenHashSet dirtyCells = new LongLinkedOpenHashSet();
	private final Long2ObjectMap<long[]> channels = new Long2ObjectOpenHashMap<>();
	private final LongOpenHashSet city = new LongOpenHashSet();
	private final Long2ObjectMap<long[]> footprints = new Long2ObjectOpenHashMap<>();
	private final Long2IntOpenHashMap cityCounts = new Long2IntOpenHashMap(); // city chunks per 32 x 32 chunks

	/** What {@link SketchPainter} draws from, read on its thread. */
	private final Map<Long, SketchPainter.Patch> patches = new ConcurrentHashMap<>();
	/** When each square of 16 x 16 chunks last changed, counted in chunks read, and the same of squares 16 and 256 times as wide. */
	private final Long2LongOpenHashMap[] changed = {new Long2LongOpenHashMap(), new Long2LongOpenHashMap(), new Long2LongOpenHashMap()};
	private final FarLand far = new FarLand();
	private @Nullable NetherPage nether;
	/** Marks other mods put on the map for everyone, drawn in the sketch's own hand. */
	private final Map<Identifier, SketchPainter.Mark> signs = new ConcurrentHashMap<>();
	private long stamp;
	/** Structures to mark, by their starting chunk. */
	private final Map<Long, SketchPainter.Mark> structures = new ConcurrentHashMap<>();

	private final PlaceNames places;

	public SurfaceTiling(PlaceNames places) {
		this.places = places;
	}

	private static long key(int x, int z) {
		return ChunkPos.pack(x, z);
	}

	/** Reads a chunk. Returns false when the recorder has no data for it. */
	public boolean add(WorldSummary summary, ChunkPos pos) {
		WorldTerrain terrain = summary.terrain();
		ChunkSummary recorded = terrain == null ? null : terrain.get(pos);
		if (recorded == null) return false;
		// A guess is FarSurvey's record of land nobody has loaded: natural ground from the atlas, with nothing built on it.
		boolean guess = Integer.valueOf(ChunkSummary.SURVEYED).equals(recorded.getAirCount());
		Chunk chunk = read(recorded.toSingleLayer(null, null, TOP_Y), terrain.getBiomePalette(pos), terrain.getBlockPalette(pos), guess);
		chunks.put(key(pos.x(), pos.z()), chunk);
		places.set(pos, chunk.biome);
		if (chunk.cells != null) {
			patches.put(key(pos.x(), pos.z()), new SketchPainter.Patch(chunk.cells, chunk.water, chunk.trees, MapArt.growth(chunk.look, chunk.biome), chunk.roofs != null, chunk.built, chunk.roof));
			change(pos.x(), pos.z());
		}
		int columns = 0;
		if (chunk.built != null) for (long bits : chunk.built) columns += Long.bitCount(bits);
		far.buildings().put(pos.x(), pos.z(), columns, chunk.made, chunk.roof - chunk.middle);
		if (chunk.roofs == null ? city.remove(key(pos.x(), pos.z())) : city.add(key(pos.x(), pos.z()))) {
			cityCounts.addTo(key(pos.x() >> REGION_SHIFT, pos.z() >> REGION_SHIFT), chunk.roofs == null ? -1 : 1);
		}
		// A chunk's streets set the level for its neighbours too.
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) footprints.remove(key(pos.x() + dx, pos.z() + dz));
		}

		int cellX = pos.x() >> CELL_SHIFT, cellZ = pos.z() >> CELL_SHIFT;
		int[] range = {Integer.MAX_VALUE, Integer.MIN_VALUE};
		int size = 1 << CELL_SHIFT;
		for (int x = cellX * size; x < (cellX + 1) * size; x++) {
			for (int z = cellZ * size; z < (cellZ + 1) * size; z++) {
				Chunk other = chunks.get(key(x, z));
				if (other == null) continue;
				range[0] = Math.min(range[0], other.low);
				range[1] = Math.max(range[1], other.high);
			}
		}
		cells.put(key(cellX, cellZ), range);
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) dirtyCells.add(key(cellX + dx, cellZ + dz));
		return true;
	}

	/** Chooses tiles again for up to this many changed cells. */
	public void update(int limit, BiConsumer<ChunkPos, Pair<TerrainTileProvider, TileElevation>> output) {
		for (int n = 0; n < limit && !dirtyCells.isEmpty(); n++) {
			long cell = dirtyCells.removeFirstLong();
			if (!cells.containsKey(cell)) continue;
			int cellX = ChunkPos.getX(cell), cellZ = ChunkPos.getZ(cell);
			TileElevation relief = relief(cellX, cellZ);
			boolean crest = crest(cellX, cellZ);
			int size = 1 << CELL_SHIFT;
			for (int x = cellX * size; x < (cellX + 1) * size; x++) {
				for (int z = cellZ * size; z < (cellZ + 1) * size; z++) {
					Chunk chunk = chunks.get(key(x, z));
					if (chunk != null) output.accept(new ChunkPos(x, z), choose(chunk, x, z, relief, crest));
				}
			}
		}
	}

	/** Reads a chunk of the Nether where it mirrors the overworld. Returns false for any other. */
	public boolean addNether(WorldSummary summary, ChunkPos pos) {
		if (nether == null) nether = new NetherPage();
		NetherPage.Read read = nether.add(summary, pos);
		if (read == null) return false;
		places.set(pos, read.biome());
		patches.put(key(pos.x(), pos.z()), read.patch());
		change(pos.x(), pos.z());
		return true;
	}

	/** Whether this is such a Nether, and some of it is known. */
	public boolean isMirror() {
		return nether != null && !nether.isEmpty();
	}

	public SketchPainter.Page page() {
		return isMirror() ? SketchPainter.Page.NETHER : TALL ? SketchPainter.Page.TALL : SketchPainter.Page.LAND;
	}

	public SketchPainter.Patch patch(int x, int z) {
		return patches.get(key(x, z));
	}

	/** Marks a structure, if it is one that shows above ground. */
	public void addStructure(Identifier structure, ChunkPos pos) {
		SketchPainter.Sign sign = sign(structure.getPath());
		if (sign == null) return;
		structures.put(key(pos.x(), pos.z()), new SketchPainter.Mark(pos.getMinBlockX() + 8, pos.getMinBlockZ() + 8, sign));
		change(pos.x(), pos.z());
	}

	private void change(int chunkX, int chunkZ) {
		stamp++;
		for (int i = 0; i < changed.length; i++) changed[i].put(key(chunkX >> 4 * i + 4, chunkZ >> 4 * i + 4), stamp);
	}

	/** Takes in distant land the server has sent. */
	public void see(Vista vista) {
		far.put(vista);
		places.setVista(vista.key(), far.places(vista.key()));
		int chunks = Vista.WIDTH / 16;
		// And the edges of the squares round it, whose rivers may join up with it
		for (int x = -16; x <= chunks; x += 16) for (int z = -16; z <= chunks; z += 16) change(vista.x * chunks + x, vista.z * chunks + z);
	}

	public SketchPainter.Far far() {
		return isMirror() ? nether : far;
	}

	/** The name of the place at a block. */
	public PlaceNames.@Nullable Place placeAt(int x, int z) {
		PlaceNames.Place near = places.at(x >> 4, z >> 4);
		return near != null ? near : places.named(far.nameAt(x, z));
	}

	/** The height of the land or water at a block, or NaN where nobody has looked. */
	public float heightAt(int x, int z) {
		return isMirror() ? Float.NaN : SketchPainter.groundAt(this::patch, far, x, z, 1);
	}

	/** What the sketch draws for a landmark, or null for one that keeps its own texture. */
	public static SketchPainter.@Nullable Sign signOf(Identifier landmark) {
		if (landmark.getNamespace().equals("elysium_map")) {
			String[] path = landmark.getPath().split("/");
			return path[0].equals("place") && path.length > 1 ? switch (path[1]) {
				case "castle" -> SketchPainter.Sign.CASTLE;
				case "village" -> SketchPainter.Sign.VILLAGE;
				case "hall" -> SketchPainter.Sign.HALL;
				case "battlefield" -> SketchPainter.Sign.BATTLEFIELD;
				default -> SketchPainter.Sign.RUIN;
			} : null;
		}
		if (!landmark.getNamespace().equals("elysium_atlas")) return null;
		if (landmark.getPath().startsWith("gate/")) return SketchPainter.Sign.GATE;
		return landmark.getPath().startsWith("warp_tower/") ? SketchPainter.Sign.TOWER : null;
	}

	/** Puts a landmark into the sketch, moves it, or with a null position takes it out. */
	public void sign(Identifier landmark, @Nullable BlockPos pos) {
		SketchPainter.Sign sign = signOf(landmark);
		if (sign == null) return;
		SketchPainter.Mark old = pos == null ? signs.remove(landmark) : signs.put(landmark, new SketchPainter.Mark(pos.getX(), pos.getZ(), sign));
		if (old != null) change(old.x() >> 4, old.z() >> 4);
		if (pos != null) change(pos.getX() >> 4, pos.getZ() >> 4);
	}

	private static SketchPainter.@Nullable Sign sign(String name) {
		if (name.equals("fortress")) return SketchPainter.Sign.FORTRESS;
		if (name.equals("bastion_remnant")) return SketchPainter.Sign.BASTION;
		if (name.matches(".*(mineshaft|stronghold|buried|ancient_city|trial_chamber|dungeon|fossil|geode|underground|ruined_portal|nether|bastion|fortress|end_city).*")) return null;
		if (name.matches(".*(station|warp|elevator).*")) return SketchPainter.Sign.STATION;
		if (name.matches(".*(shipwreck|ship|boat|wreck).*")) return SketchPainter.Sign.SHIP;
		if (name.matches(".*(temple|pyramid|monument|mansion|sanctum|shrine).*")) return SketchPainter.Sign.TEMPLE;
		if (name.matches(".*(village|town|settlement|hamlet|farm|cottage|house|cabin).*")) return SketchPainter.Sign.HOUSES;
		if (name.matches(".*(camp|outpost|tent|igloo|hut).*")) return SketchPainter.Sign.TENT;
		return SketchPainter.Sign.RUIN;
	}

	public Iterable<SketchPainter.Mark> marks() {
		if (signs.isEmpty()) return structures.values();
		List<SketchPainter.Mark> all = new ArrayList<>(structures.values());
		all.addAll(signs.values());
		return all;
	}

	public long stamp() {
		return stamp;
	}

	/** Whether any chunk in the rectangle may have been read after the given stamp. */
	public boolean changedSince(long since, int x0, int z0, int x1, int z1) {
		int level = 0;
		while (level < changed.length - 1 && x1 - x0 >> 4 * level + 4 > 24) level++;
		int shift = 4 * level + 4;
		for (int x = x0 >> shift; x <= x1 >> shift; x++) {
			for (int z = z0 >> shift; z <= z1 >> shift; z++) {
				if (changed[level].get(key(x, z)) > since) return true;
			}
		}
		return false;
	}

	/** Chunks of baked cities, packed positions. */
	public LongSet city() {
		return city;
	}

	/** Whether the square of step x step chunks at (x, z), aligned to step, holds enough city to be drawn as one. */
	public boolean isCity(int x, int z, int step) {
		if (step < CITY_TILE_CHUNKS) return false;
		int count = 0;
		for (int dx = 0; dx < step; dx += 1 << REGION_SHIFT) {
			for (int dz = 0; dz < step; dz += 1 << REGION_SHIFT) {
				count += cityCounts.get(key((x + dx) >> REGION_SHIFT, (z + dz) >> REGION_SHIFT));
			}
		}
		return count >= CITY_TILE_MIN;
	}

	/** Which columns of a city chunk stand a storey above the streets around it (z * 16 + x), or null outside cities. */
	public long @Nullable [] footprint(int x, int z) {
		long key = key(x, z);
		long[] known = footprints.get(key);
		if (known != null) return known;
		if (!city.contains(key)) return null;
		Chunk chunk = chunks.get(key);
		int street = Integer.MAX_VALUE; // the lowest ground close by, so hills don't count as buildings
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				Chunk near = chunks.get(key(x + dx, z + dz));
				if (near != null && !near.guess && near.low != Short.MAX_VALUE) street = Math.min(street, near.low);
			}
		}
		street = Math.max(street, SEA_LEVEL);
		short[] roofs = chunk.roofs;
		long[] mask = new long[4];
		for (int i = 0; i < 256; i++) {
			if (roofs[i] >= street + STOREY) mask[i >> 6] |= 1L << (i & 63);
		}
		footprints.put(key, mask);
		return mask;
	}

	public boolean isSettled() {
		return dirtyCells.isEmpty();
	}

	/** Water columns of a chunk with a river or stream too narrow for a water tile, or null. */
	public long @Nullable [] channel(int x, int z) {
		return channels.get(key(x, z));
	}

	private TileElevation relief(int cellX, int cellZ) {
		int[] range = cells.get(key(cellX, cellZ));
		int step = 0;
		while (step < RELIEF_STEPS.length && range[1] - range[0] >= RELIEF_STEPS[step]) step++;
		return TileElevation.values()[step];
	}

	/** A ridge or summit: deep country around it, and ground falling away on two opposite sides. */
	private boolean crest(int cellX, int cellZ) {
		int top = cells.get(key(cellX, cellZ))[1];
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		boolean falls = false;
		for (int[] side : SIDES) {
			int[] one = cells.get(key(cellX + side[0], cellZ + side[1]));
			int[] other = cells.get(key(cellX - side[0], cellZ - side[1]));
			for (int[] range : new int[][]{one, other}) {
				if (range == null) continue;
				low = Math.min(low, range[0]);
				high = Math.max(high, range[1]);
			}
			falls |= one != null && other != null && top - one[1] >= RIDGE_FALL && top - other[1] >= RIDGE_FALL;
		}
		return falls && Math.max(high, top) - low >= RIDGE_SPAN;
	}

	private Pair<TerrainTileProvider, TileElevation> choose(Chunk chunk, int x, int z, TileElevation relief, boolean crest) {
		BiomeTileProviders providers = BiomeTileProviders.getInstance();
		channels.remove(key(x, z));
		if (chunk.roofs != null) {
			// Streets are bare paper with the buildings drawn over it (CityRenderer). Flooded blocks stay water.
			boolean flooded = chunk.waterCount >= OPEN_WATER || chunk.waterWins;
			return Pair.of(providers.getTileProvider(flooded ? FeatureTiles.WATER : CITY_GROUND), flooded ? null : TileElevation.VALLEY);
		}
		if (chunk.waterCount >= MIN_CHANNEL) {
			boolean open = chunk.waterCount >= OPEN_WATER;
			// A shore chunk is part water, and so is a river chunk. Open water next to it tells them apart.
			if (open || chunk.waterWins && touchesOpenWater(x, z) || chunk.waterWins && !reachesNeighbour(chunk.water)) {
				return Pair.of(providers.getTileProvider(chunk.icy ? FeatureTiles.ICE : FeatureTiles.WATER), null);
			}
			if (isChannel(chunk, x, z)) channels.put(key(x, z), chunk.water);
		}
		if (!chunk.land) return Pair.of(providers.getTileProvider(chunk.look), null);
		return Pair.of(providers.getTileProvider(mountainLook(chunk.look, chunk.middle - SEA_LEVEL, relief, crest)), relief);
	}

	private static Identifier mountainLook(Identifier look, int height, TileElevation relief, boolean crest) {
		if (!look.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) return look;
		String name = look.getPath();
		boolean steep = relief.compareTo(TileElevation.HIGH) >= 0;
		// Meadow tiles are plateaus with cliffs, which low flat land doesn't have.
		if (!steep && name.equals("meadow")) return Biomes.PLAINS.identifier();
		if (!crest) {
			// These biomes' own drawings are mountains. Off the crests they are drawn as what grows there.
			return switch (name) {
				case "windswept_forest" -> Biomes.FOREST.identifier();
				case "grove", "snowy_slopes" -> Biomes.TAIGA.identifier();
				case "stony_peaks", "jagged_peaks", "frozen_peaks" -> steep ? Biomes.WINDSWEPT_HILLS.identifier() : Biomes.PLAINS.identifier();
				default -> look;
			};
		}
		boolean woods = WOODS.contains(name), dry = DRY.contains(name);
		if (!woods && !dry && !CONIFERS.contains(name)) return look;
		if (height > SNOW_PEAKS) return Identifier.withDefaultNamespace("jagged_peaks");
		if (height > ROCK || dry && height > DRY_ROCK) return Identifier.withDefaultNamespace("stony_peaks");
		if (woods) return Identifier.withDefaultNamespace(height > HIGH_FOREST ? "grove" : "windswept_forest");
		return look;
	}

	/** Leaves out slivers of a lake shore, and marsh pools, which are mostly edge. */
	private boolean isChannel(Chunk chunk, int x, int z) {
		if (chunk.waterCount < MIN_MOUTH && touchesOpenWater(x, z)) return false;
		int edge = 0;
		for (int bit = 0; bit < 256; bit++) {
			if (!wet(chunk.water, bit)) continue;
			int column = bit & 15;
			if (column > 0 && !wet(chunk.water, bit - 1) || column < 15 && !wet(chunk.water, bit + 1) || bit >= 16 && !wet(chunk.water, bit - 16) || bit < 240 && !wet(chunk.water, bit + 16)) edge++;
		}
		return chunk.waterCount <= MAX_BROKEN || edge * 2 <= chunk.waterCount;
	}

	private static boolean wet(long[] water, int bit) {
		return (water[bit >> 6] >> (bit & 63) & 1) != 0;
	}

	private boolean touchesOpenWater(int x, int z) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				Chunk other = chunks.get(key(x + dx, z + dz));
				if (other != null && other.waterCount >= OPEN_WATER) return true;
			}
		}
		return false;
	}

	private static boolean reachesNeighbour(long[] water) {
		if ((water[0] & 0xFFFFL) != 0 || (water[3] & 0xFFFF000000000000L) != 0) return true;
		for (long rows : water) if ((rows & 0x8001800180018001L) != 0) return true;
		return false;
	}

	private static boolean isCity(@Nullable Identifier biome) {
		return biome != null && biome.getNamespace().equals("elysium_atlas") && CITY.contains(biome.getPath());
	}

	private static boolean isWaterBiome(Registry<Biome> registry, Biome biome) {
		Holder<Biome> holder = registry.wrapAsHolder(biome);
		return holder.is(BiomeTags.IS_RIVER) || holder.is(BiomeTags.IS_OCEAN);
	}

	private static Chunk read(LayerSummary.@Nullable Raw surface, RegistryPalette<Biome>.ValueView biomes, RegistryPalette<Block>.ValueView blocks, boolean guess) {
		if (surface == null) return new Chunk(FeatureTiles.EMPTY, false, Short.MAX_VALUE, Short.MIN_VALUE, (short) SEA_LEVEL, 0, false, false, null, null, guess, null, null, -1, null, 0, 0);
		Registry<Biome> registry = biomes.registry();
		int[] biomeWeight = new int[biomes.size()];
		int empty = 0, ravine = 0, lava = 0, swampWater = 0, water = 0, ice = 0, groundCount = 0;
		int[] ground = new int[256];
		int lowest = Integer.MAX_VALUE;
		int[] cellSum = new int[16], cellCount = new int[16]; // ground of each 4 x 4 cell (x * 4 + z)
		long[] mask = new long[4];
		int treeColumns = 0;
		// At true height the recorder marks the columns inside buildings (CubicSurvey.markBuildings).
		long[] built = new long[4];
		int builtColumns = 0, madeColumns = 0, roof = Integer.MIN_VALUE;

		for (int i = 0; i < 256; i++) { // x * 16 + z
			if (!surface.exists().get(i)) {
				empty++;
				continue;
			}
			int waterDepth = surface.waterDepths()[i];
			int height = TOP_Y - surface.depths()[i] + waterDepth;
			BlockState block = blocks.byId(surface.blocks()[i]).defaultBlockState();
			Biome biome = biomes.byId(surface.biomes()[i]);
			if (!TALL && height - SEA_LEVEL < -7) {
				ravine++;
			} else if (waterDepth > 0 && TerrainTiling.isSwamp(registry, biome)) {
				swampWater++;
			} else if (waterDepth > 0 || block.is(Blocks.ICE)) {
				water++;
				if (waterDepth == 0) ice++;
				int bit = (i & 15) * 16 + (i >> 4); // z * 16 + x
				mask[bit >> 6] |= 1L << (bit & 63);
			} else if (block.is(Blocks.LAVA)) {
				lava++;
			}
			if (TALL && isCity(registry.getKey(biome))) {
				int bit = (i & 15) * 16 + (i >> 4); // z * 16 + x
				built[bit >> 6] |= 1L << (bit & 63);
				builtColumns++;
				if (registry.getKey(biome).getPath().equals(CubicSurvey.MADE)) madeColumns++;
				roof = Math.max(roof, height);
				lowest = Math.min(lowest, height);
				continue; // a roof is neither ground nor what grows here
			}
			biomeWeight[surface.biomes()[i]] += TerrainTiling.priorityForBiome(registry, biome);
			lowest = Math.min(lowest, height);
			// Trees are not ground.
			if (!block.is(BlockTags.LEAVES) && !block.is(BlockTags.LOGS)) {
				ground[groundCount++] = height;
				int cell = (i >> 6) * 4 + ((i & 15) >> 2);
				cellSum[cell] += height;
				cellCount[cell]++;
			} else {
				treeColumns++;
			}
		}

		int best = 0;
		int landBest = -1; // The land beside a river, because the river itself is drawn over it
		for (int i = 0; i < biomeWeight.length; i++) {
			if (biomeWeight[i] > biomeWeight[best]) best = i;
			if (biomeWeight[i] > (landBest < 0 ? 0 : biomeWeight[landBest]) && !isWaterBiome(registry, biomes.byId(i))) landBest = i;
		}
		int weight = biomeWeight[best];
		Identifier look = landBest < 0 ? Biomes.PLAINS.identifier() : registry.getKey(biomes.byId(landBest));
		boolean land = true;
		int[] others = {empty * TerrainTiling.EMPTY_PRIORITY, ravine * TerrainTiling.RAVINE_PRIORITY, lava * TerrainTiling.LAVA_PRIORITY, swampWater * TerrainTiling.WATER_PRIORITY};
		Identifier[] otherLooks = {FeatureTiles.EMPTY, FeatureTiles.TILE_RAVINE, FeatureTiles.TILE_LAVA, FeatureTiles.SWAMP_WATER};
		for (int i = 0; i < others.length; i++) {
			if (others[i] > weight) {
				weight = others[i];
				look = otherLooks[i];
				land = false;
			}
		}
		Identifier biomeId = registry.getKey(biomes.byId(best));
		if (biomeWeight[best] == 0 && builtColumns > 0) biomeId = null; // all roofs: the neighbours name the place
		short[] roofs = null;
		// A city nobody has been to is land like any other.
		if (!TALL && !guess && isCity(biomeId)) {
			roofs = new short[256]; // z * 16 + x
			for (int i = 0; i < 256; i++) {
				boolean dry = surface.exists().get(i) && surface.waterDepths()[i] == 0;
				if (dry) {
					BlockState block = blocks.byId(surface.blocks()[i]).defaultBlockState();
					dry = !block.is(BlockTags.LEAVES) && !block.is(BlockTags.LOGS); // park trees are not buildings
				}
				roofs[(i & 15) * 16 + (i >> 4)] = dry ? (short) (TOP_Y - surface.depths()[i]) : Short.MIN_VALUE;
			}
		}
		if (land) {
			Identifier known = BiomeLooks.lookOf(look);
			if (known != null) look = known;
		}

		if (groundCount == 0) ground[groundCount++] = lowest == Integer.MAX_VALUE ? SEA_LEVEL : lowest;
		Arrays.sort(ground, 0, groundCount);
		// The outer twentieths are left out, so one pit or boulder doesn't make a hill.
		short[] cells = new short[16];
		for (int i = 0; i < 16; i++) {
			// A cell wholly under trees is left for the painter to fill in: a treetop says little about the ground.
			cells[i] = cellCount[i] < 4 ? SketchPainter.NO_GROUND : (short) Math.round((float) cellSum[i] / cellCount[i]);
		}
		return new Chunk(look, land, (short) ground[groundCount / 20], (short) ground[groundCount - 1 - groundCount / 20], (short) ground[groundCount / 2],
			water, water * TerrainTiling.WATER_PRIORITY > weight, ice * 2 > water, water == 0 ? null : mask, roofs, guess, biomeId, cells, guess ? -1 : treeColumns / 256f, builtColumns == 0 ? null : built, roof, madeColumns);
	}
}
