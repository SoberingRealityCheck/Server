package io.github.pirut.chunks3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The client's ambient ticks, which try about 1,300 random blocks round the player every tick for
 * flames, drips and biome particles, look up less in the cubic level: the fluid comes from the block
 * state already read, and a cube none of whose biomes has ambient particles (Nether ash, spores) gives
 * its own biome at once instead of the fuzzy-zoomed one, which reads eight biome samples. Particles
 * stay the same: only biomes without them skip the zoom.
 */
@Mixin(ClientLevel.class)
abstract class CubicAnimateTickMixin {

    @WrapOperation(method = "doAnimateTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"))
    private FluidState chunks3$fluid(ClientLevel level, BlockPos pos, Operation<FluidState> original, @Local BlockState state) {
        return CubicLevel.at(level, pos.getX(), pos.getZ()) != null ? state.getFluidState() : original.call(level, pos);
    }

}
