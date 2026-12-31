package dev.elysium.mounts;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;

/** Asks one of Naturalist's deer which coat it has, without needing Naturalist to be there. */
final class Painted {
    private static Method coat;
    private static boolean gone;

    private Painted() {}

    static boolean isElk(Entity e) {
        if (gone || !BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals("naturalist:deer")) return false;
        try {
            if (coat == null) coat = e.getClass().getMethod("getVariantString");
            return String.valueOf(coat.invoke(e)).startsWith("elysium_fauna:elk/");
        } catch (ReflectiveOperationException x) {
            gone = true;
            System.err.println("[elysium_mounts] Naturalist's deer changed, painted elk stay as they are: " + x);
            return false;
        }
    }
}
