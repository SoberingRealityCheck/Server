package dev.elysium.pottery.mixin;

import dev.elysium.pottery.client.ThrowScreen;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** At the wheel the view leans in over the clay. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float y, float x);
    @Shadow protected abstract void setPosition(Vec3 at);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void elysium$lean(float partial, CallbackInfo ci) {
        if (ThrowScreen.open != null) { setRotation(ThrowScreen.open.yaw(), ThrowScreen.open.pitch()); setPosition(ThrowScreen.open.eye()); }
    }
    @Inject(method = "calculateFov", at = @At("HEAD"), cancellable = true)
    private void elysium$close(float partial, CallbackInfoReturnable<Float> ci) { if (ThrowScreen.open != null) ci.setReturnValue(ThrowScreen.FOV); }
}
