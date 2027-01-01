package folk.sisby.antique_atlas;

import folk.sisby.surveyor.PlayerSummary;
import net.minecraft.network.chat.contents.TranslatableContents;
import com.google.common.collect.Multimap;
import dev.elysium.map.PlaceNames;
import dev.elysium.map.SurfaceTiling;
import folk.sisby.surveyor.terrain.ChunkSummary;
import folk.sisby.surveyor.terrain.LayerSummary;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.antique_atlas.reloader.BiomeTileProviders;
import folk.sisby.antique_atlas.reloader.MarkerTextures;
import folk.sisby.antique_atlas.reloader.StructureTileProviders;
import folk.sisby.antique_atlas.reloader.TileTextures;
import folk.sisby.antique_atlas.util.Rect;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.client.SurveyorClient;
import folk.sisby.surveyor.landmark.Landmark;
import folk.sisby.surveyor.landmark.WorldLandmarks;
import folk.sisby.surveyor.landmark.component.LandmarkComponentMap;
import folk.sisby.surveyor.landmark.component.LandmarkComponentTypes;
import folk.sisby.surveyor.util.RegionPos;
import it.unimi.dsi.fastutil.Pair;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;

public class WorldAtlasData {
	public static final Map<ResourceKey<Level>, WorldAtlasData> WORLDS = new HashMap<>();

	public static WorldAtlasData getOrCreate(ResourceKey<Level> dimension) {
		return WORLDS.computeIfAbsent(dimension, k -> new WorldAtlasData());
	}

	public static boolean isEmpty(ResourceKey<Level> dimension) {
		return !WORLDS.containsKey(dimension) || WORLDS.get(dimension).isEmpty();
	}

	protected final Map<ChunkPos, TileTexture> biomeTiles = new HashMap<>();
	protected final Map<ChunkPos, TileTexture> structureTiles = new HashMap<>();
	protected final Map<UUID, Map<Identifier, Pair<Landmark, MarkerTexture>>> landmarkMarkers = new ConcurrentHashMap<>();
	protected final Map<Landmark, MarkerTexture> structureMarkers = new ConcurrentHashMap<>();

	protected final PlaceNames places = new PlaceNames();
	protected final SurfaceTiling surface = new SurfaceTiling(places); // Overworld, and a Nether that mirrors it
	protected final Rect tileScope = new Rect(0, 0, 0, 0);
	protected final Set<ChunkPos> terrainDequeHash = new HashSet<>();
	protected final Deque<ChunkPos> terrainDeque = new ConcurrentLinkedDeque<>();
	protected boolean isFinished = false;

	// Debug Display Info
	protected final Map<ChunkPos, String> debugBiomePredicates = new HashMap<>();
	protected final Map<ChunkPos, String> debugStructurePredicates = new HashMap<>();
	protected final Map<ChunkPos, TerrainTileProvider> debugBiomes = new HashMap<>();
	protected final Map<ChunkPos, StructureTileProvider> debugStructures = new HashMap<>();


	private boolean isEmpty() {
		return tileScope.maxY == tileScope.minY && terrainDequeHash.isEmpty();
	}

	public void onTerrainUpdated(WorldSummary summary, Map<RegionPos, BitSet> chunks) {
		for (ChunkPos pos : RegionPos.regionsToChunks(chunks)) {
			if (!terrainDequeHash.contains(pos)) { // Known chunks too: a survey from afar may have been replaced by the real thing.
				terrainDequeHash.add(pos);
				terrainDeque.add(pos);
			}
		}
	}

	public void onStructuresAdded(WorldSummary summary, Multimap<ResourceKey<Structure>, ChunkPos> starts) {
		if (summary.dimension() != Level.END) starts.forEach((key, pos) -> surface.addStructure(key.identifier(), pos));
		starts.forEach((key, pos) -> StructureTileProviders.getInstance().resolve(structureTiles, debugStructures, debugStructurePredicates, structureMarkers, summary, key, pos, summary.structures().get(key, pos), summary.structures().getType(key), summary.structures().getTags(key)));
	}

