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
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** One of a herd. {@link Herd} does the thinking; each animal keeps its own place in it and its own small delays. */
public class Pronghorn extends Animal {
    static final byte STAND = 0, GRAZE = 1, ALERT = 2, RUN = 3;
    private static final EntityDataAccessor<Byte> ACT = SynchedEntityData.defineId(Pronghorn.class, EntityDataSerializers.BYTE);

    Herd herd;
    /** Its place in the herd: along the run and across it, in blocks. */
    double along, across;
    /** Ticks after the first animal that this one looks up and starts. */
    int late;
    /** Where it is heading, blocks a tick, while the herd runs. */
    Vec3 stride = Vec3.ZERO;

    // client
    private float down, downWas, flare, flareWas, run, runWas;

    public Pronghorn(EntityType<? extends Pronghorn> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder attributes() {
        return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 12).add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.STEP_HEIGHT, 1.2);
    }

    @Override protected void registerGoals() { goalSelector.addGoal(0, new FloatGoal(this)); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(ACT, STAND);
    }

    public byte act() { return entityData.get(ACT); }
    void act(byte what) { entityData.set(ACT, what); }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (act() != RUN || stride.lengthSqr() < 1e-4) return;
        // It runs by its own legs over the ground: only the pull forward is set, the ground and falls are the game's.
        double y = getDeltaMovement().y;
        if (horizontalCollision && onGround()) y = 0.46;
        else if (onGround() && random.nextInt(50) == 0) y = 0.24;                      // the odd bound
        setDeltaMovement(stride.x, y, stride.z);
        float yaw = (float) Math.toDegrees(Mth.atan2(stride.z, stride.x)) - 90;
        setYRot(Mth.approachDegrees(getYRot(), yaw, 12));
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        boolean hurt = super.hurtServer(level, source, damage);
        if (hurt && herd != null) herd.startle(source.getEntity() == null ? position() : source.getEntity().position(), 0);
        return hurt;
    }

    @Override
    public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return super.causeFallDamage(distance - 5, multiplier, source); }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) return;
        downWas = down;
        flareWas = flare;
        runWas = run;
        down += ((act() == GRAZE ? 1 : 0) - down) * 0.09f;
        flare += ((act() >= ALERT ? 1 : 0) - flare) * 0.3f;
        run += ((act() == RUN ? 1 : 0) - run) * 0.25f;
    }

    /** 0 to 1: head in the grass, white rump spread, at full gallop. */
    public float down(float partial) { return Mth.lerp(partial, downWas, down); }
    public float flare(float partial) { return Mth.lerp(partial, flareWas, flare); }
    public float run(float partial) { return Mth.lerp(partial, runWas, run); }

    @Override public boolean isFood(ItemStack stack) { return false; }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) { return null; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
}
