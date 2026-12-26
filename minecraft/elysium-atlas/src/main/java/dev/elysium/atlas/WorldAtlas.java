package dev.elysium.atlas;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Which atlas map a world opens with. The default is config/elysium_atlas; more maps can sit beside it, one folder
 * each, in config/elysium_atlas_maps/. A world records its map's profile, and opens with that map if it is installed.
 */
public final class WorldAtlas {
    private WorldAtlas() {}

    private record Map(Path dir, String name, String hash) {}

    /**
     * Picks and loads the map for the world in this folder. Returns null if the world can open (a new world, or a map
     * with the same global settings: areas added or rebaked are joined to the explored land), else why it cannot.
     * -Delysium_atlas.allowProfileChange=true opens it anyway.
     */
    public static String use(Path worldRoot) {
        Atlas.use(null);
        Path stamp = worldRoot.resolve("elysium_atlas.properties");
        if (!Files.exists(stamp)) return null;
        Properties p = read(stamp);
        String profile = p.getProperty("profile"), was = p.getProperty("compat"), wasHash = p.getProperty("profile_hash");
        List<Map> maps = installed();
        Map pick = maps.stream().filter(m -> wasHash != null && wasHash.equals(m.hash())).findFirst()
                .or(() -> maps.stream().filter(m -> profile != null && profile.equals(m.name())).findFirst()).orElse(null);
        if (pick != null) Atlas.use(pick.dir());
        if (Boolean.getBoolean("elysium_atlas.allowProfileChange")) return null;
        Atlas a = Atlas.get();
        // Worlds stamped before "compat" was recorded are held to the whole profile hash, as they were.
        boolean fits = was != null ? was.equals(a.compat) : wasHash == null || a.profileHash == null || wasHash.equals(a.profileHash);
        if (fits) return null;
        String have = String.join(", ", maps.stream().map(Map::name).toList());
        String why = pick != null && pick.name().equals(profile)
                ? "This world was made with another version of the atlas map \"" + profile + "\": scale, sea level, heights or tuning.json differ."
                : "This world was made with the atlas map \"" + profile + "\", which is not installed. Installed: " + have + ".";
        return why + " Put that map's folder in config/elysium_atlas_maps/, or start a new world.";
    }

    private static List<Map> installed() {
        List<Path> dirs = new ArrayList<>();
        dirs.add(Atlas.defaultDir());
        Path extra = FabricLoader.getInstance().getConfigDir().resolve("elysium_atlas_maps");
        if (Files.isDirectory(extra))
            try (Stream<Path> s = Files.list(extra)) {
                s.sorted().forEach(dirs::add);
            } catch (IOException e) {
                Atlas.LOG.warn("Could not list {}", extra, e);
            }
        List<Map> maps = new ArrayList<>();
        for (Path d : dirs) {
            if (!Files.exists(d.resolve("atlas.json"))) continue;
            try (var r = Files.newBufferedReader(d.resolve("atlas.json"))) {
                JsonObject m = JsonParser.parseReader(r).getAsJsonObject();
                JsonObject pr = m.has("profile") ? m.getAsJsonObject("profile") : null;
                maps.add(new Map(d, pr != null ? pr.get("name").getAsString() : "none", pr != null ? pr.get("hash").getAsString() : null));
            } catch (IOException | RuntimeException e) {
                Atlas.LOG.warn("Skipping unreadable atlas map {}", d, e);
            }
        }
        return maps;
    }

    static Properties read(Path stamp) {
        Properties p = new Properties();
        try (var r = Files.newBufferedReader(stamp)) { p.load(r); } catch (IOException e) { throw new UncheckedIOException(e); }
        return p;
    }
}
