package folk.sisby.surveyor.terrain;

import dev.elysium.map.CubicWorld;
import folk.sisby.surveyor.Surveyor;
import folk.sisby.surveyor.SurveyorEvents;
import folk.sisby.surveyor.SurveyorExploration;
import folk.sisby.surveyor.WorldSummary;
import folk.sisby.surveyor.config.SystemMode;
import folk.sisby.surveyor.packet.S2CUpdateRegionPacket;
import folk.sisby.surveyor.util.ChunkUtil;
import folk.sisby.surveyor.util.RegionPos;
import folk.sisby.surveyor.util.RegistryPalette;
import java.io.File;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

public class WorldTerrain {
	protected final WorldSummary summary;
	protected final Map<RegionPos, RegionSummary> regions = new ConcurrentHashMap<>();
	protected final File folder;

	public File folder() {
		return folder;
	}
	protected final Map<RegionPos, Map<UUID, BitSet>> queuedUpdates = new LinkedHashMap<>();

	public static WorldTerrain of(Level world) {
		return Optional.ofNullable(world).map(WorldSummary::of).map(WorldSummary::terrain).orElse(null);
	}

	private final Set<ChunkPos> replacedGuesses = new LinkedHashSet<>();

	public WorldTerrain(WorldSummary summary, Map<RegionPos, RegionSummary> regions, File folder) {
		this.summary = summary;
		this.regions.putAll(regions);
		this.folder = folder;
	}

	public static Set<ChunkPos> toKeys(Map<RegionPos, BitSet> bitSets) {
		return toKeys(bitSets, Comparator.comparingInt(pos -> pos.x() + pos.z()));
	}

	public static Set<ChunkPos> toKeys(Map<RegionPos, BitSet> bitSets, ChunkPos originChunk) {
		ChunkPos oPos = new ChunkPos(RegionPos.chunkToRegion(originChunk.x()), RegionPos.chunkToRegion(originChunk.z()));
		return toKeys(bitSets, Comparator.comparingDouble(pos -> (oPos.x() - pos.x()) * (oPos.x() - pos.x()) + (oPos.z() - pos.z()) * (oPos.z() - pos.z())));
	}

	public static Set<ChunkPos> toKeys(Map<RegionPos, BitSet> bitSets, Comparator<RegionPos> regionComparator) {
		Set<ChunkPos> set = new LinkedHashSet<>();
		bitSets.entrySet().stream().sorted(Entry.comparingByKey(regionComparator)).forEach(e -> e.getValue().stream().forEach(i -> set.add(e.getKey().toChunk(i))));
		return set;
	}

	public static WorldTerrain load(WorldSummary summary, File folder) {
		Map<RegionPos, RegionSummary> regions = new HashMap<>();
		ChunkUtil.getRegionFiles(folder, "c").forEach((pos, file) -> regions.put(pos, RegionSummary.fromFile(file, summary, pos)));
		return new WorldTerrain(summary, regions, folder);
	}

	public static void onChunkLoad(Level world, LevelChunk chunk, boolean generated) {
		if (CubicWorld.is(world)) return; // The chunk is empty: CubicSurvey reads the cubes
		WorldTerrain terrain = of(world);
		if (terrain != null) {
			ChunkSummary chunkSummary = terrain.get(chunk.getPos());
			if (chunkSummary == null || !Surveyor.CONFIG.lazyClientUpdating || !ChunkUtil.airCount(chunk).equals(chunkSummary.getAirCount())) {
				terrain.put(world, chunk);
			}
		}
	}

	public static void onChunkUnload(Level world, LevelChunk chunk) {
		if (CubicWorld.is(world)) return;
		WorldTerrain terrain = of(world);
		if (terrain != null) {
			// isUnsaved is true for any chunk a player has stood near (inhabited time), so on the server go by the blocks.
			boolean changed = world instanceof ServerLevel
				? ((EditedChunk)chunk).elysium$edited() || chunk.isUnsaved() && !terrain.contains(chunk.getPos())
				: chunk.isUnsaved();
			if (changed) {
				terrain.put(world, chunk);
			}
		}
	}

	public boolean contains(ChunkPos pos) {
		RegionPos regionPos = RegionPos.of(pos);
		return this.regions.containsKey(regionPos) && this.regions.get(regionPos).contains(pos);
	}

