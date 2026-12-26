package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.teamtea.eclipticseasons.common.handler.CustomRandomTickHandler;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Snow layers and ice form at any height; Ecliptic Seasons asks for a Y inside the 16-block carrier. */
@Mixin(CustomRandomTickHandler.class)
abstract class RandomTickMixin {
    @WrapOperation(method = {"checkExtraSnowCondition", "checkExtraFreezeCondition"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getMinY()I"))
    private static int elysium$bottom(ServerLevel level, Operation<Integer> original) {
        return CubicLevel.of(level) == null ? original.call(level) : CubeWorld.MIN_Y;
    }

    @WrapOperation(method = {"checkExtraSnowCondition", "checkExtraFreezeCondition"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getMaxY()I"))
    private static int elysium$top(ServerLevel level, Operation<Integer> original) {
        return CubicLevel.of(level) == null ? original.call(level) : CubeWorld.MAX_Y;
    }
}
