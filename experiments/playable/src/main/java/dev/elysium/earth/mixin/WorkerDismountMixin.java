package dev.elysium.earth.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A creature made with new land may change mounts there: Critters and Companions seats baby zombies on snails, also the
 * one a strider then takes on its back. Vanilla looks for a place to step down in the live world, so the worker making
 * the chunk waited for the server thread, and that for the chunk, for good. The creature stays where it is instead; its
 * new mount places it.
 */
@Mixin(LivingEntity.class)
abstract class WorkerDismountMixin {
    @Inject(method = "dismountVehicle", at = @At("HEAD"), cancellable = true)
    private void elysium$stayOnWorkers(Entity vehicle, CallbackInfo info) {
        if (((Entity) (Object) this).level() instanceof ServerLevel level && !level.getServer().isSameThread()) info.cancel();
    }
}
