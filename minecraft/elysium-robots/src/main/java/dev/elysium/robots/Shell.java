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

/** A grenade, lobbed high: slow enough to see coming, it bursts where it lands. Cover and a raised shield both stop it, and it breaks no blocks. */
public class Shell extends ThrowableProjectile {
    static final double GRAVITY = 0.05;
    static final float HIT = 12;
    private static final double BURST = 3.2;

    public Shell(EntityType<? extends Shell> type, Level level) { super(type, level); }

    /** The throw that comes down on a spot after so many ticks, drag and all. */
    static Vec3 lob(Vec3 from, Vec3 to, int ticks) {
        double sum = 0, fall = 0, drop = 0, keep = 1;
        for (int i = 0; i < ticks; i++) {
            drop = (drop - GRAVITY) * 0.99;
            keep *= 0.99;
            sum += keep;
            fall += drop;
        }
        return to.subtract(from).subtract(0, fall, 0).scale(1 / sum);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { }
    @Override protected double getDefaultGravity() { return GRAVITY; }
    @Override protected boolean canHitEntity(Entity e) { return Machine.fair(e) && super.canHitEntity(e); }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0, 0.01, 0);
        else if (tickCount > 100) discard();
    }

    private boolean small;
    /** A lesser charge, for close about its own thrower. */
    void small() { small = true; }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!(level() instanceof ServerLevel level)) return;
        // from a step back, so that the wall it hit is not in its own way
        burst(level, this, getOwner(), hit.getLocation().subtract(getDeltaMovement().normalize().scale(0.3)), small ? HIT * 0.6f : HIT, small ? 1.9 : BURST);
        discard();
    }

    /** Everybody near with nothing solid between, less the further off. */
    static void burst(ServerLevel level, Entity what, Entity owner, Vec3 at, float hit, double wide) { burst(level, what, owner, at, hit, wide, null); }

    /** @param from where a shield has to face to stop it, if not to where it bursts: what comes from straight above has no side */
    static void burst(ServerLevel level, Entity what, Entity owner, Vec3 at, float hit, double wide, Vec3 from) {
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 2, 0.4, 0.4, 0.4, 0);
        level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 24, 0.4, 0.4, 0.4, 0.12);
        level.playSound(null, at.x, at.y, at.z, ElysiumRobots.BURST, what.getSoundSource(), 2.5f, 0.9f + level.getRandom().nextFloat() * 0.2f);
        DamageSource source = new DamageSource(ElysiumRobots.damage(level, "shell"), what, owner) {
            @Override public Vec3 getSourcePosition() { return from == null ? super.getSourcePosition() : from; }
        };
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(wide + 0.5), Machine::fair)) {
            Vec3 middle = e.getBoundingBox().getCenter();
            double far = Math.sqrt(e.getBoundingBox().distanceToSqr(at));
            if (far > wide || level.clip(new ClipContext(at, middle, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, what)).getType() != HitResult.Type.MISS) continue;
            float harm = (float) (hit * (1 - far / wide * 0.7));
            if (!e.hurtServer(level, source, harm)) continue;
            if (owner instanceof Machine by && by.getTarget() == e) by.landed(harm);
            Machine.fling(e, middle.subtract(at).normalize().scale(0.45).add(0, 0.2, 0));
        }
    }
}
