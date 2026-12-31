package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.atlas.RegionRain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.WeatherCheck;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Channeling and loot that wait for thunder ask about the place, not the world. */
@Mixin(WeatherCheck.class)
abstract class StormCheckMixin {
    @WrapOperation(method = "test(Lnet/minecraft/world/level/storage/loot/LootContext;)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isThundering()Z"))
    private boolean elysium$thunderHere(ServerLevel level, Operation<Boolean> thundering, @Local(argsOnly = true) LootContext context) {
        Vec3 at = context.getOptionalParameter(LootContextParams.ORIGIN);
        return thundering.call(level) || at != null && RegionRain.at(level, BlockPos.containing(at)).lightning();
    }
}
