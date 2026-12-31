package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.atlas.DrySky;
import dev.elysium.atlas.RegionRain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Monster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Bad storms let monsters out by day in the regions that have one, see {@link DrySky}. */
@Mixin(Monster.class)
abstract class DrySkySpawnMixin {
    @WrapOperation(method = "isDarkEnoughToSpawn", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isThundering()Z"))
    private static boolean elysium$thunderHere(ServerLevel level, Operation<Boolean> thundering, @Local(argsOnly = true) BlockPos pos) {
        return level.isRaining() ? RegionRain.severeAt(level, pos) : thundering.call(level);
    }
}
