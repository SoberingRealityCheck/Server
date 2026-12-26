package io.github.pirut.chunks3.mixin;

import com.google.common.collect.ImmutableList;
import io.github.pirut.chunks3.client.FarIris;
import net.irisshaders.iris.helpers.StringPair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Compiles shader packs with {@code VOXY} defined, so they look for far terrain. Skipped without Iris. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.gl.shader.StandardMacros", remap = false)
abstract class CubicIrisVoxyMixin {
    @Inject(method = "createStandardEnvironmentDefines", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private static void chunks3$defineVoxy(CallbackInfoReturnable<ImmutableList<StringPair>> result) {
        if (FarIris.define()) {
            result.setReturnValue(ImmutableList.<StringPair>builder().addAll(result.getReturnValue()).add(new StringPair("VOXY", "")).build());
        }
    }
}
