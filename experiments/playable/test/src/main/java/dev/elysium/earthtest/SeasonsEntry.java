package dev.elysium.earthtest;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.ModInitializer;

/** Keeps the season checks, which are built on Ecliptic Seasons, from being loaded where nobody asked for them. */
public final class SeasonsEntry implements ModInitializer, ClientModInitializer {
    @Override public void onInitialize() {
        String only = System.getProperty("earthtest.seasons", "");
        if (!only.isEmpty() && !only.equals("none")) new SeasonsTest().onInitialize();
    }
    @Override public void onInitializeClient() {
        if (System.getProperty("earthtest.look") != null) new SeasonsCamera().onInitializeClient();
    }
}
