package folk.sisby.surveyor.config;

import folk.sisby.kaleido.api.WrappedConfig;
import folk.sisby.kaleido.api.WrappedConfig.Section;
import folk.sisby.kaleido.lib.quiltconfig.api.annotations.Comment;
import folk.sisby.kaleido.lib.quiltconfig.api.annotations.IntegerRange;
import folk.sisby.kaleido.lib.quiltconfig.api.values.ValueList;
import folk.sisby.kaleido.lib.quiltconfig.api.values.ValueMap;
import folk.sisby.kaleido.lib.quiltconfig.impl.Comments;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;

public class SurveyorConfig extends WrappedConfig {
	@Comments({@Comment({"Terrain system - records layers of blocks and biomes for maps to render"}), @Comment({"DISABLED prevents loading, FROZEN loads but prevents updates, DYNAMIC loads with addons or on servers, ENABLED always loads"})})
	@Comment("Chunks around each player that are put on the map without being loaded (overworld only). 0 turns this off.")
	public int revealRadius = 50;

	@Comment("The same in an atlas world's Nether, where a chunk is 200 times as far in the overworld. 0 leaves loaded chunks only.")
	public int netherRevealRadius = 16;

	@Comment("Kilometres to which land in a player's line of sight is sketched onto the map, in a world one block to the metre. 0 turns this off.")
	@IntegerRange(min = 0, max = 200)
	public int sightRadius = 60;

	public SystemMode terrain = SystemMode.DYNAMIC;
	@Comments({@Comment({"Structure system - records structure identifiers and piece data for specialized maps and utilities to render"}), @Comment({"DISABLED prevents loading, FROZEN loads but prevents updates, DYNAMIC loads with addons or on servers, ENABLED always loads"})})
	public SystemMode structures = SystemMode.DYNAMIC;
	@Comments({@Comment({"Landmark system - a generic record of both player-owned waypoints and server-owned POIs, accessible via API"}), @Comment({"DISABLED prevents loading, FROZEN loads but prevents updates, DYNAMIC loads with addons or on servers, ENABLED always loads"})})
	public SystemMode landmarks = SystemMode.DYNAMIC;
	@Comments({@Comment({"Logs structure discovery to the action bar."}), @Comment({"E.g. 'Discovered Village Plains at [91, 63, -54]'"})})
	public boolean discoveryMessages = false;
	@Comments({@Comment({"Force-enables the following commands."}), @Comment({"waypoints/landmarks raw | prints the raw SNBT of a landmark"})})
	public boolean debugCommands = false;
	@Comments({@Comment({"Ignores chunk changes that don't affect the amount of air in the chunk"}), @Comment({"Saves on performance, a little inaccurate sometimes."})})
	public boolean lazyClientUpdating = true;
	@Comments({@Comment({"Ignores known landmarks when syncing landmarks to the client"}), @Comment({"A temporary fix until landmarks have some kind of revision counter"})})
	public boolean forceUpdateLandmarks = true;
	public SurveyorConfig.Networking networking = new SurveyorConfig.Networking();
	public SurveyorConfig.Builtins builtins = new SurveyorConfig.Builtins();

	public static final class Builtins implements Section {
		@Comment({"Which block entities to preserve data for when creating block landmarks."})
		public List<String> allowedBlockEntities = ValueList.create("", new String[]{"minecraft:banner"});
		@Comment({"Which points of interest to automatically add block landmarks for."})
		public List<String> poiLandmarks = ValueList.create("", new String[]{"minecraft:lodestone"});
		@Comments({@Comment({"Whether to automatically add specialised nether portal POI landmarks."}), @Comment({"Creates one landmark for each nether portal, instead of one per portal block."})})
		public boolean netherPortalLandmarks = true;
		@Comment({"Whether to automatically add player death waypoints"})
		public boolean playerDeathWaypoints = true;
		@Comments({@Comment({"Allows recording terrain and waypoints from map items by sneak+using them at a cartography table."}), @Comment({"Viable blocks configured via #surveyor:record_from_map"})})
		public boolean recordFromMapItems = true;
		public Map<String, Boolean> recordIcons = ValueMap.builder(true)
			.put("minecraft:player", false)
			.put("minecraft:player_off_map", false)
			.put("minecraft:player_off_limits", false)
			.put("minecraft:frame", false)
			.build();
		@Comments({@Comment({"Allows recording terrain to map items by sneak+using them at a cartography table."}), @Comment({"Viable blocks configured via #surveyor:record_to_map"})})
		public SurveyorConfig.Builtins.RecordStyle recordToMapItems = SurveyorConfig.Builtins.RecordStyle.EXPLORER;

