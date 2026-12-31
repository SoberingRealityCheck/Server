package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.far.Far;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/**
 * The player's choices for distant land, kept in {@code config/chunks3.properties} and changed in
 * Sodium's video settings (see {@link io.github.pirut.chunks3.fabric.SodiumPage}). They take effect while playing.
 */
public final class FarSettings {
    /** How the land a player zooms in on sharpens. */
    public enum Zoom {
        /** Not at all: the levels round the player alone. */
        OFF(0),
        /** Voxels look the size through the zoom that they do without it. */
        ON(0),
        /** A level finer than that. */
        SHARP(2);

        /** Half steps of two counted on top of the zoom (see {@link FarZoom#at}). */
        final int steps;
        Zoom(int steps) { this.steps = steps; }
    }

    /** The detail in percent: how far out each level reaches, against the start-up detail (see {@link Far#sharpness}). */
    public static final int LEAST = 50, USUAL = 100, MOST = 200, STEP = 25;

    private static volatile int detail = USUAL;
    private static volatile Zoom zoom = Zoom.ON;

    private FarSettings() {}

    public static int detail() { return detail; }
    public static Zoom zoom() { return zoom; }

    public static void detail(int percent) {
        detail = Math.clamp(percent, LEAST, MOST);
        Far.sharpness(detail / 100.0);
    }

    public static void zoom(Zoom choice) { zoom = choice; }

    private static Path file() { return Minecraft.getInstance().gameDirectory.toPath().resolve("config/chunks3.properties"); }

    public static void load() {
        Properties saved = new Properties();
        if (Files.exists(file())) {
            try (var in = Files.newBufferedReader(file())) { saved.load(in); }
            catch (IOException | IllegalArgumentException failure) { Cubic.LOGGER.warn("Could not read {}", file(), failure); }
        }
        try { detail(Integer.parseInt(saved.getProperty("far.detail", "" + USUAL).strip())); }
        catch (NumberFormatException wrong) { detail(USUAL); }
        try { zoom(Zoom.valueOf(saved.getProperty("far.zoom", Zoom.ON.name()).strip().toUpperCase(Locale.ROOT))); }
        catch (IllegalArgumentException wrong) { zoom(Zoom.ON); }
    }

    public static void save() {
        Properties saved = new Properties();
        saved.setProperty("far.detail", "" + detail);
        saved.setProperty("far.zoom", zoom.name().toLowerCase(Locale.ROOT));
        try {
            Files.createDirectories(file().getParent());
            try (var out = Files.newBufferedWriter(file())) { saved.store(out, "Distant land: far.detail in percent (" + LEAST + " to " + MOST + "), far.zoom off, on or sharp"); }
        } catch (IOException failure) { Cubic.LOGGER.warn("Could not write {}", file(), failure); }
    }
}
