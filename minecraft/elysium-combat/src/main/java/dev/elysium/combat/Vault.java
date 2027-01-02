package dev.elysium.combat;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The pole vault: running with the spear lowered, looking at the ground or a wall just ahead, jump. */
public final class Vault {
    /** How far from the eye the point can be planted: the spear's own reach. */
    public static final double REACH = 4.5;
    /** Blocks a tick over the ground: a sprint is 0.28, a walk 0.22. */
    private static final double RUN = 0.24, SPRINT = 0.28;
    /** How high or low the ground at the point may lie, against the feet. */
    private static final double STEP = 1.6;
    /** Upward speed for each tick on the pole. With the coast after it, a sprint clears three blocks. */
    private static final double[] LIFT = {0.42, 0.44, 0.47, 0.5, 0.5};
    public static final int RIDE = LIFT.length;

    private Vault() {}

    /** Where the point would go in, or null when a vault isn't on. */
    public static Vec3 plant(Player p, Vec3 moved) {
        if (!Spears.charging(p) || !p.isSprinting() || !p.onGround() || p.isPassenger() || p.isInWater() || p.getAbilities().flying
                || moved.horizontalDistance() < RUN) return null;
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        if (look.horizontal().dot(moved.horizontal()) <= 0) return null;
        BlockHitResult hit = clip(p, eye, eye.add(look.scale(REACH)));
        if (hit.getType() == HitResult.Type.BLOCK && hit.getDirection().getAxis().isHorizontal()) {
            // looking at the wall to get over: the point goes in at its foot
            Vec3 foot = hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.1));
            hit = clip(p, foot, foot.subtract(0, REACH, 0));
        }
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP || Math.abs(hit.getLocation().y - p.getY()) > STEP) return null;
        return hit.getLocation();
    }

    private static BlockHitResult clip(Player p, Vec3 from, Vec3 to) {
        return p.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
    }

    /** Upward speed on this tick of the ride; a faster run carries higher, within reason. */
    public static double lift(int tick, double run) {
        return LIFT[tick] * Math.clamp(Math.sqrt(run / SPRINT), 0.9, 1.2);
    }
}
