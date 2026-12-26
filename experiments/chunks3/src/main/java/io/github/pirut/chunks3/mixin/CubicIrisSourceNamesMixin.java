package io.github.pirut.chunks3.mixin;

import com.google.common.collect.ImmutableList;
import io.github.pirut.chunks3.client.FarIris;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Iris only reads the pack files it knows; this adds the pack's Voxy files. Skipped without Iris. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.include.ShaderPackSourceNames", remap = false)
abstract class CubicIrisSourceNamesMixin {
    @Inject(method = "findPotentialStarts", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private static void chunks3$voxyFiles(CallbackInfoReturnable<ImmutableList<String>> result) {
        ImmutableList<String> names = result.getReturnValue();
        ImmutableList.Builder<String> builder = ImmutableList.<String>builder().addAll(names);
        for (String file : FarIris.FILES) if (!names.contains(file)) builder.add(file);
        result.setReturnValue(builder.build());
    }
}
