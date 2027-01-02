package dev.elysium.walkers;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** What a pilot sits on: unseen, and gone as soon as they stand up. */
public final class PilotSeat extends Entity {
    public PilotPayload keys = PilotPayload.NONE;

    public PilotSeat(EntityType<? extends PilotSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static void sit(ServerLevel level, BlockPos pos, Entity rider) {
        PilotSeat seat = new PilotSeat(ElysiumWalkers.SEAT, level);
        seat.setPos(pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5);
        level.addFreshEntity(seat);
        rider.startRiding(seat, true, true);
    }

    @Override public void tick() {
        if (level().isClientSide()) return;
        if (!isVehicle() || !(level().getBlockState(blockPosition()).getBlock() instanceof PilotControlsBlock)) discard();
    }

    @Override public Vec3 getDismountLocationForPassenger(net.minecraft.world.entity.LivingEntity rider) { return position().add(0, 0.8, 0); }
    /** A walker stays in its world, so its pilot does too. */
    @Override public boolean canUsePortal(boolean ignorePassenger) { return false; }
    @Override public void setDeltaMovement(Vec3 v) { }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    @Override protected void readAdditionalSaveData(ValueInput in) { }
    @Override protected void addAdditionalSaveData(ValueOutput out) { }
}
