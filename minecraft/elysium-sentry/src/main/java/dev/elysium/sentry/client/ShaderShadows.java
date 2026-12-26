package dev.elysium.sentry.client;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

/** Whether an Iris shader pack is on, and whether it is drawing its shadow map right now. Looked up by name, so Iris stays optional. */
final class ShaderShadows {
    private static Object iris;
    private static Method shadowPass, packInUse;

    static {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            iris = api.getMethod("getInstance").invoke(null);
            shadowPass = api.getMethod("isRenderingShadowPass");
            packInUse = api.getMethod("isShaderPackInUse");
        } catch (ReflectiveOperationException e) {
            shadowPass = null;                                      // no Iris, so no shadow pass
        }
    }

    static boolean shading() {
        try {
            return packInUse != null && (boolean) packInUse.invoke(iris);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** Present in shader packs whose eyes program turns a marked volume into a spotlight. */
    private static final String MARKER = "shaders/lib/illuminate/spotlight.txt";
    private static String asked;
    private static boolean knows;

    /** Whether the shader in use knows the drones' spotlight volumes. Anything else would draw them as boxes. */
    static boolean spotlights() {
        try {
            if (shadowPass == null || !(boolean) iris.getClass().getMethod("isShaderPackInUse").invoke(iris)) return false;
            String name = String.valueOf(Class.forName("net.irisshaders.iris.Iris").getMethod("getCurrentPackName").invoke(null));
            if (!name.equals(asked)) {                              // looked up once per pack
                asked = name;
                knows = marked(FabricLoader.getInstance().getGameDir().resolve("shaderpacks").resolve(name));
            }
            return knows;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static boolean marked(Path pack) {
        if (Files.isDirectory(pack)) return Files.exists(pack.resolve(MARKER));
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            return zip.getEntry(MARKER) != null;
        } catch (IOException e) {
            return false;
        }
    }

    static boolean drawing() {
        try {
            return shadowPass != null && (boolean) shadowPass.invoke(iris);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
