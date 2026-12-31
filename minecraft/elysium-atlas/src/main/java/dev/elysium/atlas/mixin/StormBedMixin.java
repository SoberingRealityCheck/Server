package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.atlas.RegionRain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lying down in a storm, see {@link StormSleepMixin}. */
@Mixin(ServerPlayer.class)
abstract class StormBedMixin {
    @WrapOperation(method = "startSleepInBed", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/attribute/BedRule;canSleep(Lnet/minecraft/world/level/Level;)Z"))
    private boolean elysium$lieDown(BedRule rule, Level level, Operation<Boolean> can, @Local(argsOnly = true) BlockPos pos) {
        return can.call(rule, level) || rule.canSleep() == BedRule.Rule.WHEN_DARK && level instanceof ServerLevel world && RegionRain.at(world, pos).stormy();
    }
}
