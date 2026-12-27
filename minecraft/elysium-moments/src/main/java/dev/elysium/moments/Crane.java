package dev.elysium.moments;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A sandhill crane feeding in a field by day, one of a few. Come too close and the group is up and away. */
public class Crane extends Animal {
    private static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(Crane.class, EntityDataSerializers.BOOLEAN);
    private int up, calls = 100 + random.nextInt(600);
    private double way;

    // client
    private float air, airWas, peck, peckWas;
    private int pecks;

    public Crane(EntityType<? extends Crane> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder attributes() {
        return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 8).add(Attributes.MOVEMENT_SPEED, 0.15);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(5, new RandomStrollGoal(this, 0.8, 70));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(FLYING, false);
    }

    public boolean flying() { return entityData.get(FLYING); }

    /** Goes up away from a point; the others of its group follow within a second. */
    void flush(Vec3 from) {
        if (flying()) return;
        entityData.set(FLYING, true);
        setNoGravity(true);
        getNavigation().stop();
        way = Math.atan2(getZ() - from.z, getX() - from.x) + (random.nextDouble() - 0.5) * 0.8;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (--calls <= 0) {
            Sounds.play(level, getEyePosition(), Sounds.CRANE, 0.93f + random.nextFloat() * 0.14f);
            calls = 300 + random.nextInt(1100);
        }
        if (!flying()) {
            if (tickCount % 5 != 0) return;
            Player p = level.getNearestPlayer(this, 30);
            if (p != null && !p.isSpectator() && distanceTo(p) < (p.isShiftKeyDown() ? 6 : p.isSprinting() ? 26 : 17)) {
                flush(p.position());
                calls = Math.min(calls, 4 + random.nextInt(20));
                for (Crane c : level.getEntitiesOfClass(Crane.class, new AABB(blockPosition()).inflate(30))) if (!c.flying() && random.nextInt(3) > 0) c.flush(p.position());
            }
            return;
        }
        up++;
        way += Math.sin(up * 0.02 + getId()) * 0.008;
        double fast = Math.min(0.5, 0.12 + up * 0.009), climb = up < 10 ? 0.24 : 0.17 * Math.exp(-up / 260.0);
        if (horizontalCollision) climb = 0.3;
        setDeltaMovement(getDeltaMovement().lerp(new Vec3(Math.cos(way) * fast, climb, Math.sin(way) * fast), 0.25));
        setYRot((float) Math.toDegrees(way) - 90);
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
        if (up > 100 && level.getNearestPlayer(this, 130) == null || up > 700) discard();
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        flush(source.getEntity() == null ? position() : source.getEntity().position());
        return super.hurtServer(level, source, damage);
    }

    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) return;
        airWas = air;
        peckWas = peck;
        air += ((flying() ? 1 : 0) - air) * 0.2f;
        if (pecks > 0) pecks--;
        else if (random.nextInt(90) == 0) pecks = 20 + random.nextInt(50);
        peck += ((pecks > 0 && !flying() ? 1 : 0) - peck) * 0.14f;
    }

    public float air(float partial) { return Mth.lerp(partial, airWas, air); }
    public float peck(float partial) { return Mth.lerp(partial, peckWas, peck); }

    @Override public boolean isFood(ItemStack stack) { return false; }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) { return null; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
}