	public void tick(WorldSummary summary) {
		if (!BiomeTileProviders.getInstance().hasFallbacks()) return;
		RegistryAccess manager = Minecraft.getInstance().getConnection().registryAccess();
		for (int i = 0; i < AntiqueAtlas.CONFIG.chunkTickLimit; i++) {
			ChunkPos pos = terrainDeque.pollFirst();
			terrainDequeHash.remove(pos);
			if (pos == null) break;
			if (summary.dimension() == Level.OVERWORLD) {
				surface.add(summary, pos);
				continue;
			}
			if (summary.dimension() == Level.NETHER && !surface.addNether(summary, pos)) namePlace(summary, pos);
			Pair<TerrainTileProvider, TileElevation> tile = summary.dimension() == Level.NETHER ? TerrainTiling.terrainToTileNether(summary, pos) : TerrainTiling.terrainToTile(summary, pos);
			if (tile != null) setTile(pos, tile);
		}
		surface.update(AntiqueAtlas.CONFIG.chunkTickLimit, this::setTile);
		if (!isFinished && terrainDeque.isEmpty() && surface.isSettled()) {
			isFinished = true;
			AntiqueAtlas.LOGGER.info("[Antique Atlas] Finished loading terrain for {} - {} tiles.", summary.dimension(), biomeTiles.size());
		}
	}

	private void namePlace(WorldSummary summary, ChunkPos pos) {
		ChunkSummary chunk = summary.terrain() == null ? null : summary.terrain().get(pos);
		LayerSummary.Raw layer = chunk == null ? null : chunk.toSingleLayer(null, null, 999);
		if (layer == null || !layer.exists().get(136)) return;
		var biomes = summary.terrain().getBiomePalette(pos);
		places.set(pos, biomes.registry().getKey(biomes.byId(layer.biomes()[136])));
	}

	public PlaceNames places() {
		return places;
	}

	private void setTile(ChunkPos pos, Pair<TerrainTileProvider, TileElevation> tile) {
		tileScope.extendTo(pos.x(), pos.z());
		zoomCache.clear();
		biomeTiles.put(pos, tile.left().getTexture(pos, tile.right()));
		debugBiomes.put(pos, tile.left());
		debugBiomePredicates.put(pos, tile.right() == null ? null : tile.right().getName());
	}

	public SurfaceTiling surface() {
		return surface;
	}

	public Rect getScope() {
		return tileScope;
	}

	private static final Identifier CITY_TILE = AntiqueAtlas.id("feature/city");
	private final Map<Long, TileTexture> zoomCache = new HashMap<>();
	private int zoomCacheStep;

	/** The drawing for a square of step x step chunks: the commonest of up to 4 x 4 samples, not whatever its corner holds. */
	public TileTexture getTile(int x, int z, int step) {
		if (step <= 1) return getTile(x, z);
		if (step != zoomCacheStep) {
			zoomCache.clear();
			zoomCacheStep = step;
		}
		long key = ChunkPos.pack(x, z);
		if (zoomCache.containsKey(key)) return zoomCache.get(key);
		if (surface().isCity(x, z, step)) {
			TileTexture city = BiomeTileProviders.getInstance().getTileProvider(CITY_TILE).getTexture(new ChunkPos(x / step, z / step), null);
			zoomCache.put(key, city);
			return city;
		}
		int stride = Math.max(1, step / 4);
		Map<Identifier, Integer> counts = new HashMap<>();
		Map<Identifier, TileTexture> drawings = new HashMap<>();
		Identifier best = null;
		for (int dx = stride / 2; dx < step; dx += stride) {
			for (int dz = stride / 2; dz < step; dz += stride) {
				ChunkPos pos = new ChunkPos(x + dx, z + dz);
				Identifier provider = getProvider(pos);
				if (provider == null) continue;
				drawings.putIfAbsent(provider, getTile(pos));
				int count = counts.merge(provider, 1, Integer::sum);
				if (best == null || count > counts.get(best)) best = provider;
			}
		}
		TileTexture tile = best == null ? getTile(x, z) : drawings.get(best);
		zoomCache.put(key, tile);
		return tile;
	}

	public TileTexture getTile(int x, int z) {
		return getTile(new ChunkPos(x, z));
	}

