package dev.elysium.pottery.client;

import java.util.function.BooleanSupplier;
import net.fabricmc.loader.api.FabricLoader;

/** Whether a shader pack is drawing its shadow map just now. Iris may not be there. */
final class Shadows {
    private static final BooleanSupplier DRAWING = FabricLoader.getInstance().isModLoaded("iris") ? iris() : () -> false;

    private Shadows() {}

    static boolean drawing() { return DRAWING.getAsBoolean(); }

    private static BooleanSupplier iris() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object it = api.getMethod("getInstance").invoke(null);
            var ask = api.getMethod("isRenderingShadowPass");
            return () -> { try { return (boolean) ask.invoke(it); } catch (ReflectiveOperationException e) { return false; } };
        } catch (ReflectiveOperationException e) { return () -> false; }
    }
}
