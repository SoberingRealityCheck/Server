package dev.elysium.earth;

import dev.elysium.earth.compat.LoadedBlockEntities;
import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3test.cubic.TetonDoor;
import net.fabricmc.api.ModInitializer;
import net.minecraft.world.level.Level;

/**
 * Makes the overworld itself cubic, so beds, compasses, portals, seasons and every mod that asks for
 * the overworld find the Earth there. {@code data/minecraft/dimension/overworld.json} gives it the
 * 16-block carrier Chunks3 needs.
 */
public final class EarthMod implements ModInitializer {
    @Override public void onInitialize() {
        Cubic.register(Level.OVERWORLD, (level, folder) -> TetonDoor.open(level));
        LoadedBlockEntities.register();
    }
}