	public ChunkSummary get(ChunkPos pos) {
		RegionPos regionPos = RegionPos.of(pos);
		return this.regions.containsKey(regionPos) ? this.regions.get(regionPos).get(pos) : null;
	}

	public RegionSummary getRegion(RegionPos regionPos) {
		return this.regions.computeIfAbsent(regionPos, k -> RegionSummary.fromEmpty(this.folder, this.summary, regionPos));
	}

	public RegistryPalette<Biome>.ValueView getBiomePalette(ChunkPos pos) {
		RegionPos regionPos = RegionPos.of(pos);
		return this.regions.get(regionPos).getBiomePalette();
	}

	public RegistryPalette<Block>.ValueView getBlockPalette(ChunkPos pos) {
		RegionPos regionPos = RegionPos.of(pos);
		return this.regions.get(regionPos).getBlockPalette();
	}

	/**
	 * The chunks a client tells the server it already has. FarSurvey guesses are left out, and told apart (see {@link #guesses}):
	 * the server sends real records for any that have been generated since.
	 */
	public Map<RegionPos, BitSet> bitSetWithoutGuesses() {
		Map<RegionPos, BitSet> map = this.bitSet((SurveyorExploration) null);
		map.forEach((regionPos, set) -> set.andNot(this.regions.get(regionPos).guesses()));
		return map;
	}

	/** The chunks a client only has FarSurvey guesses of. Without them the server sent every guess again at each join. */
	public Map<RegionPos, BitSet> guesses() {
		Map<RegionPos, BitSet> map = new HashMap<>();
		this.regions.forEach((regionPos, region) -> {
			BitSet set = region.guesses();
			if (!set.isEmpty()) map.put(regionPos, set);
		});
		return map;
	}

	public Map<RegionPos, BitSet> bitSet(SurveyorExploration exploration) {
		Map<RegionPos, BitSet> map = new HashMap<>();
		this.regions.forEach((p, r) -> map.put(p, r.bitSet()));
		return exploration == null ? map : exploration.limit(this.summary.dimension(), map);
	}

	public void put(Level world, LevelChunk chunk) {
		if (Surveyor.CONFIG.terrain != SystemMode.FROZEN) {
			// Players who were sent a far-survey guess of this chunk need the real record. Vanilla chunk sending won't
			// give it to them, because the chunk already counts as explored.
			ChunkSummary old = world instanceof ServerLevel ? this.get(chunk.getPos()) : null;
			if (old != null && Integer.valueOf(ChunkSummary.SURVEYED).equals(old.getAirCount())) {
				this.replacedGuesses.add(chunk.getPos());
			}
			this.regions
				.computeIfAbsent(RegionPos.of(chunk.getPos()), k -> RegionSummary.fromEmpty(this.folder, this.summary, RegionPos.of(chunk.getPos())))
				.putChunk(world, chunk);
			SurveyorEvents.Invoke.terrainUpdated(WorldSummary.of(world), chunk.getPos());
		}
	}

	/** Stores a record made by CubicSurvey, which also sends it. */
	public void put(ChunkPos pos, ChunkSummary chunk) {
		this.getRegion(RegionPos.of(pos)).put(pos, chunk);
		SurveyorEvents.Invoke.terrainUpdated(this.summary, pos);
	}

	public static void onTick(ServerLevel world) {
		WorldTerrain terrain = of(world);
		if (terrain != null) {
			terrain.serverTick(world);
		}
	}

	public void sendUpdateForRegion(RegionPos regionPos, ServerPlayer player, BitSet set) {
		RegionSummary region = this.getRegion(regionPos);
		SurveyorExploration personalExploration = SurveyorExploration.of(player);
		BitSet personalSet = personalExploration.limit(this.summary.dimension(), regionPos, (BitSet)set.clone());
		if (!personalSet.isEmpty()) {
			S2CUpdateRegionPacket.of(this.summary.dimension(), false, regionPos, region, personalSet).send(player);
		}

		set.andNot(personalSet);
		if (!set.isEmpty()) {
			S2CUpdateRegionPacket.of(this.summary.dimension(), true, regionPos, region, set).send(player);
		}
	}

