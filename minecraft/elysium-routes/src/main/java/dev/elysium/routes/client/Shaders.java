package dev.elysium.routes.client;

import java.lang.reflect.Method;

/** Whether a shader pack draws the world. */
final class Shaders {
    private static Object iris;
    private static Method inUse;

    static {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            iris = api.getMethod("getInstance").invoke(null);
            inUse = api.getMethod("isShaderPackInUse");
        } catch (ReflectiveOperationException none) {
            inUse = null;
        }
    }

    static boolean on() {
        try { return inUse != null && (boolean) inUse.invoke(iris); } catch (ReflectiveOperationException e) { return false; }
    }
}
