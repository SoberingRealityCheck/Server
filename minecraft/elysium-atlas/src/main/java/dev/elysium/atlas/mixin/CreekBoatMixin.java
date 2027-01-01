package dev.elysium.atlas.mixin;

import dev.elysium.atlas.CreekFlow;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Two things push a boat downstream: the game's own push on whatever touches flowing water (about 0.014 a tick) and ours
 * on top of it. Together they carry an empty boat at 5.8 blocks/s; oars alone make 8.
 */
@Mixin(AbstractBoat.class)
public class CreekBoatMixin {
    /** Added per tick; water drag keeps 0.9 of the speed, so this alone settles near 9x itself (blocks per tick). */
    private static final double PUSH = 0.018;

    /** Upward speed of a sunk boat in a creek (blocks per tick). */
    private static final double RISE = 0.08;

    /** How much of the current still slows a boat that is rowed against it. */
    private static final double AGAINST = 0.5;

    @Shadow private boolean inputUp;
    @Shadow private boolean inputDown;
    @Unique private Vec3 elysium_atlas$before = Vec3.ZERO;

    private static final String BASE_TICK = "Lnet/minecraft/world/entity/vehicle/VehicleEntity;tick()V";

    @Inject(method = "tick", at = @At(value = "INVOKE", target = BASE_TICK))
    private void elysium_atlas$beforeWaterPushes(CallbackInfo ci) {
        elysium_atlas$before = ((AbstractBoat) (Object) this).getDeltaMovement();
    }

    /** The game's own push has just been added, here and in any other flowing water. */
    @Inject(method = "tick", at = @At(value = "INVOKE", target = BASE_TICK, shift = At.Shift.AFTER))
    private void elysium_atlas$afterWaterPushes(CallbackInfo ci) {
        AbstractBoat boat = (AbstractBoat) (Object) this;
        if (!boat.isLocalInstanceAuthoritative()) return;
        Vec3 push = boat.getDeltaMovement().subtract(elysium_atlas$before), felt = elysium_atlas$rowed(boat, push);
        if (felt != push) boat.setDeltaMovement(elysium_atlas$before.add(felt));
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void elysium_atlas$current(CallbackInfo ci) {
        AbstractBoat boat = (AbstractBoat) (Object) this;
        // the side that simulates the boat: the rider's client, or the server for an empty one
        if (!boat.isLocalInstanceAuthoritative()) return;
        BlockPos pos = BlockPos.containing(boat.getX(), boat.getY() - 0.1, boat.getZ());
        // water over the hull: a fall or a step has pushed the boat under, where vanilla leaves it on the bed
        // (source water only: lifting through falling water would carry boats up the falls)
        boolean sunk = boat.level().getFluidState(BlockPos.containing(boat.getX(), boat.getY() + 0.6, boat.getZ())).isSource();
        if (!sunk && boat.level().getFluidState(pos).isEmpty()) return;
        Vec3 flow = CreekFlow.at(boat.level(), pos.getX(), pos.getZ());
        // a sunk boat often lies just off the channel (the widened bends carry no current of their own)
        for (int i = 0; sunk && flow == null && i < 9; i++)
            flow = CreekFlow.at(boat.level(), pos.getX() + i % 3 - 1, pos.getZ() + i / 3 - 1);
        if (flow == null) return;
        Vec3 v = boat.getDeltaMovement().add(elysium_atlas$rowed(boat, flow).scale(PUSH));
        boat.setDeltaMovement(sunk ? new Vec3(v.x, Math.max(v.y, RISE), v.z) : v);
    }

    /**
     * The current as a rower feels it: the part that runs against the way they row is weakened, the part across it is
     * not. Downstream, and for a boat nobody rows, it is the whole current. Keys are only known to the rower's client,
     * which is also the side that moves the boat.
     */
    @Unique
    private Vec3 elysium_atlas$rowed(AbstractBoat boat, Vec3 flow) {
        if (inputUp == inputDown || !boat.isVehicle()) return flow;
        Vec3 ahead = Vec3.directionFromRotation(0, boat.getYRot()).scale(inputUp ? 1 : -1);
        double along = ahead.dot(flow);
        return along >= 0 ? flow : flow.subtract(ahead.scale(along * (1 - AGAINST)));
    }
}
