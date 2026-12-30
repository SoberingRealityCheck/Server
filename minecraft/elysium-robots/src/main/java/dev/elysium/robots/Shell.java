package dev.elysium.robots;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The walker's round: slow enough to see coming, it bursts where it lands. Cover and a raised shield both stop it, and it breaks no blocks. */
public class Shell extends ThrowableProjectile {
    static final float SPEED = 1.15f;
    private static final double BURST = 3.2;

    public Shell(EntityType<? extends Shell> type, Level level) { super(type, level); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { }
    @Override protected double getDefaultGravity() { return 0.012; }
    @Override protected boolean canHitEntity(Entity e) { return Machine.fair(e) && super.canHitEntity(e); }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0, 0.01, 0);
        else if (tickCount > 100) discard();
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!(level() instanceof ServerLevel level)) return;
        // from a step back, so that the wall it hit is not in its own way
        Vec3 at = hit.getLocation().subtract(getDeltaMovement().normalize().scale(0.3));
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 2, 0.4, 0.4, 0.4, 0);
        level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 24, 0.4, 0.4, 0.4, 0.12);
        level.playSound(null, at.x, at.y, at.z, ElysiumRobots.BURST, getSoundSource(), 2.5f, 0.9f + random.nextFloat() * 0.2f);
        DamageSource source = new DamageSource(ElysiumRobots.damage(level, "shell"), this, getOwner());
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(BURST), Machine::fair)) {
            Vec3 middle = e.getBoundingBox().getCenter();
            double far = Math.sqrt(e.getBoundingBox().distanceToSqr(at));
            if (far > BURST || level.clip(new ClipContext(at, middle, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) continue;
            e.hurtServer(level, source, (float) (Walker.SHELL_HIT * (1 - far / BURST * 0.7)));
            Walker.fling(e, middle.subtract(at).normalize().scale(0.45).add(0, 0.2, 0));
        }
        discard();
    }
}
