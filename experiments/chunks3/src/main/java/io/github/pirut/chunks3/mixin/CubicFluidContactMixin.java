package io.github.pirut.chunks3.mixin;

import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Before it looks for water or lava round an entity, the game asks the sections of the vanilla chunk whether they hold any
 * fluid at all. A carrier chunk's never do, so nothing swam, floated, drowned or burned. The cubes are asked instead.
 */
@Mixin(EntityFluidInteraction.class)
abstract class CubicFluidContactMixin {
    @Inject(method = "hasFluidAndLoaded(Lnet/minecraft/world/level/Level;IIIIII)Z", at = @At("HEAD"), cancellable = true)
    private static void chunks3$fluidInCubes(Level level, int x0, int y0, int z0, int x1, int y1, int z1, CallbackInfoReturnable<Boolean> result) {
        if (CubicLevel.at(level, x0, z0) == null && CubicLevel.at(level, x1, z1) == null) return;
        boolean fluid = false;
        for (int z = z0 >> 4; z <= z1 >> 4; z++) for (int x = x0 >> 4; x <= x1 >> 4; x++) {
            CubeWorld cubes = CubicLevel.at(level, x << 4, z << 4);
            if (cubes == null) { fluid = true; continue; }  // kept in real chunks: the block by block look that follows tells
            for (int y = y0 >> 4; y <= y1 >> 4 && !fluid; y++) {
                Cube cube = cubes.cubeAtBlock(x << 4, y << 4, z << 4);
                fluid = cube != null && cube.section.hasFluid();
            }
        }
        result.setReturnValue(fluid);
    }
}
