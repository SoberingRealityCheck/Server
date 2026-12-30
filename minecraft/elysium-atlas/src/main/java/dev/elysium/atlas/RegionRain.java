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
 * Regional weather. The overworld has one clock for wet and dry spells (WeatherClockMixin), so this decides what each
 * region gets of a wet spell: rain or snow, a thunderstorm, a dust storm, a thunderstorm whose rain never lands, or
 * nothing. A region draws again every quarter of an hour, at its own moment, with the odds its climate gives that month
 * (bake/region_weather.py, the same climate map as the Illuminate sky, so the two agree). Both sides work it out from
 * the synced game time and the position, so players agree without any packets. Only in atlas worlds, known by their
 * variant biomes (elysium:eco/ID/...).
 */
public final class RegionRain {
    public enum Kind {
        CLEAR, RAIN, THUNDER, DUST, DRY_THUNDER;

        public boolean stormy() { return this == THUNDER || this == DUST || this == DRY_THUNDER; }
        public boolean lightning() { return this == THUNDER || this == DRY_THUNDER; }
        public boolean wet() { return this == RAIN || this == THUNDER; }
    }

    private static final long WINDOW = 18000;
    private static final double WORLD_METRES_PER_BLOCK = 15;

    /** A region's chances by month, January first; see bake/region_weather.py. */
    private record Odds(float[] rain, float[] thunder, float[] dust, float[] dry, float[] blows) {}

    /** By ecoregion id; -1 for the sea and land without a region. */
    private static final Map<Integer, Odds> ODDS = load();
    /** Weaker dust than this can't be seen to be a storm. */
    private static final float FAINTEST = 0.35f;
    /** The share of storms that are bad ones. */
    private static final float SEVERE = 0.25f;
    /** What {@link #regionAt} answers where the regions don't apply. */
    public static final int NOWHERE = Integer.MIN_VALUE;
    private static final Grid GRID = Grid.load();
    private static final Set<Level> ATLAS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static final Method SOLAR_TERM = findSolarTerm();

    /** Client only: how much of the world's rain and of a thunderstorm's dark the player's place gets, eased so borders fade. */
    public static volatile float localShare = 1f, localThunder = 1f;

    private RegionRain() {}

    /** Whether the world's current rain, if any, reaches this position. */
    public static boolean reaches(Level level, BlockPos pos) {
        int region = regionAt(level, pos);
        return region == NOWHERE || takesPart(level, region);
    }

    /** The weather at a position now. */
    public static Kind at(Level level, BlockPos pos) {
        if (!rains(level)) return Kind.CLEAR;
        int region = regionAt(level, pos);
        if (region == NOWHERE) return thunders(level) ? Kind.THUNDER : Kind.RAIN;
        return draw(level, region);
    }

    /** What a region gets of the world's wet spell in this window, whether or not there is one. */
    public static Kind draw(Level level, int region) {
        Odds odds = odds(region);
        float term = month(level);
        float left = roll(region, window(level, region));
        if ((left -= at(odds.rain, term)) < 0) {
            // "/weather thunder" makes a thunderstorm of any rain.
            return thunders(level) || roll(region ^ 0x7A5, window(level, region)) < at(odds.thunder, term) ? Kind.THUNDER : Kind.RAIN;
        }
        if ((left -= at(odds.dust, term)) < 0) return Kind.DUST;
        return left - at(odds.dry, term) < 0 ? Kind.DRY_THUNDER : Kind.CLEAR;
    }

    /**
     * Whether a region's storm is one of the bad ones, near black, whose dark brings monsters out by day as the game's
     * thunderstorms do. The others only look and sound the part: some places have a storm every summer day.
     */
    public static boolean severe(Level level, int region) {
        return thunders(level) || roll(region ^ 0x5E7E, window(level, region)) < SEVERE;
    }

    /** Whether a bad storm is over a position, see {@link #severe}. */
    public static boolean severeAt(Level level, BlockPos pos) {
        return at(level, pos).stormy() && severe(level, regionAt(level, pos));
    }

