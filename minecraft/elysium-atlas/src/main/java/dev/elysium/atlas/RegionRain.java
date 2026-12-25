package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Regional rain. Ecliptic Seasons runs one rain timer for the whole overworld, so this decides which regions take
 * part in each rain: in a day-long window a region is wet or dry, wet with the chance its climate gives that month
 * (bake/region_rain.py, the same climate map as the Illuminate sky, so the two agree). Both sides work it out from
 * the synced game time and the position, so players agree without any packets. Only in atlas worlds, known by their
 * variant biomes (elysium:eco/ID/...).
 */
public final class RegionRain {
    private static final long WINDOW = 24000;
    private static final float DRY_SEASON = 0.5f;
    private static final double WORLD_METRES_PER_BLOCK = 15;
    /** By ecoregion id, January first. */
    private static final Map<Integer, float[]> TABLE = load();
    private static final Grid GRID = Grid.load();
    private static final Set<Level> ATLAS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static final Method SOLAR_TERM = findSolarTerm();

    /** Client only: how much of the world's rain falls where the player stands, eased so borders fade. */
    public static volatile float localShare = 1f;

    private RegionRain() {}

    /** Whether the world's current rain, if any, reaches this position. */
    public static boolean reaches(Level level, BlockPos pos) {
        if (!level.dimension().equals(Level.OVERWORLD) || !isAtlas(level, pos)) return true;
        return takesPart(level, GRID.at(pos.getX(), pos.getZ()));
    }

    /**
     * Ecliptic keeps snow depth per biome, and a biome with no region (river, cave, shore) spans dry and wet country,
     * so it piles up there on every storm. Where the region is in its dry season, don't show that cover: otherwise
     * white patches sit in bare ground. Variant biomes hold their own depth and are left to it.
     */
    public static boolean hidesSnow(Level level, BlockPos pos) {
        if (!level.dimension().equals(Level.OVERWORLD)) return false;
        float[] months = TABLE.get(GRID.at(pos.getX(), pos.getZ()));
        if (months == null || atTerm(months, solarTerm(level)) >= DRY_SEASON) return false;
        return isAtlas(level, pos) && !isVariant(level, pos);
    }

    /** Whether an ecoregion is taking part in rain during this window; true for regions with no data. */
    public static boolean takesPart(Level level, int region) {
        float[] months = TABLE.get(region);
        if (months == null) return true;
        float share = atTerm(months, solarTerm(level));
        return roll(region, level.getGameTime() / WINDOW) < share;
    }

    /** Remembered once any position asked about had a variant biome. */
    private static boolean isAtlas(Level level, BlockPos pos) {
        if (ATLAS.contains(level)) return true;
        boolean variant = isVariant(level, pos);
        if (variant) ATLAS.add(level);
        return variant;
    }

    private static boolean isVariant(Level level, BlockPos pos) {
        return level.getBiome(pos).unwrapKey()
                .map(k -> k.identifier().getNamespace().equals("elysium") && k.identifier().getPath().startsWith("eco/"))
                .orElse(false);
    }

    /** data/ecoregions.bin of Illuminate: header, then ids plus 1 on square cells, rows north to south. */
    private record Grid(int cell, int i0, int j0, int w, int h, ByteBuffer ids) {
        static Grid load() {
            try (InputStream in = RegionRain.class.getResourceAsStream("/elysium_atlas/ecoregions.bin")) {
                if (in == null) throw new IllegalStateException("ecoregions.bin is missing");
                ByteBuffer b = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
                // the header's cell is in blocks of mpb metres; the world is 15 m a block
                int cell = (int) Math.round((b.getShort(6) & 0xFFFF) * b.getFloat(24) / WORLD_METRES_PER_BLOCK);
                return new Grid(cell, b.getInt(8), b.getInt(12), b.getInt(16), b.getInt(20), b.position(28));
            } catch (IOException e) {
                throw new IllegalStateException("ecoregions.bin", e);
            }
        }

        /** The ecoregion id, -1 at sea or off the map. */
        int at(int x, int z) {
            int i = Math.floorDiv(x, cell) - i0, j = Math.floorDiv(z, cell) - j0;
            if (i < 0 || j < 0 || i >= w || j >= h) return -1;
            return (ids.getShort(28 + 2 * (j * w + i)) & 0xFFFF) - 1;
        }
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
