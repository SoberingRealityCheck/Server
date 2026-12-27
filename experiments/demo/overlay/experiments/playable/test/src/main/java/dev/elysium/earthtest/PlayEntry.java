package dev.elysium.earthtest;

import net.fabricmc.api.ClientModInitializer;

/** Starts {@link PlayCamera} or {@link Tour} only when it is asked for. */
public final class PlayEntry implements ClientModInitializer {
    @Override public void onInitializeClient() {
        if (System.getProperty("earthtest.new") != null) new PlayCamera().onInitializeClient();
        if (System.getProperty("earthtest.tour") != null) new Tour().start();
    }
}
