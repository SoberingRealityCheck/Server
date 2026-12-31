package dev.elysium.cloaks.client;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

/**
 * Airships, walking machines and anything else built on Sable, whose blocks move through the world as one body. Asked by
 * reflection, so that the pack loads without Sable; without it nobody is ever aboard.
 */
final class Ships {
    private static final String AT = "dev.ryanhcode.sable.companion.";
    private static final Object SABLE;
    private static final MethodHandle CARRIER, SEAT, WITHIN, POSE, TO_WORLD, TO_SHIP, TURN;
    static {
        Object sable = null;
        MethodHandle[] m = new MethodHandle[7];
        try {
            Class<?> all = Class.forName(AT + "SableCompanion"), ship = Class.forName(AT + "SubLevelAccess"), pose = Class.forName(AT + "math.Pose3dc");
            MethodHandles.Lookup look = MethodHandles.publicLookup();
            sable = all.getField("INSTANCE").get(null);
            m[0] = look.unreflect(all.getMethod("getTrackingOrVehicleSubLevel", Entity.class));
            m[1] = look.unreflect(all.getMethod("getContaining", Entity.class));
            m[2] = look.unreflect(ship.getMethod("logicalPose"));
            m[3] = look.unreflect(pose.getMethod("transformPosition", Vec3.class));
            m[4] = look.unreflect(pose.getMethod("transformPositionInverse", Vec3.class));
            m[5] = look.unreflect(pose.getMethod("orientation"));
            m[6] = look.unreflect(all.getMethod("getVehicleSubLevel", Entity.class));
        } catch (ClassNotFoundException e) {
            // no ships in this pack
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);   // Sable changed: say so
        }
        SABLE = sable;
        CARRIER = m[0]; WITHIN = m[1]; POSE = m[2]; TO_WORLD = m[3]; TO_SHIP = m[4]; TURN = m[5]; SEAT = m[6];
    }

    private Ships() {}

    /** What carries someone standing on a deck or sitting in a ship's seat, or null. */
    static Object carrying(Entity who) {
        return SABLE == null ? null : call(CARRIER, SABLE, who);
    }

    /** The ship in whose seat someone sits: they are drawn turned and tilted with it. */
    static Object seating(Entity who) {
        return SABLE == null ? null : call(SEAT, SABLE, who);
    }

    /** The ship among whose own blocks someone is kept, far from where they are seen, or null. */
    static Object holding(Entity who) {
        return SABLE == null ? null : call(WITHIN, SABLE, who);
    }

    /** From a place among the ship's own blocks to where that is in the world now. */
    static Vec3 toWorld(Object ship, Vec3 at) { return (Vec3) call(TO_WORLD, call(POSE, ship), at); }

    static Vec3 toShip(Object ship, Vec3 at) { return (Vec3) call(TO_SHIP, call(POSE, ship), at); }

    static Quaterniondc turn(Object ship) { return (Quaterniondc) call(TURN, call(POSE, ship)); }

    private static Object call(MethodHandle m, Object... args) {
        try {
            return m.invokeWithArguments(args);
        } catch (Throwable e) {
            throw new IllegalStateException("Sable's ships could not be read", e);
        }
    }
}
