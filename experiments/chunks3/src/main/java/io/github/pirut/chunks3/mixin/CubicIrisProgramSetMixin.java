package io.github.pirut.chunks3.mixin;

import io.github.pirut.chunks3.client.FarIris;
import java.util.function.Function;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.include.AbsolutePackPath;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.properties.ShaderProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps each program set's Voxy code, read with the pack's settings applied. Skipped without Iris. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.programs.ProgramSet", remap = false)
abstract class CubicIrisProgramSetMixin {
    @Inject(method = "<init>", at = @At("RETURN"), require = 0, remap = false)
    private void chunks3$keepVoxyPatch(AbsolutePackPath directory, Function<AbsolutePackPath, String> sources,
                                       ShaderProperties properties, ShaderPack pack, CallbackInfo info) {
        FarIris.capture((ProgramSet) (Object) this, directory, sources);
    }
}
