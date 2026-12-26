package dev.elysium.grass;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;

/** One biome's own grass: a seed, and what regions.json says about the ecoregion it belongs to. */
record Region(int seed, float height, float straw, float cover) {
    static final Region PLAIN = new Region(0, 1F, 0.08F, 0.25F);
    private static final Map<String, float[]> LOOKS = load();
    private static final Map<Identifier, Region> CACHE = new ConcurrentHashMap<>();

    static Region of(Identifier biome) {
        return CACHE.computeIfAbsent(biome, Region::make);
    }

    private static Region make(Identifier biome) {
        int seed = biome.hashCode();
        String[] path = biome.getPath().split("/"); // elysium:eco/392/plains
        String number = !ElysiumGrass.settings.region.isEmpty() ? ElysiumGrass.settings.region : path.length > 2 && path[0].equals("eco") ? path[1] : "";
        float[] look = LOOKS.getOrDefault(number, new float[] {0.8F, 1.2F, 0F, 0.2F, 0.1F, 0.4F});
        return new Region(seed, Meadow.range(look[0], look[1], seed, 7), Meadow.range(look[2], look[3], seed, 8), Meadow.range(look[4], look[5], seed, 9));
    }

    private static Map<String, float[]> load() {
        Map<String, float[]> looks = new HashMap<>();
        try (Reader in = new InputStreamReader(Region.class.getResourceAsStream("/regions.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                if (!(e.getValue() instanceof JsonObject o)) continue;
                float[] look = new float[6];
                int i = 0;
                for (String key : new String[] {"height", "straw", "cover"}) {
                    for (var v : o.getAsJsonArray(key)) look[i++] = v.getAsFloat();
                }
                looks.put(e.getKey(), look);
            }
        } catch (IOException | RuntimeException e) {
            ElysiumGrass.LOG.warn("regions.json could not be read, every region gets the same grass", e);
        }
        return looks;
    }
}
