package elysium.seasonalspawns;

import com.teamtea.eclipticseasons.api.EclipticSeasonsApi;
import com.teamtea.eclipticseasons.api.constant.solar.Season;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** The only file that knows which season mod the pack uses (Ecliptic Seasons). */
final class Seasons {

    /** Biomes with wet and dry seasons. The vanilla list is in this jar; datapacks add to it. */
    private static final TagKey<Biome> TROPICAL =
            TagKey.create(Registries.BIOME, Identifier.parse("elysium:tropical_biomes"));

    static boolean hasSeasons(ServerLevel level) {
        EclipticSeasonsApi api = EclipticSeasonsApi.getInstance();
        return api.isSeasonEnabled(level) && api.getSeason(level) != Season.NONE;
    }

    /** A region's year: the mean of its coldest month, and which of spring, summer, autumn and winter are wet. */
    private record Climate(double coldest, boolean[] wet) {}

    /** By ecoregion, from dev/climate.py. */
    private static final Map<Integer, Climate> CLIMATES = new HashMap<>();
    /** Below this a region has a winter that sends its snakes underground, desert or not; from the other on it never has one. */
    private static final double WINTRY = 13, NEVER_COLD = 18;
    private static final boolean[] RAINY_SUMMER = {false, true, true, false};

    static {
        try (var in = new BufferedReader(new InputStreamReader(Seasons.class.getResourceAsStream("/elysium_seasonal_spawns/climate.txt"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] part = line.split(" ");
                boolean[] wet = new boolean[4];
                for (int i = 0; i < 4; i++) {
                    wet[i] = part[2].charAt(i) == '1';
                }
                CLIMATES.put(Integer.parseInt(part[0]), new Climate(Double.parseDouble(part[1]), wet));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("climate.txt", e);
        }
    }

    /** The ecoregion a biome was made for, "elysium:eco/429/...", or 0. Rivers and borrowed biomes have none. */
    static int region(Holder<Biome> biome) {
        String path = biome.unwrapKey().map(k -> k.identifier().toString()).orElse("");
        return path.startsWith("elysium:eco/") ? Integer.parseInt(path.split("/")[1]) : 0;
    }

    /** Whether a place has wet and dry seasons instead of four. Its region's climate decides, and the biome where that is mild. */
    static boolean usesTropicalSeasons(Holder<Biome> biome, int region) {
        Climate climate = CLIMATES.get(region);
        if (climate != null && climate.coldest < WINTRY) {
            return false;
        }
        return climate != null && climate.coldest >= NEVER_COLD || biome.is(TROPICAL);
    }

    static boolean usesTropicalSeasons(Holder<Biome> biome) {
        return usesTropicalSeasons(biome, region(biome));
    }

    /** Index into Rules.SEASONS, or into Rules.TROPICAL_SEASONS (dry, wet) for tropical biomes. */
    static int phase(ServerLevel level, boolean tropical, int region) {
        int season = EclipticSeasonsApi.getInstance().getSeason(level).ordinal(); // spring, summer, autumn, winter, as in Rules.SEASONS
        if (!tropical) {
            return season;
        }
        Climate climate = CLIMATES.get(region);
        return (climate == null ? RAINY_SUMMER : climate.wet)[season] ? 1 : 0;
    }
}
