package dev.elysium.earth.client;

import dev.elysium.earth.mixin.client.LoadingAccess;
import dev.elysium.earth.passage.PassagePayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;

/** The traveller's side of being kept: the game's own loading screen goes up at once, and stays until the land at the far side is drawn. */
public final class PassageClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(PassagePayloads.Held.TYPE, (payload, context) -> held(context.client(), payload.scene()));
        ClientPlayNetworking.registerGlobalReceiver(PassagePayloads.Freed.TYPE, (payload, context) -> freed(context.client(), payload.there()));
    }

    private static LevelLoadingScreen.Reason reason(PassagePayloads.Scene scene) {
        return switch (scene) {
            case NETHER -> LevelLoadingScreen.Reason.NETHER_PORTAL;
            case END -> LevelLoadingScreen.Reason.END_PORTAL;
            case OTHER -> LevelLoadingScreen.Reason.OTHER;
        };
    }

    private static void held(Minecraft game, PassagePayloads.Scene scene) {
        if (game.player == null) return;
        LoadingAccess loading = (LoadingAccess) game.player.connection;
        // The game leaves a player alone who has not loaded yet: no falling, no portal sway, no steps to report.
        loading.elysium$setLoaded(false);
        loading.elysium$setTracker(null);
        if (game.player.hasContainerOpen()) game.player.closeContainer();
        game.gui.setScreen(new KeptScreen(reason(scene)));
    }

    private static void freed(Minecraft game, boolean there) {
        if (game.player == null) return;
        LoadingAccess loading = (LoadingAccess) game.player.connection;
        if (there) {
            // As if come from another world: the game waits for the land here, takes the screen down and tells the server.
            loading.elysium$setLoaded(false);
            loading.elysium$startWaiting(game.player, game.level, LevelLoadingScreen.Reason.OTHER);
            LevelLoadTracker tracker = loading.elysium$tracker();
            if (tracker != null) tracker.loadingPacketsReceived();
        } else {
            loading.elysium$setLoaded(true);
            if (game.gui.screen() instanceof KeptScreen) game.gui.setScreen(null);
        }
    }
}
