package folk.sisby.antique_atlas;

import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.antique_atlas.gui.core.ScreenState;
import folk.sisby.antique_atlas.reloader.BiomeTileProviders;
import folk.sisby.antique_atlas.reloader.MarkerTextures;
import folk.sisby.antique_atlas.reloader.StructureTileProviders;
import folk.sisby.antique_atlas.reloader.TileTextures;
import folk.sisby.surveyor.PlayerSummary;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.client.SurveyorClient;
import folk.sisby.surveyor.client.SurveyorClientEvents;
import folk.sisby.surveyor.util.RegionPos;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class AntiqueAtlas implements ClientModInitializer {
	public static final String ID = "antique_atlas";
	public static final String NAME = "Antique Atlas";

	public static final Logger LOGGER = LogManager.getLogger(NAME);

	public static final AntiqueAtlasConfig CONFIG = AntiqueAtlasConfig.createToml(FabricLoader.getInstance().getConfigDir(), "", "antique-atlas", AntiqueAtlasConfig.class);
	public static final ScreenState<AtlasScreen> lastState = new ScreenState<>();

	public static Identifier id(String path) {
		return path.contains(":") ? Identifier.tryParse(path) : Identifier.fromNamespaceAndPath(ID, path);
	}

	public static AtlasScreen openAtlasScreen() {
		Minecraft client = Minecraft.getInstance();
		if (client.gui.screen() != null || client.player == null) return null;
		AtlasScreen screen = new AtlasScreen();
		screen.init();
		screen.prepareToOpen();
		screen.tick();
		client.gui.setScreen(screen);
		return screen;
	}

	public static Map<UUID, PlayerSummary> getOrderedFriends() {
		Map<UUID, PlayerSummary> friends = SurveyorClient.getFriends();
		PlayerSummary playerSummary = friends.remove(SurveyorClient.getClientUuid());
		Map<UUID, PlayerSummary> orderedFriends = new LinkedHashMap<>(friends);
		if (playerSummary != null) orderedFriends.put(SurveyorClient.getClientUuid(), playerSummary);
		return orderedFriends;
	}

	/** Runs at once if already on the client thread. Dropped if the world has been left by then. */
	private static void onClientThread(Runnable update) {
		Minecraft client = Minecraft.getInstance();
		client.execute(() -> {
			if (client.getConnection() != null) update.run();
		});
	}

	@Override
	public void onInitializeClient() {
		AntiqueAtlasKeybindings.init();
		ResourceLoader resources = ResourceLoader.get(PackType.CLIENT_RESOURCES);
		resources.registerReloadListener(TileTextures.ID, TileTextures.getInstance());
		resources.registerReloadListener(MarkerTextures.ID, MarkerTextures.getInstance());
		resources.registerReloadListener(StructureTileProviders.ID, StructureTileProviders.getInstance());
		resources.registerReloadListener(BiomeTileProviders.ID, BiomeTileProviders.getInstance());
		resources.addListenerOrdering(TileTextures.ID, BiomeTileProviders.ID);
		resources.addListenerOrdering(TileTextures.ID, StructureTileProviders.ID);
		resources.addListenerOrdering(MarkerTextures.ID, StructureTileProviders.ID);

		// Surveyor calls these from the integrated server's thread in singleplayer, and the atlas belongs to the client's.
		// The arguments are copied, because the server may change them before the client gets to them.
		SurveyorClientEvents.Register.terrainUpdated(id("world_data"), (s, k) -> {
			Map<RegionPos, BitSet> chunks = new HashMap<>();
			k.forEach((region, bits) -> chunks.put(region, (BitSet) bits.clone()));
			onClientThread(() -> WorldAtlasData.getOrCreate(s.dimension()).onTerrainUpdated(s, chunks));
		});
		SurveyorClientEvents.Register.structuresAdded(id("world_data"), (s, k) -> {
			Multimap<ResourceKey<Structure>, ChunkPos> starts = HashMultimap.create(k);
			onClientThread(() -> WorldAtlasData.getOrCreate(s.dimension()).onStructuresAdded(s, starts));
		});
		SurveyorClientEvents.Register.landmarksAdded(id("world_data"), (s, k) -> {
			Multimap<UUID, Identifier> landmarks = HashMultimap.create(k);
			onClientThread(() -> WorldAtlasData.getOrCreate(s.dimension()).onLandmarksAdded(s, landmarks));
		});
		SurveyorClientEvents.Register.landmarksRemoved(id("world_data"), (s, k) -> {
			Multimap<UUID, Identifier> landmarks = HashMultimap.create(k);
			onClientThread(() -> WorldAtlasData.getOrCreate(s.dimension()).onLandmarksRemoved(s, landmarks));
		});
		ClientPlayNetworking.registerGlobalReceiver(dev.elysium.map.VistaPacket.ID, (packet, context) -> {
			try {
				WorldAtlasData.getOrCreate(Level.OVERWORLD).surface().see(dev.elysium.map.Vista.unpack(packet.x(), packet.z(), packet.packed()));
			} catch (java.io.IOException e) {
				LOGGER.error("[Elysium Map] A piece of the view came broken", e);
			}
		});
		ClientTickEvents.END_LEVEL_TICK.register(w -> SurveyorClient.getSummaries(Minecraft.getInstance().getConnection()).values().forEach(s -> WorldAtlasData.getOrCreate(s.dimension()).tick(s)));
		CommonLifecycleEvents.TAGS_LOADED.register((manager, client) -> Minecraft.getInstance().execute(() -> BiomeTileProviders.getInstance().registerFallbacks(manager.lookupOrThrow(Registries.BIOME))));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BiomeTileProviders.getInstance().clearFallbacks());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			WorldAtlasData.WORLDS.clear();
			AtlasScreen.forgetZoom();
		});

		WorldSummary.enableTerrain();
		WorldSummary.enableStructures();
		WorldSummary.enableLandmarks();
	}
}
