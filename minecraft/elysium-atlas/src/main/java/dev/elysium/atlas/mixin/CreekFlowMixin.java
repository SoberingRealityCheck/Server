package dev.elysium.atlas.mixin;

import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives still creek water a current. The blocks stay ordinary water sources; only the answer to "which way does this
 * flow" changes, which the renderer (flowing texture) and entity physics (push) both ask.
 */
@Mixin(FlowingFluid.class)
public class CreekFlowMixin {
    @Inject(method = "getFlow", at = @At("HEAD"), cancellable = true)
    private void elysium_atlas$creekFlow(BlockGetter level, BlockPos pos, FluidState state, CallbackInfoReturnable<Vec3> cir) {
        if (!Atlas.active() || !state.isSource() || !state.is(FluidTags.WATER)) return;
        if (level instanceof Level l && l.dimension() != Level.OVERWORLD) return;
        if (Atlas.get().creekFlow == null) return;
        Vec3 flow = Atlas.get().creekFlow.flow(pos.getX(), pos.getZ());
        if (flow != null) cir.setReturnValue(elysium_atlas$aroundBanks(level, pos, flow));
    }

    /** Water here, or one step down: a small fall must not count as a wall. */
    @Unique
    private static boolean elysium_atlas$open(BlockGetter level, BlockPos p) {
        return level.getFluidState(p).is(FluidTags.WATER) || level.getFluidState(p.below()).is(FluidTags.WATER);
    }

    /**
     * A creek one or two blocks wide is a staircase of blocks, so a straight heading drives floating things into the
     * steps and pins them there. Drop the part of the heading that points into a wall.
     */
    @Unique
    private static Vec3 elysium_atlas$aroundBanks(BlockGetter level, BlockPos pos, Vec3 flow) {
        double x = flow.x, z = flow.z;
        if (x != 0 && !elysium_atlas$open(level, pos.offset(x > 0 ? 1 : -1, 0, 0))) x = 0;
        if (z != 0 && !elysium_atlas$open(level, pos.offset(0, 0, z > 0 ? 1 : -1))) z = 0;
        if (x == flow.x && z == flow.z) return flow;
        if (x == 0 && z == 0) {
            Direction best = null;
            double dot = -0.5;                       // never turn back upstream
            for (Direction d : Direction.Plane.HORIZONTAL) {
                double along = d.getStepX() * flow.x + d.getStepZ() * flow.z;
                BlockPos n = pos.relative(d);
                if (along > dot && elysium_atlas$open(level, n)) {
                    best = d;
                    dot = along;
                }
            }
            return best == null ? flow : new Vec3(best.getStepX(), 0, best.getStepZ());
        }
        return new Vec3(x, 0, z).normalize();
    }
}
