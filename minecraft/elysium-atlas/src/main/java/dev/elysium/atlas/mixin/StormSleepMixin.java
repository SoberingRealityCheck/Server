package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.atlas.RegionRain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** One can sleep through a thunderstorm by day, as in the game, now that the region has it and not the world. */
@Mixin(Player.class)
abstract class StormSleepMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/attribute/BedRule;canSleep(Lnet/minecraft/world/level/Level;)Z"))
    private boolean elysium$sleepOn(BedRule rule, Level level, Operation<Boolean> can) {
        return can.call(rule, level) || rule.canSleep() == BedRule.Rule.WHEN_DARK && level instanceof ServerLevel world
                && RegionRain.at(world, ((Player) (Object) this).blockPosition()).stormy();
    }
}
