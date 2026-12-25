package dev.elysium.menu;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;

/**
 * Folds an ecoregion's variant biomes (elysium:eco/232/jungle, "Hainan Rainforest (Jungle)") into one
 * name for the biome title banner, so walking between variants is not announced as a new place.
 */
public final class RegionNames {
	private static final String NAMESPACE = "elysium_region";
	private static final Pattern VARIANT = Pattern.compile("eco/(\\d+)(/.+)?");
	private static final Map<String, String> NAMES = new ConcurrentHashMap<>();

	private RegionNames() {
	}

	public static Identifier region(Identifier biome) {
		if (!biome.getNamespace().equals("elysium")) return biome;
		Matcher m = VARIANT.matcher(biome.getPath());
		if (!m.matches()) return biome;
		String key = "biome.elysium." + biome.getPath().replace('/', '.');
		Language language = Language.getInstance();
		if (!language.has(key)) return biome;
		NAMES.put("biome." + NAMESPACE + ".eco." + m.group(1), language.getOrDefault(key).replaceFirst(" \\([^()]*\\)$", ""));
		return Identifier.fromNamespaceAndPath(NAMESPACE, "eco/" + m.group(1));
	}

	/** The name stored for a region title key, or null if the key is not one of ours. */
	public static String name(String translationKey) {
		return NAMES.get(translationKey);
	}
}
