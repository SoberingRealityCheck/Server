package io.github.pirut.chunks3.mixin;

import io.github.pirut.chunks3.client.FarIris;
import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.gl.uniform.DynamicUniformHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives every pack program far terrain's matrices under Voxy's uniform names. Skipped without Iris. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
abstract class CubicIrisLodUniformsMixin {
    @Inject(method = "addDynamicUniforms", at = @At("TAIL"), require = 0, remap = false)
    private static void chunks3$farMatrices(DynamicUniformHolder uniforms, FogMode fog, CallbackInfo info) {
        FarIris.addUniforms(uniforms);
    }
}
