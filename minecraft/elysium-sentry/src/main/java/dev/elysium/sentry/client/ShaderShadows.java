package dev.elysium.sentry.client;

import java.lang.reflect.Method;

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

    static boolean drawing() {
        try {
            return shadowPass != null && (boolean) shadowPass.invoke(iris);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
