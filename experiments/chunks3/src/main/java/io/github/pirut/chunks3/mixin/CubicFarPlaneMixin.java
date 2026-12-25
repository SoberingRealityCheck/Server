package io.github.pirut.chunks3.mixin;

import io.github.pirut.chunks3.client.ClientCubeWorld;
import io.github.pirut.chunks3.client.FarRenderer;
import net.minecraft.client.Camera;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Far terrain reaches kilometres past the render distance, so the cubic world's projection and
 * culling view keep it inside the far clip plane.
 */
@Mixin(Camera.class)
abstract class CubicFarPlaneMixin {
    @Shadow private float depthFar;

    @Inject(method = "update", at = @At(value = "FIELD", target = "Lnet/minecraft/client/Camera;depthFar:F",
            opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER))
    private void chunks3$farTerrainDepth(CallbackInfo info) {
        if (ClientCubeWorld.current() != null) depthFar = Math.max(depthFar, FarRenderer.DEPTH_FAR);
    }
}
