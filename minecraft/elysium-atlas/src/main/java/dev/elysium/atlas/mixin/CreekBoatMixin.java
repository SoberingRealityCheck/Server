package dev.elysium.atlas.mixin;

import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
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

    @Inject(method = "tick", at = @At("TAIL"))
    private void elysium_atlas$current(CallbackInfo ci) {
        AbstractBoat boat = (AbstractBoat) (Object) this;
        // the side that simulates the boat: the rider's client, or the server for an empty one
        if (!Atlas.active() || !boat.isLocalInstanceAuthoritative() || boat.level().dimension() != Level.OVERWORLD) return;
        if (Atlas.get().creekFlow == null) return;
        BlockPos pos = BlockPos.containing(boat.getX(), boat.getY() - 0.1, boat.getZ());
        if (boat.level().getFluidState(pos).isEmpty()) return;
        Vec3 flow = Atlas.get().creekFlow.flow(pos.getX(), pos.getZ());
        if (flow != null) boat.setDeltaMovement(boat.getDeltaMovement().add(flow.scale(PUSH)));
    }
}
