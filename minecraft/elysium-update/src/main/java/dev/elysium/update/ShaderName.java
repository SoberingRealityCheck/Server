package dev.elysium.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * The friends' pack now names its shader Illuminate.zip in every version. An instance updated from before that still asks for
 * Illuminate-0.7.51.zip, which is gone: Iris would turn shaders off and forget the player's shader settings.
 */
public final class ShaderName implements PreLaunchEntrypoint {
    private static final Pattern OLD = Pattern.compile("shaderPack=(Illuminate-[0-9.]+\\.zip)\\s*");

    @Override public void onPreLaunch() {
        if (FabricLoader.getInstance().getEnvironmentType() != net.fabricmc.api.EnvType.CLIENT) return;
        Path game = FabricLoader.getInstance().getGameDir(), packs = game.resolve("shaderpacks"), iris = game.resolve("config/iris.properties");
        if (!Files.exists(packs.resolve("Illuminate.zip")) || !Files.exists(iris)) return;
        try {
            List<String> lines = Files.readAllLines(iris);
            for (int i = 0; i < lines.size(); i++) {
                Matcher m = OLD.matcher(lines.get(i));
                if (!m.matches() || Files.exists(packs.resolve(m.group(1)))) continue;
                lines.set(i, "shaderPack=Illuminate.zip");
                Path mine = packs.resolve(m.group(1) + ".txt");
                if (Files.exists(mine)) Files.copy(mine, packs.resolve("Illuminate.zip.txt"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Files.write(iris, lines);
            }
        } catch (IOException e) { ElysiumUpdate.LOG.warn("Could not carry the shader settings over", e); }
    }
}
