package dev.elysium.passtime.mixin;

import dev.elysium.passtime.PassTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.Minecraft.class)
abstract class FrameMixin {
    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void passtime$begin(CallbackInfo ci) { PassTime.frameBegin(); }

    @Inject(method = "renderFrame", at = @At("RETURN"))
    private void passtime$end(CallbackInfo ci) { PassTime.frameEnd(); }
}
