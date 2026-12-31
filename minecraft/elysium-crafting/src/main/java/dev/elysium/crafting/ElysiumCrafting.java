package dev.elysium.crafting;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ElysiumCrafting implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("elysium_crafting");

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_crafting", path); }

    @Override public void onInitialize() {
        for (Station station : Station.values()) station.register();
        Engineering.load();
    }
}
