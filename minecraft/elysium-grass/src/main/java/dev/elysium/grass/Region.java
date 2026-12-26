package dev.elysium.grass;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;

/**
 * One biome's own grass: a seed, and what regions.json says about the ecoregion
 * it belongs to, each value picked by that seed from the region's range.
 * Height is in blocks. The file is made from the region yaml by tools/regions.py.
 */
record Region(int seed, float cover, float height, float lean, float straw, float seedHeads, float patchy, Map<Season, Change> seasons) {
    enum Season { SPRING, SUMMER, AUTUMN, WINTER }

    /** What a season multiplies. */
    record Change(float straw, float height) {
        static final Change NONE = new Change(1F, 1F);
    }

    private record Look(Map<String, float[]> ranges, Map<Season, Change> seasons) {}

    private static final String[] KEYS = {"cover", "height", "lean", "straw", "seed_heads", "patchy"};
    /** For biomes outside our regions: light, short, green grass. */
    private static final Look OTHER = new Look(Map.of("cover", new float[] {0.1F, 0.3F}, "height", new float[] {0.40F, 0.60F}, "lean", new float[] {0.12F, 0.30F},
            "straw", new float[] {0F, 0.15F}, "seed_heads", new float[] {0F, 0.2F}, "patchy", new float[] {0.3F, 0.6F}), Map.of());
    private static final Map<String, Look> LOOKS = load();
    static final Region PLAIN = pick(0, OTHER);
    private static final Map<Identifier, Region> CACHE = new ConcurrentHashMap<>();

    static Region of(Identifier biome) {
        return CACHE.computeIfAbsent(biome, Region::make);
    }

    Change now() {
        return seasons.getOrDefault(Seasons.now(), Change.NONE);
    }

    private static Region make(Identifier biome) {
        String[] path = biome.getPath().split("/"); // elysium:eco/392/plains
        String number = !ElysiumGrass.settings.region.isEmpty() ? ElysiumGrass.settings.region : path.length > 2 && path[0].equals("eco") ? path[1] : "";
        return pick(biome.hashCode(), LOOKS.getOrDefault(number, OTHER));
    }

    private static Region pick(int seed, Look look) {
        float[] v = new float[KEYS.length];
        for (int i = 0; i < v.length; i++) {
            float[] range = look.ranges.get(KEYS[i]);
            v[i] = Meadow.range(range[0], range[1], seed, 7 + i);
        }
        return new Region(seed, v[0], v[1], v[2], v[3], v[4], v[5], look.seasons);
    }

    private static Map<String, Look> load() {
        Map<String, Look> looks = new HashMap<>();
        try (Reader in = new InputStreamReader(Region.class.getResourceAsStream("/regions.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                if (!(e.getValue() instanceof JsonObject o) || !o.has("cover")) continue;
                Map<String, float[]> ranges = new HashMap<>();
                for (String key : KEYS) {
                    var range = o.getAsJsonArray(key);
                    ranges.put(key, new float[] {range.get(0).getAsFloat(), range.get(1).getAsFloat()});
                }
                Map<Season, Change> seasons = new EnumMap<>(Season.class);
                JsonObject by = o.getAsJsonObject("seasons");
                for (Season season : Season.values()) {
                    JsonObject c = by.getAsJsonObject(season.name().toLowerCase(Locale.ROOT));
                    seasons.put(season, new Change(c.get("straw").getAsFloat(), c.get("height").getAsFloat()));
                }
                looks.put(e.getKey(), new Look(ranges, seasons));
            }
        } catch (IOException | RuntimeException e) {
            ElysiumGrass.LOG.warn("regions.json could not be read, every region gets the same grass", e);
        }
        return looks;
    }
}
