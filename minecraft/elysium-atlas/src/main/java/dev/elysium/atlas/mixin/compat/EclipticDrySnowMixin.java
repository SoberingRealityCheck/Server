package dev.elysium.atlas.mixin.compat;

import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.atlas.RegionRain;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ecliptic's per-position snow test, used by its renderer and ticks. See {@link RegionRain#hidesSnow}. */
@Pseudo
@Mixin(targets = "com.teamtea.eclipticseasons.common.core.map.MapChecker", remap = false)
abstract class EclipticDrySnowMixin {
    @Inject(method = "shouldSnowAt", at = @At("HEAD"), cancellable = true, require = 0)
    private static void elysium_atlas$dryCountry(CallbackInfoReturnable<Boolean> cir,
                                                 @Local(argsOnly = true) Level level,
                                                 @Local(argsOnly = true) BlockPos pos) {
        if (RegionRain.hidesSnow(level, pos)) cir.setReturnValue(false);
    }
}
