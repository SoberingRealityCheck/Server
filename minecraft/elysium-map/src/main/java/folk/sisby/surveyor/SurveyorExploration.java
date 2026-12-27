package folk.sisby.surveyor;

import com.google.common.collect.HashBasedTable;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.google.common.collect.Table;
import folk.sisby.surveyor.client.SurveyorClientEvents;
import folk.sisby.surveyor.config.NetworkMode;
import folk.sisby.surveyor.landmark.Landmark;
import folk.sisby.surveyor.landmark.WorldLandmarks;
import folk.sisby.surveyor.landmark.component.LandmarkComponentTypes;
import folk.sisby.surveyor.mixin.AccessServerPlayerEntity;
import folk.sisby.surveyor.util.RegionPos;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.BitSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;

public interface SurveyorExploration {
	String KEY_EXPLORED_TERRAIN = "exploredTerrain";
	String KEY_EXPLORED_STRUCTURES = "exploredStructures";

	static SurveyorExploration of(ServerPlayer player) {
		return PlayerSummary.of(player).exploration();
	}

	static SurveyorExploration of(UUID player, MinecraftServer server) {
		return ServerSummary.of(server).getExploration(player);
	}

	static SurveyorExploration ofShared(ServerPlayer player) {
		return ofShared(Surveyor.getUuid(player), ((AccessServerPlayerEntity)player).getServer());
	}

	static SurveyorExploration ofShared(UUID player, MinecraftServer server) {
		return ServerSummary.of(server).getSharingExploration(player, NetworkMode.GROUP, true);
	}

	Table<ResourceKey<Level>, RegionPos, BitSet> chunks();

	Table<ResourceKey<Level>, ResourceKey<Structure>, LongSet> starts();

	Set<UUID> sharedPlayers();

	default void copyFrom(SurveyorExploration oldExploration) {
		this.chunks().putAll(oldExploration.chunks());
		this.starts().putAll(oldExploration.starts());
	}

	boolean personal();

	default boolean exploredChunk(ResourceKey<Level> dimension, ChunkPos pos) {
		RegionPos regionPos = RegionPos.of(pos);
		return !this.personal() && Surveyor.CONFIG.networking.terrain.atLeast(NetworkMode.SERVER)
			|| this.chunks().contains(dimension, regionPos) && ((BitSet)this.chunks().get(dimension, regionPos)).get(RegionPos.chunkToBit(pos));
	}

	default boolean exploredStructure(ResourceKey<Level> dimension, ResourceKey<Structure> structure, ChunkPos pos) {
		return !this.personal() && Surveyor.CONFIG.networking.structures.atLeast(NetworkMode.SERVER)
			|| this.starts().contains(dimension, structure) && ((LongSet)this.starts().get(dimension, structure)).contains(pos.pack());
	}

	default boolean exploredLandmark(ResourceKey<Level> dimension, Landmark landmark) {
		return landmark.owner().equals(WorldLandmarks.GLOBAL)
			? landmark.id().getNamespace().equals("elysium_atlas") // that mod only marks what somebody has been to
				|| !landmark.components().contains(LandmarkComponentTypes.POS)
				|| this.exploredChunk(dimension, ChunkPos.containing(landmark.components().get(LandmarkComponentTypes.POS)))
			: this.sharedPlayers().contains(landmark.owner());
	}

	default int chunkCount() {
		return this.chunks().values().stream().mapToInt(BitSet::cardinality).sum();
	}

	default int structureCount() {
		return this.starts().values().stream().mapToInt(Set::size).sum();
	}

	default BitSet limit(ResourceKey<Level> dimension, RegionPos regionPos, BitSet chunks) {
		if (!this.personal() && Surveyor.CONFIG.networking.terrain.atLeast(NetworkMode.SERVER)) {
			return chunks;
		} else {
			if (this.chunks().contains(dimension, regionPos)) {
				chunks.and((BitSet)this.chunks().get(dimension, regionPos));
			} else {
				chunks.clear();
			}

			return chunks;
		}
	}

	default Map<RegionPos, BitSet> limit(ResourceKey<Level> dimension, Map<RegionPos, BitSet> chunks) {
		if (!this.personal() && Surveyor.CONFIG.networking.terrain.atLeast(NetworkMode.SERVER)) {
			return chunks;
		} else {
			if (this.chunks().row(dimension).isEmpty()) {
				chunks.clear();
			} else {
				chunks.forEach((regionPos, set) -> this.limit(dimension, regionPos, set));
			}

			return chunks;
		}
	}

