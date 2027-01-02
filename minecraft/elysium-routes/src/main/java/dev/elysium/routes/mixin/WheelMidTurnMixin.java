package dev.elysium.routes.mixin;

import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlock;
import dev.simulated_team.simulated.content.blocks.steering_wheel.SteeringWheelBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A steering wheel saved in the middle of a turn forgets how fast it was going: its rudder finishes the turn after loading and the wheel doesn't,
 * so from then on the rudder stands up to a whole turn beside it. What its shaft was doing is saved, and says the same. Without Aeronautics this is never applied.
 */
@Mixin(SteeringWheelBlockEntity.class)
abstract class WheelMidTurnMixin {
    @Shadow(remap = false) float generatedSpeed;
    @Shadow(remap = false) float logicalSpeed;

    @Inject(method = "read(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/HolderLookup$Provider;Z)V", at = @At("TAIL"), remap = false)
    private void elysium$goOnTurning(CompoundTag tag, HolderLookup.Provider lookup, boolean toClient, CallbackInfo ci) {
        if (toClient) return;
        BlockState state = ((SteeringWheelBlockEntity) (Object) this).getBlockState();
        Direction facing = state.getValue(SteeringWheelBlock.FACING);
        logicalSpeed = (facing == Direction.NORTH || facing == Direction.WEST) == state.getValue(SteeringWheelBlock.ON_FLOOR) ? -generatedSpeed : generatedSpeed;
    }
}
