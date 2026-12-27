package dev.elysium.camp;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * A new player starts with empty hands and finds what their Atlas and Field Guide are made of in a surveyor's camp
 * beside the spawn point. {@link Camps} puts one up wherever the world's spawn is; {@link Camp} decides what it looks like.
 */
public final class ElysiumCamp implements ModInitializer {
    static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_camp", path); }

    @Override public void onInitialize() {
        SleepingBag.register();
        ServerTickEvents.END_SERVER_TICK.register(Camps::tick);
        // Whoever joins last still has to find theirs: only someone in creative mode takes the barrel away.
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) ->
                !(level instanceof ServerLevel server) || server.dimension() != Level.OVERWORLD || player.isCreative()
                        || !Record.of(server.getServer()).holds(pos));
    }
}
