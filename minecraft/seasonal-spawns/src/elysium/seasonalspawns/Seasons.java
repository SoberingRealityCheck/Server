package elysium.seasonalspawns;

import com.teamtea.eclipticseasons.api.EclipticSeasonsApi;
import com.teamtea.eclipticseasons.api.constant.solar.Season;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

/** The only file that knows which season mod the pack uses (Ecliptic Seasons). */
final class Seasons {

    /** Biomes with wet and dry seasons. The vanilla list is in this jar; datapacks add to it. */
    private static final TagKey<Biome> TROPICAL =
            TagKey.create(Registries.BIOME, Identifier.parse("elysium:tropical_biomes"));

    static boolean hasSeasons(ServerLevel level) {
        EclipticSeasonsApi api = EclipticSeasonsApi.getInstance();
        return api.isSeasonEnabled(level) && api.getSeason(level) != Season.NONE;
    }

    static boolean usesTropicalSeasons(Holder<Biome> biome) {
        return biome.is(TROPICAL);
    }

    /** Index into Rules.SEASONS, or into Rules.TROPICAL_SEASONS for tropical biomes. */
    static int phase(ServerLevel level, boolean tropical) {
        Season season = EclipticSeasonsApi.getInstance().getSeason(level);
        if (tropical) {
            // Dry through summer and autumn, wet through winter and spring, as before.
            return season == Season.SUMMER || season == Season.AUTUMN ? 0 : 1;
        }
        // SPRING, SUMMER, AUTUMN, WINTER. Same order as Rules.SEASONS.
        return season.ordinal();
    }
}
