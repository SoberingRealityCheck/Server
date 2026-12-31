package dev.elysium.mounts.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Sable (under Create Aeronautics) has its own copy of the question whether a creature can stand on a fluid, with the fluid and the one
 * above it the wrong way round. It asks about the air over the surface, so nothing could: not Wave Rider, and not a strider on lava.
 */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.mixinhelpers.entity.entity_collision.TheFasterEntityCollisionContext")
abstract class SableContextMixin {
    @Shadow @Final private Entity entity;

    @Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
    private void elysium$rightWayRound(FluidState above, FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(entity instanceof LivingEntity e && e.canStandOnFluid(fluid) && !above.getType().isSame(fluid.getType()));
    }
}
