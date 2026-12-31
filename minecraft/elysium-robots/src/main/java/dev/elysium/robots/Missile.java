package dev.elysium.robots;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Climbs, flies over to somebody under a thick white trail, whistling quicker the nearer it is, then picks the spot they
 * stand on, rings it, and comes down there and nowhere else. Out of the ring is out of danger. A shield held towards
 * whoever sent it stops the blast; a blow or an arrow sets it off early, and then it does next to nothing.
 */
public class Missile extends ThrowableProjectile {
    static final float HIT = 8;
    /** Blocks a tick, and how sharply it turns: slow enough to follow with the eye. */
    private static final double BURST = 2.4, SPEED = 0.55, TURN = 0.07;
    /** How far over them it flies, and how near above them it picks its spot. */
    private static final double OVER = 11, NEAR = 5;
    private static final int CLIMB = 13, FUEL = 220;
    private LivingEntity after;
    /** The spot it has picked. */
    private Vec3 spot;
    private int whistle;

    public Missile(EntityType<? extends Missile> type, Level level) { super(type, level); }

    void send(Vec3 from, Vec3 way, LivingEntity after) {
        setPos(from);
        setDeltaMovement(way);
        this.after = after;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { }
    @Override protected double getDefaultGravity() { return 0; }
    @Override protected boolean canHitEntity(Entity e) { return Machine.fair(e) && super.canHitEntity(e); }
    @Override public boolean isPickable() { return true; }
    @Override public float getPickRadius() { return 0.6f; }

    @Override
    public void tick() {
        Vec3 going = getDeltaMovement();
        super.tick();
        if (level().isClientSide()) {
            Vec3 tail = position().add(0, 0.2, 0).subtract(going.normalize().scale(0.9));
            for (int i = 0; i < 5; i++) {
                Vec3 p = tail.subtract(going.scale(i / 5.0));
                level().addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, p.x + random.nextGaussian() * 0.07, p.y + random.nextGaussian() * 0.07, p.z + random.nextGaussian() * 0.07, 0, 0.002, 0);
            }
            level().addAlwaysVisibleParticle(ParticleTypes.FLAME, true, tail.x, tail.y, tail.z, -going.x * 0.1, -going.y * 0.1, -going.z * 0.1);
            return;
        }
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        if (tickCount > FUEL + 80) { burst(level, position(), true); return; }
        if (spot == null) sing();
        if (tickCount < CLIMB || spot == null && (after == null || !after.isAlive())) { setDeltaMovement(going); return; }
        if (tickCount > FUEL) { setDeltaMovement(going.scale(0.98).add(0, -0.05, 0)); return; }
        Vec3 way = going.normalize(), aim;
        if (spot == null) {
            aim = after.position().add(0, OVER, 0).subtract(position());
            if (aim.horizontalDistance() < NEAR && (aim.y < 3 || tickCount > FUEL / 2)) pick(level);
        }
        aim = spot != null ? spot.subtract(position()) : after.position().add(0, OVER, 0).subtract(position());
        double off = Math.acos(Math.clamp(way.dot(aim.normalize()), -1, 1));
        if (off > 1e-3) {
            // round towards it, so far and no further
            double k = Math.min(1, (spot != null ? TURN * 3 : TURN) / off);
            Vec3 next = way.scale(1 - k).add(aim.normalize().scale(k));
            way = next.lengthSqr() < 1e-4 ? way.add(0.2, 0, 0.1).normalize() : next.normalize();
        }
        setDeltaMovement(way.scale(going.length() + Mth.clamp(SPEED - going.length(), -0.03, 0.03)));
        needsSync = true;
    }

    /** The ground under them as they stand now, ringed for as long as the way down takes. */
    private void pick(ServerLevel level) {
        Vec3 feet = after.position().add(0, 0.3, 0);
        HitResult floor = level.clip(new ClipContext(feet, feet.subtract(0, 12, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        spot = floor.getLocation();
        Mark.put(level, spot, BURST, (int) (spot.distanceTo(position()) / SPEED) + 6);
        playSound(ElysiumRobots.LOCK, 3, 1.25f);
    }

    private void sing() {
        if (after == null || --whistle > 0) return;
        double far = distanceTo(after);
        whistle = Mth.clamp((int) (far / 2.5), 4, 14);
        playSound(ElysiumRobots.WHISTLE, 2.5f, (float) Mth.clamp(1.7 - far / 45, 0.8, 1.6));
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
        Shell.burst(level, this, getOwner(), at, armed ? HIT : HIT * 0.12f, BURST, getOwner() == null ? null : getOwner().position());
    }
}
