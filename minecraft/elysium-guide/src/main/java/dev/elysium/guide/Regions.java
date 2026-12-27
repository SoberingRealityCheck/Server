package dev.elysium.guide;

import dev.elysium.atlas.Atlas;
import dev.elysium.atlas.Ecoregions;
import dev.elysium.atlas.flora.Ground;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

/**
 * Which ecoregion a column belongs to, from the 1:1 world's generator or the atlas mod's region layer. Some Nether biomes
 * have a chapter too.
 */
public final class Regions {
    /** Chapter numbers for places that are not ecoregions; text/9001.yaml and up. */
    private static final int SPORE_FIELDS = 9001;

    public static int at(Level level, double x, double z) {
        Ground earth = Ground.of(level);
        if (earth != null) return earth.ecoregion((int) Math.floor(x), (int) Math.floor(z));
        if (level.dimension() == Level.NETHER)
            return level.getBiome(BlockPos.containing(x, 40, z)).unwrapKey()
                    .map(k -> k.identifier().toString().equals("elysium_atlas:spore_field") ? SPORE_FIELDS : 0).orElse(0);
        if (level.dimension() != Level.OVERWORLD) return 0;
        if (!Atlas.active()) return 0;
        var layer = Atlas.get().regions;
        if (layer == null) return 0;
        String unit = layer.name(layer.at(x, z));                 // "eco:689" or "eco:689:western_alps"
        return unit == null || !unit.startsWith("eco:") ? 0 : Integer.parseInt(unit.split(":")[1]);
    }

    /**
     * The place a player is told they have come to: "elysium:eco/367" for an ecoregion, a biome's own id in the Nether,
     * where the biomes are the countries. Empty where there is nothing to name, such as at sea.
     */
    static String place(Level level, BlockPos pos, int eco) {
        if (level.dimension() == Level.NETHER) return level.getBiome(pos).unwrapKey().map(k -> k.identifier().toString()).orElse("");
        return Ecoregions.name(eco) == null ? "" : "elysium:eco/" + eco;
    }

    /** What a {@link #place} is called. */
    public static String name(Identifier place) {
        if (place.getNamespace().equals("elysium") && place.getPath().startsWith("eco/"))
            return Ecoregions.name(Integer.parseInt(place.getPath().substring(4)));
        String key = place.toLanguageKey("biome");
        return Language.getInstance().has(key) ? Language.getInstance().getOrDefault(key) : null;
    }

    private Regions() {}
}
