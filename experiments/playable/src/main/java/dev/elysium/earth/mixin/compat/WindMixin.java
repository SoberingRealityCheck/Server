package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.earth.compat.Limits;
import io.github.pirut.chunks3.CubeWorld;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Living Wind passes over every place outside the level's height: no blown leaves, dust or streaks there, and no shelter from
 * the wind. That was the whole of a cubic world.
 */
@Pseudo
@Mixin(targets = {
        "com.macatmovie.livingwind.client.AmbientWindParticles",
        "com.macatmovie.livingwind.client.LocalWindParticles",
        "com.macatmovie.livingwind.client.ParticleWaterProtection",
        "com.macatmovie.livingwind.client.WindLeafSpawner",
        "com.macatmovie.livingwind.client.WindShelter",
        "com.macatmovie.livingwind.client.WindStreakSpawner"}, remap = false)
abstract class WindMixin {
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;isOutsideBuildHeight(Lnet/minecraft/core/BlockPos;)Z"))
    private static boolean earth$outside(ClientLevel level, BlockPos pos, Operation<Boolean> original) {
        return Limits.cubic(level) ? !CubeWorld.inRange(pos.getY()) : original.call(level, pos);
    }
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getMinY()I"))
    private static int earth$bottom(ClientLevel level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.MIN_Y : original.call(level); }
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getHeight()I"))
    private static int earth$height(ClientLevel level, Operation<Integer> original) { return Limits.cubic(level) ? CubeWorld.MAX_Y - CubeWorld.MIN_Y + 1 : original.call(level); }
}
