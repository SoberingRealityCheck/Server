package dev.elysium.map;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

/**
 * What each mapped chunk is called: the ecoregion of a regional biome, or the biome itself in the Nether. The names come
 * from the biomes' own translations, so a new region needs nothing added here.
 */
public final class PlaceNames {
	/** One named place: where its mapped chunks lie on average, and how many there are. */
	public static final class Place {
		public final String name;
		private long sumX, sumZ;
		private int count;

		private Place(String name) {
			this.name = name;
		}

		public int count() {
			return count;
		}

		/** Centre of the mapped chunks, in blocks. */
		public double x() {
			return (double) sumX / count * 16 + 8;
		}

		public double z() {
			return (double) sumZ / count * 16 + 8;
		}
	}

	private final Map<String, Place> places = new HashMap<>();
	private final Map<Identifier, String> names = new HashMap<>();
	private final Long2ObjectMap<Place> chunks = new Long2ObjectOpenHashMap<>();
	private final Long2ObjectMap<Map<String, long[]>> vistas = new Long2ObjectOpenHashMap<>();
	private static final int CELL_CHUNKS = Vista.CELL / 16;

	public void set(ChunkPos pos, @Nullable Identifier biome) {
		String name = biome == null ? "" : names.computeIfAbsent(biome, PlaceNames::nameOf);
		Place place = name.isEmpty() ? null : places.computeIfAbsent(name, Place::new);
		long key = ChunkPos.pack(pos.x(), pos.z());
		Place old = place == null ? chunks.remove(key) : chunks.put(key, place);
		if (old == place) return;
		if (old != null) {
			old.sumX -= pos.x();
			old.sumZ -= pos.z();
			old.count--;
		}
		if (place != null) {
			place.sumX += pos.x();
			place.sumZ += pos.z();
			place.count++;
		}
	}

	/** Counts what has been seen of a square of distant land ({@link Vista#places}), in place of what was before. */
	void setVista(long key, Map<String, long[]> seen) {
		Map<String, long[]> old = vistas.put(key, seen);
		if (old != null) old.forEach((name, sum) -> count(name, sum, -1));
		seen.forEach((name, sum) -> count(name, sum, 1));
	}

	private void count(String name, long[] sum, int sign) {
		Place place = places.computeIfAbsent(name, Place::new);
		int weight = sign * CELL_CHUNKS * CELL_CHUNKS;
		place.count += (int) (weight * sum[0]);
		place.sumX += weight * (sum[1] * CELL_CHUNKS + sum[0] * (CELL_CHUNKS / 2));
		place.sumZ += weight * (sum[2] * CELL_CHUNKS + sum[0] * (CELL_CHUNKS / 2));
	}

	public @Nullable Place at(int chunkX, int chunkZ) {
		return chunks.get(ChunkPos.pack(chunkX, chunkZ));
	}

	public @Nullable Place named(String name) {
		return places.get(name);
	}

	public Collection<Place> all() {
		return places.values();
	}

	/** "" for biomes that don't name a place. */
	static String nameOf(Identifier biome) {
		boolean region = biome.getNamespace().equals("elysium") && biome.getPath().startsWith("eco/");
		String key = "biome." + biome.getNamespace() + "." + biome.getPath().replace('/', '.');
		if (!Language.getInstance().has(key)) return "";
		String name = Language.getInstance().getOrDefault(key);
		// A region's biomes are "Ozark Highlands" and "Ozark Highlands (Wetland)".
		int bracket = name.indexOf(" (");
		if (region) return bracket < 0 ? name : name.substring(0, bracket);
		return NetherSurvey.isNetherBiome(biome) ? name : "";
	}
}
