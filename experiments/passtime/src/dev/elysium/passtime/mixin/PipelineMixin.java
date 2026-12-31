package dev.elysium.passtime.mixin;

import dev.elysium.passtime.PassTime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.irisshaders.iris.pipeline.WorldRenderingPhase;

@Mixin(value = net.irisshaders.iris.pipeline.IrisRenderingPipeline.class, remap = false)
abstract class PipelineMixin {
    @Inject(method = "setPhase", at = @At("HEAD"))
    private void passtime$phase(WorldRenderingPhase phase, CallbackInfo ci) { PassTime.mark("draw " + phase); }

    @Inject(method = "beginLevelRendering", at = @At("HEAD"))
    private void passtime$level(CallbackInfo ci) { PassTime.mark("level setup"); }

    @Inject(method = "renderShadows", at = @At("HEAD"))
    private void passtime$shadows(CallbackInfo ci) { PassTime.mark("shadow map"); }

    @Inject(method = "renderShadows", at = @At("RETURN"))
    private void passtime$shadowsDone(CallbackInfo ci) { PassTime.mark("after shadow map"); }

    @Inject(method = "beginTranslucents", at = @At("HEAD"))
    private void passtime$translucents(CallbackInfo ci) { PassTime.mark("depth copy before translucents"); }

    @Inject(method = "beginTranslucents", at = @At("RETURN"))
    private void passtime$translucentsBegun(CallbackInfo ci) { PassTime.mark("after deferred"); }

    @Inject(method = "finalizeLevelRendering", at = @At("HEAD"))
    private void passtime$finalize(CallbackInfo ci) { PassTime.mark("before composites"); }

    @Inject(method = "finalizeGameRendering", at = @At("HEAD"))
    private void passtime$game(CallbackInfo ci) { PassTime.mark("after final, hud"); }
}
