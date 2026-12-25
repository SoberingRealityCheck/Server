package dev.elysium.atlas.mixin;

import dev.elysium.atlas.CreekFlow;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Boats float above the water and run their own physics, so the fluid current barely moves them. */
@Mixin(AbstractBoat.class)
public class CreekBoatMixin {
    /** Added per tick; water drag keeps 0.9 of the speed, so an empty boat settles near 9x this (blocks per tick). */
    private static final double PUSH = 0.018;

    /** Upward speed of a sunk boat in a creek (blocks per tick). */
    private static final double RISE = 0.08;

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
        Vec3 v = boat.getDeltaMovement().add(flow.scale(PUSH));
        boat.setDeltaMovement(sunk ? new Vec3(v.x, Math.max(v.y, RISE), v.z) : v);
    }
}
