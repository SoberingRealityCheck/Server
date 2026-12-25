package dev.elysium.guide;

import dev.elysium.atlas.Atlas;
import net.minecraft.world.level.Level;

/** Which ecoregion a column belongs to, from the atlas mod's region layer. */
final class Regions {
    static int at(Level level, double x, double z) {
        if (level.dimension() != Level.OVERWORLD || !Atlas.active()) return 0;
        var layer = Atlas.get().regions;
        if (layer == null) return 0;
        String unit = layer.name(layer.at(x, z));                 // "eco:689" or "eco:689:western_alps"
        return unit == null || !unit.startsWith("eco:") ? 0 : Integer.parseInt(unit.split(":")[1]);
    }

    private Regions() {}
}
