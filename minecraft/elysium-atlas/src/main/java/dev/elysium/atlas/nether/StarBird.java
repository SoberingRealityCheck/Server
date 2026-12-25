package dev.elysium.atlas.nether;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A moving star: a small glowing bird that wheels round a point under the false sky. No goals, no pathfinding,
 * no collision; its position is a few sines of the game time. Never saved, never hostile.
 */
public final class StarBird extends AmbientCreature {
    /** The flock's shared circle; this bird's own place in it. */
    private Vec3 home;
    private double radius = 14, phase, speed = 0.24, lag, lift;

    public StarBird(EntityType<? extends StarBird> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 4.0);
    }

    public void orbit(Vec3 home, double radius, double phase, double lag, double lift) {
        this.home = home;
        this.radius = radius;
        this.phase = phase;
        this.lag = lag;
        this.lift = lift;
        snapTo(at(level().getGameTime()), 0, 0);
    }

    private Vec3 at(long time) {
        double a = phase + time * speed / radius - lag;
        return home.add(radius * Math.cos(a), lift + 3 * Math.sin(2 * a + phase), radius * 0.65 * Math.sin(a));
    }

    @Override
    public void aiStep() {
        super.aiStep();
        setDeltaMovement(Vec3.ZERO);
        if (level().isClientSide()) {
            // a thread of light behind it
            if ((tickCount + getId()) % 3 == 0)
                level().addParticle(ParticleTypes.END_ROD, getX() + random.nextGaussian() * 0.15, getY() + 0.1, getZ() + random.nextGaussian() * 0.15, 0, -0.004, 0);
            return;
        }
        if (home == null) { discard(); return; }          // summoned without a flock
        Vec3 next = at(level().getGameTime()), step = next.subtract(position());
        float yaw = (float) Math.toDegrees(Math.atan2(-step.x, step.z));
        setPos(next);
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override protected void pushEntities() {}
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
}
