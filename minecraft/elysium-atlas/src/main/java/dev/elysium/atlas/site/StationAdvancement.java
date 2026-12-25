package dev.elysium.atlas.site;

import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * Matcha's find_stronghold advancement (its reward lowers minimum hearts) asks to stand in a minecraft:stronghold,
 * which no longer generates where there are warp stations. Standing inside a station awards it instead; the
 * advancement and its reward stay Matcha's own.
 */
public final class StationAdvancement {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("matcha", "tutorial/find_stronghold");

    private StationAdvancement() {}

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        var stations = Sites.stations();
        if (stations.isEmpty()) return;
        var advancement = server.getAdvancements().get(ID);
        if (advancement == null) return;                       // no Matcha in this world
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.level().dimension() != Level.OVERWORLD || player.isSpectator()) continue;
            if (stations.stream().anyMatch(s -> inside(player, s)))
                for (String criterion : advancement.value().criteria().keySet())
                    player.getAdvancements().award(advancement, criterion);
        }
    }

    /** Within the tower's walls, from the undercroft up to the crown. */
    private static boolean inside(ServerPlayer p, Sites.Site s) {
        return Math.abs(p.getX() - s.centreX()) <= 30 && Math.abs(p.getZ() - s.centreZ()) <= 23
                && p.getY() >= s.baseY() - 24 && p.getY() <= s.baseY() + 230;
    }
}
