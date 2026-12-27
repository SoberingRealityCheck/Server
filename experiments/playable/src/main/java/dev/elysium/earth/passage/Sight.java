package dev.elysium.earth.passage;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;

/** What the game keeps to know who sees an entity; it looks again only when somebody moves. */
public interface Sight {
    void elysium$look(List<ServerPlayer> players);

    interface Map { Int2ObjectMap<?> elysium$tracked(); }
}
