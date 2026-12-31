package dev.elysium.passtime.mixin;

import dev.elysium.passtime.PassTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chunks3's far land and far water. */
@Mixin(targets = "io.github.pirut.chunks3.client.FarRenderer", remap = false)
abstract class FarMixin {
    @Inject(method = "drawColumns", at = @At("HEAD"))
    private void passtime$far(CallbackInfo ci) { PassTime.push("far land"); }

    @Inject(method = "drawColumns", at = @At("RETURN"))
    private void passtime$farDone(CallbackInfo ci) { PassTime.pop(); }

    @Inject(method = "drawWater", at = @At("HEAD"))
    private void passtime$water(CallbackInfo ci) { PassTime.push("far water"); }

    @Inject(method = "drawWater", at = @At("RETURN"))
    private void passtime$waterDone(CallbackInfo ci) { PassTime.pop(); }
}
