package dev.elysium.map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import folk.sisby.antique_atlas.AntiqueAtlas;
import java.io.Reader;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

/**
 * Which vanilla biome's drawings a modded or regional biome uses.
 * A regional variant (elysium:eco/...) takes its parent biome's drawings. biome_looks.json covers the parents.
 */
public final class BiomeLooks {
	private static final Identifier FILE = Identifier.fromNamespaceAndPath("elysium_map", "biome_looks.json");
	private static final @Nullable MethodHandle PARENT_OF = findParentOf();
	private static Map<Identifier, Identifier> looks = Map.of();

	private BiomeLooks() {
	}

	/** The elysium_atlas mod knows the parents. The map works without it. */
	private static @Nullable MethodHandle findParentOf() {
		if (!FabricLoader.getInstance().isModLoaded("elysium_atlas")) return null;
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("dev.elysium.atlas.Variants"), "parentOf", MethodType.methodType(Identifier.class, Identifier.class));
		} catch (ReflectiveOperationException e) {
			AntiqueAtlas.LOGGER.error("[Elysium Map] Can't read parent biomes from elysium_atlas. Regional biomes fall back to their tags.", e);
			return null;
		}
	}

	public static void reload(ResourceManager manager) {
		Map<Identifier, Identifier> loaded = new HashMap<>();
		try (Reader reader = manager.getResourceOrThrow(FILE).openAsReader()) {
			JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
			for (Map.Entry<String, JsonElement> look : root.entrySet()) {
				for (JsonElement biome : look.getValue().getAsJsonArray()) loaded.put(Identifier.parse(biome.getAsString()), Identifier.parse(look.getKey()));
			}
		} catch (Exception e) {
			AntiqueAtlas.LOGGER.error("[Elysium Map] Error reading {}", FILE, e);
		}
		looks = loaded;
	}

	/** The biome whose tiles to use, or null when neither the biome nor its parent is in the table. */
	public static @Nullable Identifier lookOf(Identifier biome) {
		Identifier parent = null;
		if (PARENT_OF != null) {
			try {
				parent = (Identifier) PARENT_OF.invokeExact(biome);
			} catch (Throwable e) {
				throw new IllegalStateException(e);
			}
		}
		if (parent == null) return looks.get(biome);
		return looks.getOrDefault(parent, parent);
	}
}
