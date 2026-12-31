package dev.elysium.grass;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** config/elysium_grass.json. */
final class Settings {
    /** Multiplies how many tufts grow. 0 turns the mod off. */
    float density = 1.0F;
    /** Blocks from the camera at which the last tufts are gone. */
    int distance = 96;
    /** Fewer, wider tufts beyond a third of the distance. */
    boolean wideFar = true;
    /** Thin tufts out as one over the distance. Off: the older, slower fall. */
    boolean taper = true;
    /** Share of tufts kept where grass closes over the ground, each a little wider to make up for it. */
    float closed = 0.7F;
    /** Cut each tuft's picture to its outline, so less that is clear gets drawn. Off: whole squares, to compare. */
    boolean trim = true;
    /** Share of a tuft's height left out at the foot past the nearest ring where grass closes over the ground, since nearer grass hides it. */
    float raise = 0.25F;
    /** Grass parts around creatures and rises again behind them. */
    boolean part = true;
    /** Loose blades fly in strong wind, more of them where the grass is dry. */
    boolean loose = true;
    /** Solid blades a tuft in the nearest ring, in place of a see-through picture. 0: pictures everywhere. */
    int stems = 0;
    /** Draw short and tall grass plants as taller bunches of the same blades, where tufts grow. */
    boolean plants = true;
    /** Draw wildflowers as stalks or leaves outside the months they bloom in. The blocks stay. */
    boolean bloom = true;
    /** In the 1:1 world, draw tufts for the shadow map too. Illuminate drops them there, so this only helps other shaders. */
    boolean shadows = false;
    /** For testing: use this ecoregion's grass everywhere. Empty: each region has its own. */
    String region = "";

    /** False: plain blocks and plants, as without the mod. /grass switches it in game. */
    boolean on = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("elysium_grass.json");
    }

    boolean grows() {
        return on && density > 0F;
    }

    void save() {
        try {
            Files.writeString(path(), GSON.toJson(this));
        } catch (IOException e) {
            ElysiumGrass.LOG.warn("elysium_grass.json could not be saved", e);
        }
    }

    static Settings load() {
        Gson gson = GSON;
        Path path = path();
        Settings s = null;
        try {
            if (Files.exists(path)) {
                String text = Files.readString(path);
                s = gson.fromJson(text, Settings.class);
                // a file from before grass parted holds the old default of raise, which nobody chose
                if (s != null && s.raise == 0F && !text.contains("\"part\"")) {
                    s.raise = new Settings().raise;
                    Files.writeString(path, gson.toJson(s));
                }
            }
            if (s == null) {
                s = new Settings();
                Files.writeString(path, gson.toJson(s));
            }
        } catch (IOException | RuntimeException e) {
            ElysiumGrass.LOG.warn("elysium_grass.json could not be used, keeping defaults", e);
            s = new Settings();
        }
        if (s.region == null) s.region = "";
        s.density = Math.clamp(s.density, 0.0F, 4.0F);
        s.distance = Math.clamp(s.distance, 16, 256);
        s.closed = Math.clamp(s.closed, 0.3F, 1.0F);
        s.raise = Math.clamp(s.raise, 0F, 0.5F);
        s.stems = Math.clamp(s.stems, 0, 32);
        return s;
    }
}
