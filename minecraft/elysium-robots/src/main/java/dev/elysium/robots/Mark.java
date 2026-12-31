package dev.elysium.robots;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** The spot something is about to come down on, ringed on the ground; the ring draws in and closes as it lands. */
public class Mark extends Entity {
    private static final EntityDataAccessor<Float> WIDE = SynchedEntityData.defineId(Mark.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LASTS = SynchedEntityData.defineId(Mark.class, EntityDataSerializers.INT);

    public Mark(EntityType<? extends Mark> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static void put(ServerLevel level, Vec3 at, double wide, int ticks) {
        Mark m = new Mark(ElysiumRobots.MARK, level);
        m.setPos(at.x, at.y + 0.06, at.z);
        m.entityData.set(WIDE, (float) wide);
        m.entityData.set(LASTS, ticks);
        level.addFreshEntity(m);
    }

    public float wide() { return entityData.get(WIDE); }
    /** How far its time has run, 0 to 1. */
    public float run(float partial) { return Math.min(1, (tickCount + partial) / Math.max(1, entityData.get(LASTS))); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(WIDE, 1f);
        b.define(LASTS, 20);
    }

    @Override public void tick() { if (!level().isClientSide() && tickCount > entityData.get(LASTS)) discard(); }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    @Override protected void readAdditionalSaveData(ValueInput in) { }
    @Override protected void addAdditionalSaveData(ValueOutput out) { }
}
