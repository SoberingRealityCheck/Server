package dev.elysium.mounts.mixin;

import dev.elysium.mounts.client.Rider;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Presence Footsteps makes its own steps by the distance gone, which would blur the beats of the mount being ridden (Gait). */
@Pseudo
@Mixin(targets = "eu.ha3.presencefootsteps.sound.generator.TerrestrialStepSoundGenerator", remap = false)
abstract class FootstepsMixin {
    @Shadow @Final protected LivingEntity entity;

    @Inject(method = "generateFootsteps", at = @At("HEAD"), cancellable = true, require = 0)
    private void elysium$beats(CallbackInfo ci) { if (Rider.rides(entity)) ci.cancel(); }
}
