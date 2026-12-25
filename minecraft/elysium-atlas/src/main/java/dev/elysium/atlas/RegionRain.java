package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Regional rain. Ecliptic Seasons runs one rain timer for the whole overworld, so this decides which regions take
 * part in each rain: in a day-long window a region is wet or dry, wet with the chance its climate gives that month
 * (bake/region_rain.py, the same climate map as the Illuminate sky). Both sides work it out from the synced game
 * time and biome, so players agree without any packets. Only variant biomes (elysium:eco/ID/...) carry a region;
 * everywhere else rains as before.
 */
public final class RegionRain {
    private static final long WINDOW = 24000;
    /** By ecoregion id, January first. */
    private static final Map<Integer, float[]> TABLE = load();
    private static final Map<ResourceKey<Biome>, Integer> REGIONS = new ConcurrentHashMap<>();

    private static final Method SOLAR_TERM = findSolarTerm();

    /** Client only: how much of the world's rain falls where the player stands, eased so borders fade. */
    public static volatile float localShare = 1f;

    private RegionRain() {}

    /** Whether the world's current rain, if any, reaches this position. */
    public static boolean reaches(Level level, BlockPos pos) {
        int region = level.getBiome(pos).unwrapKey().map(RegionRain::region).orElse(-1);
        float[] months = TABLE.get(region);
        if (months == null) return true;
        float share = atTerm(months, solarTerm(level));
        return roll(region, level.getGameTime() / WINDOW) < share;
    }

    /** Ecliptic's term by reflection, so the build needs no Ecliptic jar; -1 without it. */
    private static int solarTerm(Level level) {
        if (SOLAR_TERM == null) return -1;
        try {
            return ((Enum<?>) SOLAR_TERM.invoke(null, level)).ordinal();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Ecliptic solar term", e);
        }
    }

    private static Method findSolarTerm() {
        try {
            return Class.forName("com.teamtea.eclipticseasons.api.util.EclipticUtil")
                    .getMethod("getNowSolarTerm", Level.class);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static int region(ResourceKey<Biome> key) {
        return REGIONS.computeIfAbsent(key, k -> {
            String[] path = k.identifier().getPath().split("/");
            boolean variant = k.identifier().getNamespace().equals("elysium") && path.length > 2 && path[0].equals("eco");
            return variant ? Integer.parseInt(path[1]) : -1;
        });
    }

    /** @param solarTerm 0 = beginning of spring (early February), two per month; 24 = none */
    private static float atTerm(float[] months, int solarTerm) {
        if (solarTerm < 0 || solarTerm > 23) return 1f;
        // Middle of the term in months from 1 January, then between the two nearest mid-month values.
        float at = (1.15f + solarTerm * 0.5f + 0.25f - 0.5f) % 12f;
        int m = (int) at;
        float t = at - m;
        return months[m % 12] * (1 - t) + months[(m + 1) % 12] * t;
    }

    /** An even spread over 0..1 from the region and window (SplitMix64's mixer). */
    private static float roll(int region, long window) {
        long z = window * 0x9E3779B97F4A7C15L + region * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return ((z ^ (z >>> 31)) >>> 40) * 0x1p-24f;
    }

    private static Map<Integer, float[]> load() {
        Map<Integer, float[]> out = new HashMap<>();
        try (InputStream in = RegionRain.class.getResourceAsStream("/elysium_atlas/region_rain.json")) {
            if (in == null) return out;
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                JsonArray a = e.getValue().getAsJsonArray();
                float[] months = new float[12];
                for (int i = 0; i < 12; i++) months[i] = a.get(i).getAsFloat();
                out.put(Integer.parseInt(e.getKey()), months);
            }
        } catch (IOException e) {
            throw new IllegalStateException("region_rain.json", e);
        }
        return out;
    }
}
