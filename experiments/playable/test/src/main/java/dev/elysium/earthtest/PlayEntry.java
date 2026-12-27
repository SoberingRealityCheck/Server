package dev.elysium.earthtest;

import net.fabricmc.api.ClientModInitializer;

/** Starts {@link PlayCamera} only when it is asked for. */
public final class PlayEntry implements ClientModInitializer {
    @Override public void onInitializeClient() {
        if (Boolean.getBoolean("earthtest.nomap")) { new NoMapCamera().start(); return; }
        if (System.getProperty("earthtest.zoom") != null) { new ZoomCamera().start(); return; }
        if (System.getProperty("earthtest.new") != null) new PlayCamera().onInitializeClient();
    }
}
