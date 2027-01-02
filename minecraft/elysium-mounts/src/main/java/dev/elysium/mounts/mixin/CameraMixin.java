package dev.elysium.mounts.mixin;

import dev.elysium.mounts.client.Gait;
import dev.elysium.mounts.client.Rider;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The view climbs a step as smoothly as the mount is drawn doing it, and goes up and down with its stride. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow private Entity entity;
    private float elysium$partial;

    @Inject(method = "alignWithEntity", at = @At("HEAD"))
    private void elysium$when(float partial, CallbackInfo ci) {
        elysium$partial = partial;
        Gait.frame(partial);
    }

    @ModifyArg(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setPosition(DDD)V"), index = 1)
    private double elysium$climb(double y) { return y + Rider.view(entity, elysium$partial); }
}
