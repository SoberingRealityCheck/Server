package dev.elysium.guide;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * The long text on a species' own page: articles.json (tools/gen_articles.py), by species, so that every region's raven shares one.
 * Paragraphs are parted by a line break. A species without one shows its short text instead.
 */
public final class Articles {
    private static final Map<String, String> ALL = new HashMap<>();

    static void load() {
        try (var in = new InputStreamReader(Articles.class.getResourceAsStream("/elysium_guide/articles.json"), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) ALL.put(e.getKey(), e.getValue().getAsString());
        } catch (Exception e) {
            throw new IllegalStateException("elysium_guide: cannot read articles.json", e);
        }
    }

    /** The article for a page, or "". An animal of a region goes by its species, unless that region's is another one (species/region), any other by its entity, a plant by its id. */
    public static String of(Guide.Species s) {
        if (!s.animal()) return ALL.getOrDefault("plant/" + s.id(), "");
        String[] id = s.id().split("/");          // elysium_fauna:creature/species/ecoregion
        boolean local = id.length == 3 && Locals.region(s.id()) != 0;
        String own = local ? ALL.getOrDefault("animal/" + id[1] + "/" + id[2], ALL.get("animal/" + id[1])) : null;
        return own != null ? own : ALL.getOrDefault("creature/" + s.entity(), "");
    }
}
