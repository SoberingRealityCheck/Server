package dev.elysium.pottery.client;

import java.lang.reflect.Method;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Where something aboard a ship really is. Sable keeps a ship's blocks in a far corner of the world; without Sable nothing moves. */
final class Ship {
    private static Object helper;
    private static Method out;
    static {
        try {
            Class<?> sable = Class.forName("dev.ryanhcode.sable.Sable");
            helper = sable.getField("HELPER").get(null);
            out = helper.getClass().getMethod("projectOutOfSubLevel", Level.class, Vec3.class);
        } catch (ReflectiveOperationException | LinkageError e) { out = null; }
    }
    private Ship() {}

    static Vec3 out(Level level, Vec3 at) {
        if (out == null) return at;
        try { return (Vec3) out.invoke(helper, level, at); } catch (ReflectiveOperationException e) { out = null; return at; }
    }
    /** The other way, for a place near {@code by}, which is aboard. */
    static Vec3 in(Level level, Vec3 by, Vec3 at) {
        if (out == null) return at;
        Vec3 o = out(level, by), d = at.subtract(o);
        return by.add(d.dot(out(level, by.add(1, 0, 0)).subtract(o)), d.dot(out(level, by.add(0, 1, 0)).subtract(o)), d.dot(out(level, by.add(0, 0, 1)).subtract(o)));
    }
}
