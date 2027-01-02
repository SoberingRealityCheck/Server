package dev.elysium.mounts;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.lang.reflect.Method;

/**
 * Ships and walkers (Create Aeronautics, by way of Sable) keep their blocks in a far corner of the world and only show them where they are.
 * This finds what an animal stands on there, and reads blocks as it sees them. Sable is asked by name, so the mod is built, and runs, without it.
 */
public final class Deck {
    private static final Method ON, SET, PLOT, POSE, INTO;

    static {
        Method on = null, set = null, plot = null, pose = null, into = null;
        try {
            Class<?> moves = Class.forName("dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension"),
                    sticks = Class.forName("dev.ryanhcode.sable.mixinterface.entity.entities_stick_sublevels.EntityStickExtension"), ship = Class.forName("dev.ryanhcode.sable.sublevel.SubLevel");
            on = moves.getMethod("sable$getTrackingSubLevel");
            set = moves.getMethod("sable$setTrackingSubLevel", ship);
            for (Method m : sticks.getMethods()) if (m.getName().equals("sable$setPlotPosition")) plot = m;
            into = Class.forName("dev.ryanhcode.sable.companion.math.Pose3dc").getMethod("transformPositionInverse", Vector3d.class);
            for (Method m : ship.getMethods()) if (m.getName().equals("logicalPose") && into.getDeclaringClass().isAssignableFrom(m.getReturnType())) pose = m;
        } catch (ReflectiveOperationException | LinkageError none) { on = null; }
        boolean all = on != null && plot != null && pose != null;
        ON = all ? on : null;
        SET = set;
        PLOT = plot;
        POSE = pose;
        INTO = into;
    }

    /** Where the ship's own blocks are for a place in the world: a corner, and a step along each axis. */
    private final Vector3d corner, x, y, z;

    private Deck(Object ship) throws ReflectiveOperationException {
        Object pose = POSE.invoke(ship);
        corner = (Vector3d) INTO.invoke(pose, new Vector3d());
        x = ((Vector3d) INTO.invoke(pose, new Vector3d(1, 0, 0))).sub(corner);
        y = ((Vector3d) INTO.invoke(pose, new Vector3d(0, 1, 0))).sub(corner);
        z = ((Vector3d) INTO.invoke(pose, new Vector3d(0, 0, 1))).sub(corner);
    }

    /** The ship it stands on, or null. */
    public static Object on(Entity e) {
        if (ON == null) return null;
        try { return ON.invoke(e); } catch (ReflectiveOperationException broken) { return null; }
    }

    /** What to read the blocks of its ship by, or null on land. */
    public static Deck under(Entity e) {
        Object ship = on(e);
        try { return ship == null ? null : new Deck(ship); } catch (ReflectiveOperationException broken) { return null; }
    }

    /** The world's own block there, or else the ship's. */
    public static BlockState see(Level level, Deck deck, double px, double py, double pz, BlockPos.MutableBlockPos at) {
        BlockState here = level.getBlockState(at.set(Mth.floor(px), Mth.floor(py), Mth.floor(pz)));
        if (deck == null || !here.isAir()) return here;
        return level.getBlockState(at.set(Mth.floor(deck.corner.x + deck.x.x * px + deck.y.x * py + deck.z.x * pz),
                Mth.floor(deck.corner.y + deck.x.y * px + deck.y.y * py + deck.z.y * pz), Mth.floor(deck.corner.z + deck.x.z * px + deck.y.z * py + deck.z.z * pz)));
    }

    /**
     * Sable puts what stands on a ship back at the end of every tick to where the server last had it, and an animal under a rider, which the
     * rider's game moves, could not take a step. So that place is forgotten before its tick, and the ship it stands on is remembered over it.
     */
    public static Object free(Entity mount) {
        Object ship = on(mount);
        if (ship != null) try { PLOT.invoke(mount, (Object) null); } catch (ReflectiveOperationException broken) { return null; }
        return ship;
    }

    /** It is about to be somewhere else, and the ship it stands on is not to take it back. */
    public static void leave(Entity e) { if (free(e) != null) keep(e, null); }

    public static void keep(Entity mount, Object ship) {
        try { SET.invoke(mount, ship); } catch (ReflectiveOperationException broken) { /* it finds the deck again by itself when it next touches it */ }
    }
}