		public Set<Holder<MapDecorationType>> recordIcons() {
			List<Holder<MapDecorationType>> decorations = StreamSupport.<Holder<MapDecorationType>>stream(
					BuiltInRegistries.MAP_DECORATION_TYPE.asHolderIdMap().spliterator(), false
				)
				.toList();
			this.recordIcons.keySet().removeIf(s -> decorations.stream().noneMatch(e -> e.getRegisteredName().equals(s)));

			for (Holder<MapDecorationType> value : decorations) {
				this.recordIcons.putIfAbsent(value.getRegisteredName(), true);
			}

			return decorations.stream().filter(t -> this.recordIcons.get(t.getRegisteredName())).collect(Collectors.toSet());
		}

		public static enum RecordStyle {
			NONE,
			EXPLORER,
			COLOR;
		}
	}

	public static final class Networking implements Section {
		@Comments({@Comment({"[Server] Whether to place every player in a single share group"}), @Comment({"Disables /surveyor share and /surveyor unshare"})})
		public boolean globalSharing = true;
		@Comments({@Comment({"How much terrain data to send to clients"}), @Comment({"SERVER sends server-known data, GROUP sends group-known data, SOLO sends player-known data, NONE sends no data"})})
		public NetworkMode terrain = NetworkMode.GROUP;
		@Comments({@Comment({"How much structure data to send to clients"}), @Comment({"SERVER sends server-known data, GROUP sends group-known data, SOLO sends player-known data, NONE sends no data"}), @Comment({"When NONE, clients will never see structures"})})
		public NetworkMode structures = NetworkMode.GROUP;
		@Comments({@Comment({"Which landmarks to sync between client and server"}), @Comment({"SERVER sync server-known landmarks, GROUP sends group-known landmarks, SOLO sends player-known landmarks, NONE sends no landmarks"})})
		public NetworkMode landmarks = NetworkMode.GROUP;
		@Comments({@Comment({"Which waypoints (player-created landmarks) to sync between client and server"}), @Comment({"When SERVER, players can see (but not edit) all waypoints, including potentially offensive names"}), @Comment({"When GROUP, players can see (but not edit) waypoints created by players in their share group"}), @Comment({"When SOLO, player-created waypoints will be stored on the server as a backup"}), @Comment({"When NONE, waypoint data will never be synced (e.g. for privacy)"})})
		public NetworkMode waypoints = NetworkMode.GROUP;
		@Comments({@Comment({"[Server] How much player position data to send to clients"}), @Comment({"SERVER sends all players positions, GROUP sends just group players, SOLO sends nothing, NONE sends nothing"}), @Comment({"Players will only see the offline positions of their group members, or players who disconnected while they were online."})})
		public NetworkMode positions = NetworkMode.SERVER;
		@Comment({"[Server] Ticks per terrain region load for batch update - lower is more frequent"})
		@IntegerRange(
			min = 1L,
			max = 200L
		)
		public int terrainTicks = 20;
		@Comment({"[Server] Ticks per position update - lower is more frequent"})
		@IntegerRange(
			min = 1L,
			max = 200L
		)
		public int positionTicks = 1;
	}
}
