package dev.elysium.passtime.mixin;

import dev.elysium.passtime.PassTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Iris names every fullscreen pass, clear and compute this way, with or without GL debugging. */
@Mixin(value = net.irisshaders.iris.gl.GLDebug.class, remap = false)
abstract class GroupMixin {
    @Inject(method = "pushGroup", at = @At("HEAD"))
    private static void passtime$push(int id, String name, CallbackInfo ci) { PassTime.push(name); }

    @Inject(method = "popGroup", at = @At("HEAD"))
    private static void passtime$pop(CallbackInfo ci) { PassTime.pop(); }
}
