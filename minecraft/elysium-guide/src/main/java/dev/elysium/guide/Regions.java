package dev.elysium.guide;

import dev.elysium.atlas.Atlas;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Which ecoregion a column belongs to, from the atlas mod's region layer. Some Nether biomes have a chapter too. */
final class Regions {
    /** Chapter numbers for places that are not ecoregions; text/9001.yaml and up. */
    private static final int SPORE_FIELDS = 9001;

    /** The 1:1 Earth has no region layer yet. Its tiles are the Tetons, which are all this ecoregion. */
    private static final int SOUTH_CENTRAL_ROCKIES = 367;
    private static final boolean EARTH = FabricLoader.getInstance().isModLoaded("elysium_earth");

    static int at(Level level, double x, double z) {
        if (level.dimension() == Level.NETHER)
            return level.getBiome(BlockPos.containing(x, 40, z)).unwrapKey()
                    .map(k -> k.identifier().toString().equals("elysium_atlas:spore_field") ? SPORE_FIELDS : 0).orElse(0);
        if (level.dimension() != Level.OVERWORLD) return 0;
        if (!Atlas.active()) return EARTH && level.isInWorldBounds(new BlockPos(0, 5000, 0)) ? SOUTH_CENTRAL_ROCKIES : 0;
        var layer = Atlas.get().regions;
        if (layer == null) return 0;
        String unit = layer.name(layer.at(x, z));                 // "eco:689" or "eco:689:western_alps"
        return unit == null || !unit.startsWith("eco:") ? 0 : Integer.parseInt(unit.split(":")[1]);
    }

    private Regions() {}
}