	private void sendReplacedGuesses(ServerLevel world) {
		if (this.replacedGuesses.isEmpty() || world.getServer().getTickCount() % 20 != 0) return;
		for (ServerPlayer player : world.getServer().getPlayerList().getPlayers()) {
			SurveyorExploration exploration = SurveyorExploration.of(player);
			Map<RegionPos, BitSet> regions = new HashMap<>();
			for (ChunkPos pos : this.replacedGuesses) {
				if (exploration.exploredChunk(this.summary.dimension(), pos)) {
					regions.computeIfAbsent(RegionPos.of(pos), k -> new BitSet(1024)).set(RegionPos.chunkToBit(pos));
				}
			}
			// The host of a single player world reads the server's own records, and only needs to hear of it.
			if (world.getServer().isSingleplayerOwner(player.nameAndId())) regions.forEach((regionPos, set) -> exploration.updateClientForMergeRegion(this.summary, regionPos, set));
			else regions.forEach((regionPos, set) -> this.sendUpdateForRegion(regionPos, player, set));
		}
		this.replacedGuesses.clear();
	}

	public void serverTick(ServerLevel world) {
		this.sendReplacedGuesses(world);
		if (!this.queuedUpdates.isEmpty()) this.sendQueued(world);
	}

	/** Chunks sent to a player in one tick: a whole region takes the server and the connection too long at once. */
	private static final int CHUNKS_PER_TICK = 128;
	/** Ticks the map lets the land around a player go first, before it sends some anyway. */
	private static final int LET_LAND_PASS = 40;
	private int waited;

	/** Sends the region at the head of the queue bit by bit, read off this thread, while the players it is for have all their land. */
	private void sendQueued(ServerLevel world) {
		var next = this.queuedUpdates.entrySet().iterator().next();
		RegionPos regionPos = next.getKey();
		RegionSummary region = this.getRegion(regionPos);
		next.getValue().keySet().removeIf(uuid -> world.getServer().getPlayerList().getPlayer(uuid) == null);
		if (!next.getValue().isEmpty()) {
			if (!region.prepare().isDone()) return;
			boolean late = ++this.waited > LET_LAND_PASS;
			for (var of = next.getValue().entrySet().iterator(); of.hasNext(); ) {
				var entry = of.next();
				ServerPlayer player = world.getServer().getPlayerList().getPlayer(entry.getKey());
				if (!late && CubicWorld.landFirst(player)) continue;
				this.waited = 0;
				BitSet rest = entry.getValue(), part = new BitSet(1024);
				for (int i = rest.nextSetBit(0), n = 0; i >= 0 && n < CHUNKS_PER_TICK; i = rest.nextSetBit(i + 1), n++) part.set(i);
				rest.andNot(part);
				if (rest.isEmpty()) of.remove();
				this.sendUpdateForRegion(regionPos, player, part);
			}
			if (!next.getValue().isEmpty()) return;
		}
		this.queuedUpdates.remove(regionPos);
		if (region.isLoaded() && region.isUnloaded(world)) {
			region.save(true);
		}
	}

	public void queueUpdate(RegionPos regionPos, BitSet set, ServerPlayer player) {
		this.queuedUpdates.computeIfAbsent(regionPos, k -> new LinkedHashMap<>()).put(player.getUUID(), set);
	}

	/** The chunks each player has said it has only guesses of, until its known chunks are dealt with. */
	private final Map<UUID, Map<RegionPos, BitSet>> heldGuesses = new HashMap<>();

	public void holdsGuesses(ServerPlayer player, Map<RegionPos, BitSet> guesses) {
		this.heldGuesses.put(player.getUUID(), new HashMap<>(guesses));
	}

	/** Takes out the chunks whose record here is still the guess the player has. */
	public void leaveOutHeldGuesses(ServerPlayer player, RegionPos regionPos, BitSet set) {
		BitSet held = this.heldGuesses.getOrDefault(player.getUUID(), Map.of()).get(regionPos);
		if (held == null) return;
		BitSet same = this.getRegion(regionPos).guesses();
		same.and(held);
		set.andNot(same);
	}

	public void forgetGuesses(ServerPlayer player) {
		this.heldGuesses.remove(player.getUUID());
	}

	public int save(@Nullable Level world) {
		List<RegionPos> savedRegions = new ArrayList<>();
		this.regions.forEach((pos, summary) -> {
			if (summary.isLoaded()) {
				if (summary.isDirty()) {
					savedRegions.add(pos);
				}

				summary.save(world == null || summary.isUnloaded(world));
			}
		});
		return savedRegions.size();
	}

	public boolean isDirty() {
		return this.regions.values().stream().anyMatch(RegionSummary::isDirty);
	}
}