	public TileTexture getTile(ChunkPos pos) {
		if (!biomeTiles.containsKey(pos)) return AntiqueAtlas.CONFIG.emptyHandling == AntiqueAtlasConfig.EmptyHandling.CLOUDS ? TileTextures.getInstance().getTextures().get(AntiqueAtlas.id("clouds")) : null;
		return structureTiles.getOrDefault(pos, biomeTiles.get(pos));
	}

	public Identifier getProvider(ChunkPos pos) {
		if (structureTiles.containsKey(pos)) {
			return debugStructures.get(pos).id();
		} else {
			return debugBiomes.containsKey(pos) ? debugBiomes.get(pos).id() : null;
		}
	}

	public String getTilePredicate(ChunkPos pos) {
		if (structureTiles.containsKey(pos)) {
			return debugStructurePredicates.get(pos);
		} else {
			return debugBiomePredicates.get(pos);
		}
	}

	/** Whether this is drawn in charcoal: the overworld, and a Nether that mirrors it. */
	public boolean isSketch() {
		return AntiqueAtlas.CONFIG.sketchMap && (this == WORLDS.get(Level.OVERWORLD) || surface.isMirror());
	}

	/** Whether the charcoal map draws this landmark itself, so its texture is not wanted. */
	public boolean isSketched(Landmark landmark) {
		return isSketch() && SurfaceTiling.signOf(landmark.id()) != null;
	}

	public void addLandmarkMarker(Landmark landmark, MarkerTexture texture) {
		surface.sign(landmark.id(), landmark.get(LandmarkComponentTypes.POS));
		landmarkMarkers.computeIfAbsent(landmark.owner(), t -> new ConcurrentHashMap<>()).put(landmark.id(), Pair.of(landmark, texture));
	}

	public static Landmark copyLandmarkWith(Landmark landmark, Identifier id, Consumer<LandmarkComponentMap> modifier) {
		LandmarkComponentMap copy = LandmarkComponentMap.builder().build();
		landmark.components().keySet().forEach(t -> copy.set(t, landmark.components().get(t)));
		modifier.accept(copy);
		return new Landmark(landmark.owner(), id, copy);
	}

	/** Whose death a marker tells of, or null. The game's death messages all name the dead first, so older markers and players who are away work too. */
	private static String whoDied(Landmark landmark, Component message) {
		if (message != null && message.getContents() instanceof TranslatableContents death && death.getKey().startsWith("death.") && death.getArgs().length > 0) {
			String name = death.getArgs()[0] instanceof Component dead ? dead.getString() : String.valueOf(death.getArgs()[0]);
			if (!name.isBlank()) return name;
		}
		PlayerSummary owner = SurveyorClient.getFriends().get(landmark.owner());
		return owner == null ? null : owner.username();
	}

	public void addLandmark(Landmark landmark) {
		if (landmark == null) return;
		if (landmark.id().getPath().startsWith("grave")) {
			AntiqueAtlasConfig.GraveStyle style = AntiqueAtlas.CONFIG.graveStyle;
			Component name = landmark.get(LandmarkComponentTypes.NAME);
			if (name == null && style == AntiqueAtlasConfig.GraveStyle.CAUSE) style = AntiqueAtlasConfig.GraveStyle.DIED;
			MutableComponent timeText = Component.literal(String.valueOf(1 + (landmark.getOrDefault(LandmarkComponentTypes.TIME, 0L) / 24000L))).withStyle(ChatFormatting.WHITE);
			String key = "gui.antique_atlas.marker.death.%s".formatted(style.toString().toLowerCase());
			String who = style == AntiqueAtlasConfig.GraveStyle.CAUSE ? null : whoDied(landmark, name); // the cause begins with the name already
			MutableComponent text = switch (style) {
				case CAUSE -> Component.translatable(key, name.copy().withStyle(ChatFormatting.GRAY).withStyle(ChatFormatting.RED), timeText).withStyle(ChatFormatting.GRAY);
				case GRAVE, ITEMS, DIED -> Component.translatable(key, Component.translatable("gui.antique_atlas.marker.death.%s.verb".formatted(style.toString().toLowerCase())).withStyle(ChatFormatting.RED), timeText).withStyle(ChatFormatting.GRAY);
				case EUPHEMISMS -> Component.translatable(key, Component.translatable("gui.antique_atlas.marker.death.%s.verb.%s".formatted(style.toString().toLowerCase(), new Random(landmark.getOrDefault(LandmarkComponentTypes.SEED, 0)).nextInt(11))).withStyle(ChatFormatting.RED), timeText).withStyle(ChatFormatting.GRAY);
			};
			MutableComponent title = who == null ? text : Component.translatable(switch (style) {
				case GRAVE, ITEMS -> "gui.antique_atlas.marker.death.whose";
				default -> "gui.antique_atlas.marker.death.who";
			}, Component.literal(who).withStyle(ChatFormatting.WHITE), text).withStyle(ChatFormatting.GRAY);
			addLandmarkMarker(copyLandmarkWith(landmark, landmark.id(), m -> {
				m.set(LandmarkComponentTypes.COLOR, DyeColor.GRAY.getTextureDiffuseColor());
				m.set(LandmarkComponentTypes.NAME, title);
			}), MarkerTextures.getInstance().fromLandmark(landmark, style == AntiqueAtlasConfig.GraveStyle.ITEMS ? "items" : null));
		} else {
			addLandmarkMarker(landmark, MarkerTextures.getInstance().fromLandmark(landmark));
		}
	}

