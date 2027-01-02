package dev.elysium.map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * What the charcoal map scribbles on a chunk. Each ecoregion's trees and shrubs come from map_art.json, which
 * tools/gen_art.py writes from the region database; the biome's kind says how thick they stand.
 */
final class MapArt {
	private static final Map<String, Region> REGIONS = load();
	private static final Map<String, SketchPainter.Growth> KNOWN = new HashMap<>();

	private record Region(float cover, @Nullable SketchPainter.Mix trees, @Nullable SketchPainter.Mix open) {
	}

	private MapArt() {
	}

	private static Map<String, Region> load() {
		Map<String, Region> regions = new HashMap<>();
		try (Reader reader = new InputStreamReader(MapArt.class.getResourceAsStream("/assets/elysium_map/map_art.json"), StandardCharsets.UTF_8)) {
			for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
				JsonObject region = entry.getValue().getAsJsonObject();
				regions.put(entry.getKey(), new Region(region.get("cover").getAsFloat(), mix(region.getAsJsonObject("trees")), mix(region.getAsJsonObject("open"))));
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return regions;
	}

	private static @Nullable SketchPainter.Mix mix(@Nullable JsonObject weights) {
		if (weights == null) return null;
		SketchPainter.Glyph[] glyphs = new SketchPainter.Glyph[weights.size()];
		float[] upTo = new float[weights.size()];
		int i = 0;
		float total = 0;
		for (var entry : weights.entrySet()) {
			glyphs[i] = SketchPainter.Glyph.valueOf(entry.getKey().toUpperCase(java.util.Locale.ROOT));
			total += entry.getValue().getAsFloat();
			upTo[i++] = total;
		}
		return new SketchPainter.Mix(glyphs, upTo);
	}

	private static SketchPainter.Mix only(SketchPainter.Glyph glyph) {
		return new SketchPainter.Mix(new SketchPainter.Glyph[]{glyph}, new float[]{1});
	}

	/** @param look the vanilla biome the chunk is drawn as, @param biome what it really is */
	static SketchPainter.Growth growth(Identifier look, @Nullable Identifier biome) {
		return KNOWN.computeIfAbsent(look + " " + biome, key -> read(look.getPath(), biome == null ? "" : biome.getPath()));
	}

	/** What a biome of the Nether is scribbled with: one or two drawings of its own, few enough that the coasts stay the loudest. */
	static SketchPainter.Growth nether(@Nullable Identifier biome) {
		return KNOWN.computeIfAbsent("nether " + biome, key -> {
			SketchPainter.Ground dots = SketchPainter.Ground.DOTS;
			return switch (biome == null ? "" : biome.getPath()) {
				case "crimson_forest", "warped_forest" -> new SketchPainter.Growth(0.5f, only(SketchPainter.Glyph.FUNGUS), null, dots);
				case "spore_field" -> new SketchPainter.Growth(0.42f, only(SketchPainter.Glyph.MUSHROOM), null, dots);
				case "great_roots" -> new SketchPainter.Growth(0.45f, only(SketchPainter.Glyph.ROOT), null, SketchPainter.Ground.TUFTS);
				case "undergrowth" -> new SketchPainter.Growth(0.45f, only(SketchPainter.Glyph.SHRUB), null, SketchPainter.Ground.TUFTS);
				case "star_cavern" -> new SketchPainter.Growth(0.5f, only(SketchPainter.Glyph.STAR), null, dots);
				case "folded_ground" -> new SketchPainter.Growth(0.35f, only(SketchPainter.Glyph.FOLD), null, SketchPainter.Ground.TUFTS);
				case "slag_terraces" -> new SketchPainter.Growth(0.5f, only(SketchPainter.Glyph.STRATA), null, dots);
				case "basalt_deltas", "withered_abyss" -> new SketchPainter.Growth(0.5f, only(SketchPainter.Glyph.COLUMNS), null, dots);
				case "soul_sand_valley", "visceral_heap" -> new SketchPainter.Growth(0.35f, only(SketchPainter.Glyph.BONES), null, dots);
				case "crystalline_chasm" -> new SketchPainter.Growth(0.5f, only(SketchPainter.Glyph.CRYSTAL), null, dots);
				case "alpha_islands" -> new SketchPainter.Growth(0.4f, only(SketchPainter.Glyph.BROADLEAF), null, SketchPainter.Ground.TUFTS);
				default -> new SketchPainter.Growth(0, null, null, dots);
			};
		});
	}

	private static SketchPainter.Growth read(String look, String biome) {
		String name = look + " " + biome;
		boolean conifer = name.matches(".*(taiga|grove|windswept_forest|conifer|pine|spruce|fir).*");
		boolean woods = conifer || name.matches(".*(forest|woods|wooded|jungle|mangrove).*");
		boolean desert = name.matches(".*(desert|dune|badlands|playa|salt).*");
		boolean swamp = name.matches(".*(swamp|marsh|bayou|bog|wetland|mangrove).*");
		boolean open = look.matches("plains|sunflower_plains|meadow|savanna|savanna_plateau|desert|badlands|snowy_plains");

		String[] parts = biome.split("/");
		Region region = parts.length > 2 && parts[0].equals("eco") ? REGIONS.get(parts[1]) : null;
		float cover;
		SketchPainter.Mix trees, low;
		if (region != null) {
			cover = woods ? Math.max(region.cover, 0.7f) : open ? region.cover * 0.35f : region.cover;
			trees = region.trees;
			low = region.open;
		} else {
			cover = woods ? 0.75f : swamp ? 0.3f : open ? 0.05f : 0.1f;
			trees = only(conifer ? SketchPainter.Glyph.CONIFER : name.contains("savanna") ? SketchPainter.Glyph.SPREAD : SketchPainter.Glyph.BROADLEAF);
			low = desert ? only(SketchPainter.Glyph.CACTUS) : null;
		}
		SketchPainter.Ground ground = swamp ? SketchPainter.Ground.REEDS : desert ? SketchPainter.Ground.DOTS : SketchPainter.Ground.TUFTS;
		return new SketchPainter.Growth(cover, trees, low, ground);
	}
}
