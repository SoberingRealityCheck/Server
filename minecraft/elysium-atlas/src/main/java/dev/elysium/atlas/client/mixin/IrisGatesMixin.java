package dev.elysium.atlas.client.mixin;

import dev.elysium.atlas.client.GateStains;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells a shader pack where the gates to the Nether lie. Illuminate stains the sky above them. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
abstract class IrisGatesMixin {
    @Inject(method = "generalCommonUniforms", at = @At("TAIL"), require = 0)
    private static void elysium$gates(UniformHolder uniforms, FrameUpdateNotifier updates, PackDirectives directives, CallbackInfo info) {
        for (int i = 0; i < 4; i++) {
            int slot = i;
            uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "elysium_gate_" + i, () -> GateStains.place(slot));
        }
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "elysium_gate_looks", GateStains::looks);
    }
}
