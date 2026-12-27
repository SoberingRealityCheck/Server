package dev.elysium.atlas.bonfire;

import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;

/**
 * Whether a block is part of a moving ship (Create Aeronautics, built on Sable). Asked by reflection, so that the pack
 * loads without the airship mod; without it nothing is ever aboard.
 */
final class Ships {
    private static final Object HELPER;
    private static final Method CONTAINING;
    static {
        Object helper = null;
        Method containing = null;
        try {
            helper = Class.forName("dev.ryanhcode.sable.Sable").getField("HELPER").get(null);
            containing = helper.getClass().getMethod("getContaining", Level.class, Vec3i.class);
        } catch (ClassNotFoundException e) {
            // no airships in this pack
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);   // Sable changed: say so rather than let fires fly
        }
        HELPER = helper;
        CONTAINING = containing;
    }

    private Ships() {}

    static boolean aboard(Level level, BlockPos pos) {
        if (CONTAINING == null) return false;
        try {
            return CONTAINING.invoke(HELPER, level, pos) != null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
