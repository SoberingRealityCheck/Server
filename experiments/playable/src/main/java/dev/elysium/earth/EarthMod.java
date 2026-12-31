package dev.elysium.earth;

import dev.elysium.earth.compat.LoadedBlockEntities;
import dev.elysium.earth.compat.OldLogs;
import dev.elysium.earth.gen.EarthGenerator;
import dev.elysium.earth.passage.Keeping;
import dev.elysium.earth.passage.PassagePayloads;
import io.github.pirut.chunks3.Cubic;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

/**
 * Makes the overworld itself cubic, so beds, compasses, portals, seasons and every mod that asks for
 * the overworld find the Earth there. {@code resourcepacks/earth} gives it the 16-block carrier Chunks3 needs. It is
 * a pack of its own so that it comes after other mods' data: Terralith has an overworld too, and won, which gave the
 * carrier chunks a whole second world of terrain, animals and beehives in the rock below the Earth.
 */
public final class EarthMod implements ModInitializer {
    @Override public void onInitialize() {
        ResourceLoader.registerBuiltinPack(Identifier.fromNamespaceAndPath("elysium_earth", "earth"),
                FabricLoader.getInstance().getModContainer("elysium_earth").orElseThrow(), PackActivationType.ALWAYS_ENABLED);
        Cubic.register(Level.OVERWORLD, EarthGenerator::create);
        LoadedBlockEntities.register();
        PassagePayloads.register();
        Keeping.register();
        EarthCommands.register();
        if (FabricLoader.getInstance().isModLoaded("elysium_timber")) OldLogs.register();
    }
}
