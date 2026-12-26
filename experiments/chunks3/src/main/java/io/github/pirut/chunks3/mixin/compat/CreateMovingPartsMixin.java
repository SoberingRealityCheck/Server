package io.github.pirut.chunks3.mixin.compat;

import io.github.pirut.chunks3.CubicLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create draws shafts, cogs, press heads and arms through Flywheel, which learns of block entities from client chunks and
 * takes their light from vanilla's light storage. The cubic client has neither, so those parts were invisible. Told that
 * Flywheel can't draw this level, Create uses its ordinary block entity renderers, as it does under a shader pack.
 */
@Pseudo
@Mixin(targets = "com.zurrtum.create.client.flywheel.impl.visualization.VisualizationManagerImpl", remap = false)
abstract class CreateMovingPartsMixin {
    @Inject(method = "supportsVisualization", at = @At("HEAD"), cancellable = true)
    private static void chunks3$notInCubes(LevelAccessor level, CallbackInfoReturnable<Boolean> result) {
        if (level instanceof Level real && CubicLevel.of(real) != null) result.setReturnValue(false);
    }
}