    /** How hard the weather comes down where it is of a kind, 0 to 1: from a drizzle under a pale sky to a downpour. */
    public static float strength(Level level, int region, Kind kind) {
        return switch (kind) {
            case CLEAR -> 0;
            case RAIN -> region == NOWHERE ? 1 : 0.35f + 0.65f * roll(~region, window(level, region));
            case DRY_THUNDER -> 0.6f;
            case THUNDER -> severe(level, region) ? 1 : 0.6f + 0.3f * roll(~region, window(level, region));
            case DUST -> 1;
        };
    }

    /** The ecoregion whose weather a position has; {@link #NOWHERE} where rain is left as the game has it. */
    public static int regionAt(Level level, BlockPos pos) {
        if (!level.dimension().equals(Level.OVERWORLD) || !isAtlas(level, pos)) return NOWHERE;
        return GRID.at(pos.getX(), pos.getZ());
    }

    /** How strong a dust storm blows here, 0 for none. The strength is drawn for each region and window. */
    public static float dust(Level level, BlockPos pos) {
        if (!rains(level)) return 0;
        int region = regionAt(level, pos);
        if (region == NOWHERE || draw(level, region) != Kind.DUST) return 0;
        float roll = roll(~region, window(level, region));
        return Math.max(FAINTEST, dustiness(level, region) * (severe(level, region) ? 0.85f + 0.15f * roll : 0.45f + 0.35f * roll));
    }

    /** How readily the ground of an ecoregion blows at this time of year, 0 to 1. */
    public static float dustiness(Level level, int region) { return at(odds(region).blows, month(level)); }

    /** A wet spell over the world, whether or not it reaches the player: isRaining answers for the player's region. */
    private static boolean rains(Level level) { return ((WorldWeather) level).elysium$rain() > 0.2f; }

    /** Only by command: the clock leaves thunder to the regions. */
    private static boolean thunders(Level level) {
        WorldWeather weather = (WorldWeather) level;
        return weather.elysium$thunder() * weather.elysium$rain() > 0.9f;
    }

    /** The world's own weather, before a client's is cut to the player's region. */
    public interface WorldWeather {
        float elysium$rain();
        float elysium$thunder();
    }

    /** Whether an ecoregion gets rain or snow during this window. */
    public static boolean takesPart(Level level, int region) { return draw(level, region).wet(); }

    private static Odds odds(int region) {
        Odds own = ODDS.get(region);
        return own != null ? own : ODDS.get(-1);
    }

    /** Regions draw at moments of their own, so that the weather doesn't turn everywhere at once. */
    private static long window(Level level, int region) {
        return Math.floorDiv(level.getGameTime() + (long) (WINDOW * roll(region, -1)), WINDOW);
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

    /** The time of year in months from the middle of January, -1 without seasons. */
    private static float month(Level level) {
        int term = solarTerm(level); // 0 = beginning of spring (early February), two per month; 24 = none
        return term < 0 || term > 23 ? -1 : (1.15f + term * 0.5f + 0.25f - 0.5f) % 12f;
    }

    /** Between the two nearest months; the year's mean without seasons. */
    private static float at(float[] months, float month) {
        if (month < 0) {
            float sum = 0;
            for (float one : months) sum += one;
            return sum / 12;
        }
        int m = (int) month;
        float t = month - m;
        return months[m % 12] * (1 - t) + months[(m + 1) % 12] * t;
    }

    /** An even spread over 0..1 from the region and window (SplitMix64's mixer). */
    private static float roll(int region, long window) {
        long z = window * 0x9E3779B97F4A7C15L + region * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return ((z ^ (z >>> 31)) >>> 40) * 0x1p-24f;
    }

    private static Map<Integer, Odds> load() {
        Map<Integer, Odds> out = new HashMap<>();
        try (InputStream in = RegionRain.class.getResourceAsStream("/elysium_atlas/region_weather.json")) {
            if (in == null) throw new IllegalStateException("region_weather.json is missing");
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                out.put(Integer.parseInt(e.getKey()), new Odds(months(o, "rain"), months(o, "thunder"), months(o, "dust"), months(o, "dry"), months(o, "blows")));
            }
        } catch (IOException e) {
            throw new IllegalStateException("region_weather.json", e);
        }
        return out;
    }

    private static float[] months(JsonObject region, String list) {
        float[] months = new float[12];
        JsonArray given = region.getAsJsonArray(list);
        for (int i = 0; given != null && i < 12; i++) months[i] = given.get(i).getAsFloat();
        return months;
    }
}
