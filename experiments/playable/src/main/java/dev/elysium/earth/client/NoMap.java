package dev.elysium.earth.client;

import dev.elysium.earth.gen.EarthGenerator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.network.chat.Component;

/** Players on a server get their land from it. A world of one's own needs the map itself, and not every copy of the pack has it. */
public final class NoMap {
    private NoMap() {}

    /** Whether a world has to stay shut for want of a map. Then a message says so, and its button leads back. */
    public static boolean tell(Minecraft game, Runnable back) {
        if (EarthGenerator.mapped()) return false;
        game.gui.setScreen(new AlertScreen(back, Component.literal("This copy of the pack can't open worlds of its own"),
                Component.literal("Single-player worlds are made from a map of the Earth, and this copy has no key to it (config/earth_tiles.json). "
                        + "Servers work without one: choose Multiplayer instead. None of your worlds were changed.")));
        return true;
    }
}
