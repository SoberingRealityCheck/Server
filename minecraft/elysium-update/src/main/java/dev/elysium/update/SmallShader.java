package dev.elysium.update;

import java.nio.file.Files;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Illuminate needs compute shaders and custom images. A Mac with an Intel chip has neither, so Iris refuses it: no shader after a
 * start, and a crash in Iris's own error screen when it is picked inside a world. There Intelluminate is opened in its place.
 * The player's choice in iris.properties stays as it is.
 */
public final class SmallShader {
    private static final String BIG = "Illuminate.zip", SMALL = "Intelluminate.zip";

    public static String instead(String name) {
        if (!BIG.equals(name) || !Files.exists(FabricLoader.getInstance().getGameDir().resolve("shaderpacks").resolve(SMALL))) return name;
        try {
            // Iris's own test, the one that would refuse the pack.
            Class<?> flags = Class.forName("net.irisshaders.iris.features.FeatureFlags");
            for (String need : new String[] {"COMPUTE_SHADERS", "CUSTOM_IMAGES"}) {
                if ((boolean) flags.getMethod("isUsable").invoke(flags.getField(need).get(null))) continue;
                ElysiumUpdate.LOG.info("This computer can't run {} (no {}), so {} is used", BIG, need, SMALL);
                return SMALL;
            }
        } catch (ReflectiveOperationException | LinkageError e) { ElysiumUpdate.LOG.warn("Could not ask Iris what this computer can do", e); }
        return name;
    }

    private SmallShader() {}
}
