package dev.elysium.grass.mixin;

import dev.elysium.grass.Tread;
import dev.elysium.grass.Wind;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets a shader pack read the same wind. Illuminate does. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
abstract class IrisUniformsMixin {
    @Inject(method = "generalCommonUniforms", at = @At("TAIL"), require = 0)
    private static void elysium$wind(UniformHolder uniforms, FrameUpdateNotifier updates, PackDirectives directives, CallbackInfo info) {
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "elysium_lie", () -> Wind.lie);
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "elysium_gust", () -> Wind.gust);
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "elysium_place", () -> Wind.place);
        for (int i = 0; i < Tread.MATRICES; i++) {
            Matrix4f prints = Tread.prints[i];
            uniforms.uniformMatrix(UniformUpdateFrequency.PER_FRAME, "elysium_tread_" + i, () -> prints);
        }
    }
}