	default Multimap<ResourceKey<Structure>, ChunkPos> limit(ResourceKey<Level> dimension, Multimap<ResourceKey<Structure>, ChunkPos> starts) {
		if (!this.personal() && Surveyor.CONFIG.networking.structures.atLeast(NetworkMode.SERVER)) {
			return starts;
		} else {
			if (this.starts().row(dimension).isEmpty()) {
				starts.clear();
			} else {
				starts.keySet().removeIf(key -> !this.starts().contains(dimension, key));
				starts.entries().removeIf(e -> !((LongSet)this.starts().get(dimension, e.getKey())).contains(((ChunkPos)e.getValue()).pack()));
			}

			return starts;
		}
	}

	default Table<UUID, Identifier, Landmark> limit(ResourceKey<Level> dimension, Table<UUID, Identifier, Landmark> landmarks) {
		Table<UUID, Identifier, Landmark> outTable = HashBasedTable.create(landmarks);
		outTable.values().removeIf(l -> !this.exploredLandmark(dimension, l));
		return outTable;
	}

	default Multimap<UUID, Identifier> limit(ResourceKey<Level> dimension, WorldLandmarks landmarks, Multimap<UUID, Identifier> keys) {
		Multimap<UUID, Identifier> toRemove = HashMultimap.create();
		keys.forEach((uuid, id) -> {
			if (!landmarks.contains(uuid, id) || !this.exploredLandmark(dimension, landmarks.get(uuid, id))) {
				toRemove.put(uuid, id);
			}
		});
		toRemove.forEach(keys::remove);
		return keys;
	}

	default void updateClientForMergeRegion(WorldSummary summary, RegionPos regionPos, BitSet chunks) {
		SurveyorClientEvents.Invoke.terrainUpdated(summary, Map.of(regionPos, chunks));
		Multimap<UUID, Identifier> landmarkKeys = HashMultimap.create();
		WorldLandmarks landmarks = summary == null ? null : summary.landmarks();
		if (landmarks != null) {
			Set<ChunkPos> terrainKeys = chunks.stream().mapToObj(regionPos::toChunk).collect(Collectors.toSet());
			landmarks.asMap(this)
				.values()
				.forEach(
					landmark -> {
						if (landmark.components().contains(LandmarkComponentTypes.POS)
							&& terrainKeys.contains(ChunkPos.containing(landmark.components().get(LandmarkComponentTypes.POS)))
							&& landmark.owner().equals(WorldLandmarks.GLOBAL)) {
							landmarkKeys.put(landmark.owner(), landmark.id());
						}
					}
				);
			SurveyorClientEvents.Invoke.landmarksAdded(summary, landmarkKeys);
		}
	}

	default void updateClientForLandmarks(WorldSummary summary) {
		WorldLandmarks landmarks = summary.landmarks();
		if (landmarks != null) {
			Multimap<UUID, Identifier> unexploredLandmarks = landmarks.keySet(null);
			Multimap<UUID, Identifier> exploredLandmarks = landmarks.keySet(this);
			exploredLandmarks.forEach(unexploredLandmarks::remove);
			SurveyorClientEvents.Invoke.landmarksAdded(summary, exploredLandmarks);
			SurveyorClientEvents.Invoke.landmarksRemoved(summary, unexploredLandmarks);
		}
	}

	default void mergeRegion(ResourceKey<Level> dimension, RegionPos regionPos, BitSet chunks, boolean updateClient) {
		if (!this.chunks().contains(dimension, regionPos)) {
			this.chunks().put(dimension, regionPos, new BitSet(1024));
		}

		((BitSet)this.chunks().get(dimension, regionPos)).or(chunks);
	}

	default void replaceTerrain(Table<ResourceKey<Level>, RegionPos, BitSet> chunks, boolean updateClient) {
		for (ResourceKey<Level> dimension : chunks.rowKeySet()) {
			chunks.row(dimension).forEach((regionPos, bitSet) -> this.mergeRegion(dimension, regionPos, bitSet, updateClient));
		}

		this.chunks().putAll(chunks);
	}

	default void updateClientForAddChunk(WorldSummary summary, ChunkPos chunkPos) {
		SurveyorClientEvents.Invoke.terrainUpdated(summary, chunkPos);
		Multimap<UUID, Identifier> landmarkKeys = HashMultimap.create();
		WorldLandmarks landmarks = summary == null ? null : summary.landmarks();
		if (landmarks != null) {
			landmarks.asMap(this)
				.values()
				.forEach(
					landmark -> {
						if (landmark.components().contains(LandmarkComponentTypes.POS)
							&& chunkPos.equals(ChunkPos.containing(landmark.components().get(LandmarkComponentTypes.POS)))
							&& landmark.owner().equals(WorldLandmarks.GLOBAL)) {
							landmarkKeys.put(landmark.owner(), landmark.id());
						}
					}
				);
			SurveyorClientEvents.Invoke.landmarksAdded(summary, landmarkKeys);
		}
	}

