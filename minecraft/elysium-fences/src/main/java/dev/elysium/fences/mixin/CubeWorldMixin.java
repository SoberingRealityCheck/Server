package dev.elysium.fences.mixin;

import dev.elysium.fences.Cubes;
import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chunks3 has no event for a cube that has loaded. */
@Pseudo
@Mixin(targets = "io.github.pirut.chunks3.CubeWorld", remap = false)
abstract class CubeWorldMixin {
    @Inject(method = "adopt", at = @At("TAIL"))
    private void elysium$joinFences(Cube cube, CallbackInfo info) {
        Cubes.loaded((CubeWorld) (Object) this, cube);
    }
}