	public void onLandmarksAdded(WorldSummary summary, Multimap<UUID, Identifier> landmarks) {
		landmarks.forEach((type, pos) -> this.addLandmark(summary.landmarks().get(type, pos)));
		if (Minecraft.getInstance().gui.screen() instanceof AtlasScreen as) as.updateBookmarkerList();
	}

	public void onLandmarksRemoved(WorldSummary summary, Multimap<UUID, Identifier> landmarks) {
		landmarks.forEach((type, pos) -> {
			surface.sign(pos, null);
			if (landmarkMarkers.containsKey(type)) {
				landmarkMarkers.get(type).remove(pos);
				if (landmarkMarkers.get(type).isEmpty()) landmarkMarkers.remove(type);
			}
		});
		if (Minecraft.getInstance().gui.screen() instanceof AtlasScreen as) as.updateBookmarkerList();
	}

	public boolean deleteLandmark(ResourceKey<Level> dimension, Landmark landmark) {
		WorldSummary summary = SurveyorClient.tryGetSummary(dimension);
		if (summary == null || summary.landmarks() == null || landmark.owner().equals(WorldLandmarks.GLOBAL) || !SurveyorClient.canModify(landmark.owner())) return false;
		summary.landmarks().remove(landmark.owner(), landmark.id());
		return true;
	}

	public Map<Landmark, MarkerTexture> getEditableLandmarks() {
		Map<Landmark, MarkerTexture> map = new HashMap<>();
		landmarkMarkers.forEach((type, landmarks) -> landmarks.forEach((pos, pair) -> { // Don't allow editing global landmarks via GUI.
			if (!pair.left().owner().equals(WorldLandmarks.GLOBAL) && SurveyorClient.canModify(pair.left().owner())) map.put(pair.left(), pair.right());
		}));
		return map;
	}

	public Map<Landmark, MarkerTexture> getAllMarkers(int tileChunks) {
		Map<Landmark, MarkerTexture> map = new HashMap<>();
		landmarkMarkers.forEach((type, landmarks) -> landmarks.forEach((pos, pair) -> map.put(pair.left(), pair.right())));
		// The charcoal map draws its own structure marks.
		if (!isSketch()) structureMarkers.forEach((landmark, texture) -> {
			if (tileChunks >= texture.nearClip() && tileChunks <= texture.farClip()) map.put(landmark, texture);
		});
		return map;
	}

	public MarkerTexture getMarkerTexture(Landmark landmark) {
		return landmarkMarkers.containsKey(landmark.owner()) && landmarkMarkers.get(landmark.owner()).containsKey(landmark.id()) ? landmarkMarkers.get(landmark.owner()).get(landmark.id()).right() : structureMarkers.get(landmark);
	}

	public boolean isLoading() {
		return terrainDequeHash.size() > 20;
	}
}
