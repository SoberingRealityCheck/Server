package dev.elysium.robots;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Goes up, tips over and comes down after somebody. It turns no quicker than it must, so a late step aside loses it, and a blow or an arrow sets it off early. */
public class Missile extends ThrowableProjectile {
    static final float HIT = 9;
    private static final double BURST = 2.6, SPEED = 0.95, TURN = 0.105;
    private static final int CLIMB = 13, FUEL = 90;
    private LivingEntity after;
    private double weave;
    private boolean over;
    private int tipped = -99;

    public Missile(EntityType<? extends Missile> type, Level level) { super(type, level); }

    void send(Vec3 from, Vec3 way, LivingEntity after, double weave) {
        setPos(from);
        setDeltaMovement(way);
        this.after = after;
        this.weave = weave;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { }
    @Override protected double getDefaultGravity() { return 0; }
    @Override protected boolean canHitEntity(Entity e) { return Machine.fair(e) && super.canHitEntity(e); }
    @Override public boolean isPickable() { return true; }
    @Override public float getPickRadius() { return 0.35f; }

    @Override
    public void tick() {
        Vec3 going = getDeltaMovement();
        super.tick();
        if (level().isClientSide()) {
            Vec3 tail = position().add(0, 0.15, 0).subtract(going.normalize().scale(0.5));
            level().addParticle(ParticleTypes.FLAME, tail.x, tail.y, tail.z, 0, 0, 0);
            level().addParticle(ParticleTypes.LARGE_SMOKE, tail.x, tail.y, tail.z, 0, 0.01, 0);
            return;
        }
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        if (tickCount > FUEL + 60) { burst(level, position(), true); return; }
        if (tickCount < CLIMB || after == null || !after.isAlive()) { setDeltaMovement(going); return; }
        if (tickCount > FUEL) { setDeltaMovement(going.scale(0.98).add(0, -0.05, 0)); return; }
        double w = Math.sin(tickCount * 0.35 + weave * 5) * 0.12;
        // over whatever they are behind, and down on them once it is near enough above
        Vec3 aim = after.getBoundingBox().getCenter().subtract(position());
        double flat = aim.horizontalDistance();
        if (flat > 4.5 && !over) aim = aim.add(0, 7, 0); else if (!over) { over = true; tipped = tickCount; }
        Vec3 way = going.normalize(), to = aim.normalize().add(new Vec3(-way.z, 0, way.x).scale(w)).normalize();
        double off = Math.acos(Math.clamp(way.dot(to), -1, 1));
        if (off > 1e-3) {
            // round towards them, so far and no further
            double k = Math.min(1, (over && tickCount < tipped + 12 ? TURN * 3 : TURN) / off);
            Vec3 next = way.scale(1 - k).add(to.scale(k));
            way = next.lengthSqr() < 1e-4 ? way.add(0.2, 0, 0.1).normalize() : next.normalize();
        }
        setDeltaMovement(way.scale(Math.min(SPEED, going.length() + 0.03)));
        needsSync = true;
        if (tickCount % 6 == 0 && distanceTo(after) < 12) playSound(ElysiumRobots.LOCK, 1, 1.7f);       // quicker beeps would only be noise: one, as it closes
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.getEntity() instanceof Machine || isRemoved()) return false;
        burst(level, position(), false);
        return true;
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (level() instanceof ServerLevel level && !isRemoved()) burst(level, hit.getLocation().subtract(getDeltaMovement().normalize().scale(0.3)), true);
    }

    private void burst(ServerLevel level, Vec3 at, boolean armed) {
        discard();
        Shell.burst(level, this, getOwner(), at, armed ? HIT : HIT * 0.35f, BURST);
    }
}
