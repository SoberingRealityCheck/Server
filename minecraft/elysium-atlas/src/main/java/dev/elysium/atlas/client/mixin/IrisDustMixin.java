package dev.elysium.atlas.client.mixin;

import dev.elysium.atlas.client.DustStorm;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells a shader pack how the dust blows, and keeps the rain clouds out of a dust storm. Illuminate draws it. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
abstract class IrisDustMixin {
    @Inject(method = "generalCommonUniforms", at = @At("TAIL"), require = 0)
    private static void elysium$dust(UniformHolder uniforms, FrameUpdateNotifier updates, PackDirectives directives, CallbackInfo info) {
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "elysium_dust", DustStorm::uniform);
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "elysium_dust_air", DustStorm::air);
    }

    /** Wetness follows from this too, so the ground stays dry. */
    @Inject(method = "getRainStrength", at = @At("RETURN"), cancellable = true, require = 0)
    private static void elysium$dry(CallbackInfoReturnable<Float> info) { info.setReturnValue(info.getReturnValueF() * DustStorm.rainLeft()); }
}
