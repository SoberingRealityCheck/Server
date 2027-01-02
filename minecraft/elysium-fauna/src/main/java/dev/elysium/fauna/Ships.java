package dev.elysium.fauna;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/** Airships, mechs and the like: Sable moves their blocks about outside the world's own, so the world's heights know nothing of them. By name, since the mod also runs without Sable. */
final class Ships {
    private static Method query;
    private static Object sable;
    private static Constructor<?> box;
    private static boolean looked;

    /** Whether something is on, in or right under a ship. */
    static boolean aboard(ServerLevel level, Entity e) {
        try {
            if (!looked) {
                looked = true;
                if (FabricLoader.getInstance().isModLoaded("sable")) {
                    Class<?> bounds = Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3d");
                    box = bounds.getConstructor(net.minecraft.world.phys.AABB.class);
                    sable = Class.forName("dev.ryanhcode.sable.Sable").getField("HELPER").get(null);
                    query = sable.getClass().getMethod("getAllIntersecting", net.minecraft.world.level.Level.class, Class.forName("dev.ryanhcode.sable.companion.math.BoundingBox3dc"));
                }
            }
            return query != null && ((Iterable<?>) query.invoke(sable, level, box.newInstance(e.getBoundingBox().inflate(0.5)))).iterator().hasNext();
        } catch (ReflectiveOperationException | LinkageError gone) {
            ElysiumFauna.LOG.warn("Birds can't see Sable's ships", gone);
            query = null;
            return false;
        }
    }

    private Ships() {}
}
