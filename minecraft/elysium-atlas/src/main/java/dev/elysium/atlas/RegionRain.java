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
 *
 * A dry region that sits out a thunderstorm gets its wind instead: a dust storm, see {@link #dust}.
 */
public final class RegionRain {
    private static final long WINDOW = 24000;
    private static final double WORLD_METRES_PER_BLOCK = 15;
    /** By ecoregion id, January first. */
    private static final Map<Integer, float[]> TABLE = load("region_rain.json");
    /** How readily a region's ground blows, 0 to 1, by ecoregion id, January first. Regions that never do are left out. */
    private static final Map<Integer, float[]> DUST = load("region_dust.json");
    /** Weaker storms than this don't rise at all, so whatever a storm brings out can be seen to have a storm around it. */
    private static final float FAINTEST = 0.35f;
    /** What {@link #regionAt} answers where the regions don't apply. */
    public static final int NOWHERE = Integer.MIN_VALUE;
    private static final Grid GRID = Grid.load();
    private static final Set<Level> ATLAS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static final Method SOLAR_TERM = findSolarTerm();

    /** Client only: how much of the world's rain falls where the player stands, eased so borders fade. */
    public static volatile float localShare = 1f;

    private RegionRain() {}

    /** Whether the world's current rain, if any, reaches this position. */
    public static boolean reaches(Level level, BlockPos pos) {
        int region = regionAt(level, pos);
        return region == NOWHERE || takesPart(level, region);
    }

    /** The ecoregion whose weather a position has; {@link #NOWHERE} where rain is left as the game has it. */
    public static int regionAt(Level level, BlockPos pos) {
        if (!level.dimension().equals(Level.OVERWORLD) || !isAtlas(level, pos)) return NOWHERE;
        return GRID.at(pos.getX(), pos.getZ());
    }

    /**
     * How strong a dust storm blows here, 0 for none: dry country that a thunderstorm brings no rain. The strength is
     * drawn for each region and window. The sky darkens and monsters come out as in any thunderstorm.
     */
    public static float dust(Level level, BlockPos pos) {
        if (!thunders(level)) return 0;
        int region = regionAt(level, pos);
        return region == NOWHERE || takesPart(level, region) ? 0 : dustStorm(level, region);
    }

    private static float dustStorm(Level level, int region) {
        float strength = dustiness(level, region) * (0.6f + 0.4f * roll(~region, level.getGameTime() / WINDOW));
        return strength < FAINTEST ? 0 : strength;
    }

    /** How readily the ground of an ecoregion blows at this time of year, 0 to 1. */
    public static float dustiness(Level level, int region) {
        float[] months = DUST.get(region);
        return months == null ? 0 : atTerm(months, solarTerm(level));
    }

    /** A thunderstorm over the world, whether or not it reaches the player: isThundering answers for the player's region. */
    private static boolean thunders(Level level) {
        WorldWeather weather = (WorldWeather) level;
        return weather.elysium$thunder() * weather.elysium$rain() > 0.9f;
    }

    /** The world's own weather, before a client's is cut to the player's region. */
    public interface WorldWeather {
        float elysium$rain();
        float elysium$thunder();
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

    private static Map<Integer, float[]> load(String table) {
        Map<Integer, float[]> out = new HashMap<>();
        try (InputStream in = RegionRain.class.getResourceAsStream("/elysium_atlas/" + table)) {
            if (in == null) return out;
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                JsonArray a = e.getValue().getAsJsonArray();
                float[] months = new float[12];
                for (int i = 0; i < 12; i++) months[i] = a.get(i).getAsFloat();
                out.put(Integer.parseInt(e.getKey()), months);
            }
        } catch (IOException e) {
            throw new IllegalStateException(table, e);
        }
        return out;
    }
}