	default void addChunk(ResourceKey<Level> dimension, ChunkPos pos, boolean updateClient) {
		RegionPos regionPos = RegionPos.of(pos);
		if (!this.chunks().contains(dimension, regionPos)) {
			this.chunks().put(dimension, regionPos, new BitSet(1024));
		}

		((BitSet)this.chunks().get(dimension, regionPos)).set(RegionPos.chunkToBit(pos));
	}

	default void updateClientForAddStructure(WorldSummary summary, ResourceKey<Structure> structureKey, ChunkPos pos) {
		SurveyorClientEvents.Invoke.structuresAdded(summary, structureKey, pos);
	}

	default void addStructure(ResourceKey<Level> dimension, ResourceKey<Structure> structureKey, ChunkPos pos) {
		if (!this.starts().contains(dimension, structureKey)) {
			this.starts().put(dimension, structureKey, new LongOpenHashSet());
		}

		((LongSet)this.starts().get(dimension, structureKey)).add(pos.pack());
	}

	default void mergeStructures(ResourceKey<Level> dimension, ResourceKey<Structure> structureKey, LongSet starts) {
		if (!this.starts().contains(dimension, structureKey)) {
			this.starts().put(dimension, structureKey, new LongOpenHashSet());
		}

		((LongSet)this.starts().get(dimension, structureKey)).addAll(starts);
	}

	default void replaceStructures(Table<ResourceKey<Level>, ResourceKey<Structure>, LongSet> starts) {
		for (ResourceKey<Level> dimension : starts.rowKeySet()) {
			starts.row(dimension).forEach((key, startSet) -> this.mergeStructures(dimension, (ResourceKey<Structure>)key, startSet));
		}

		starts.putAll(starts);
	}

	default CompoundTag write(CompoundTag nbt) {
		CompoundTag terrainCompound = new CompoundTag();
		this.chunks().rowMap().forEach((dimension, map) -> {
			LongList regionLongs = new LongArrayList();

			for (Entry<RegionPos, BitSet> entry : map.entrySet()) {
				regionLongs.add(entry.getKey().toLong());
				if (entry.getValue().cardinality() == 1024) {
					regionLongs.add(-1L);
				} else {
					long[] chunks = entry.getValue().toLongArray();
					regionLongs.add(chunks.length);
					regionLongs.addAll(LongList.of(chunks));
				}
			}

			terrainCompound.putLongArray(dimension.identifier().toString(), regionLongs.toLongArray());
		});
		nbt.put("exploredTerrain", terrainCompound);
		CompoundTag structuresCompound = new CompoundTag();
		this.starts().rowMap().forEach((dimension, map) -> {
			CompoundTag worldStructuresCompound = new CompoundTag();

			for (ResourceKey<Structure> structure : map.keySet()) {
				worldStructuresCompound.putLongArray(structure.identifier().toString(), ((LongSet)map.get(structure)).toLongArray());
			}

			structuresCompound.put(dimension.identifier().toString(), worldStructuresCompound);
		});
		nbt.put("exploredStructures", structuresCompound);
		return nbt;
	}

	default void read(CompoundTag nbt) {
		CompoundTag terrainCompound = nbt.getCompound("exploredTerrain").orElse(new CompoundTag());
		this.chunks().clear();
		this.starts().clear();

		for (String dimensionString : terrainCompound.keySet()) {
			ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, Identifier.tryParse(dimensionString));
			long[] regionArray = terrainCompound.getLongArray(dimensionString).orElse(new long[0]);

			for (int i = 0; i + 1 < regionArray.length; i += 2) {
				RegionPos regionPos = RegionPos.of(regionArray[i]);
				int bitLength = (int)regionArray[i + 1];
				if (bitLength == -1) {
					BitSet set = new BitSet(1024);
					set.set(0, 1024);
					this.chunks().put(dimension, regionPos, set);
				} else {
					long[] bitArray = new long[bitLength];
					System.arraycopy(regionArray, i + 2, bitArray, 0, bitLength);
					this.chunks().put(dimension, regionPos, BitSet.valueOf(bitArray));
					i += bitLength;
				}
			}
		}

		CompoundTag structuresCompound = nbt.getCompound("exploredStructures").orElse(new CompoundTag());

		for (String dimensionString : structuresCompound.keySet()) {
			ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, Identifier.tryParse(dimensionString));
			CompoundTag worldStructuresCompound = structuresCompound.getCompound(dimensionString).orElse(new CompoundTag());

			for (String key : worldStructuresCompound.keySet()) {
				this.starts()
					.put(
						dimension,
						ResourceKey.create(Registries.STRUCTURE, Identifier.tryParse(key)),
						new LongOpenHashSet(worldStructuresCompound.getLongArray(key).orElse(new long[0]))
					);
			}
		}
	}
}
