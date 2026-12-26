package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.teamtea.eclipticseasons.common.core.map.MapChecker;
import io.github.pirut.chunks3.CubicWeather;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Chunks3 makes snow rain in temperate biomes at any height, which would rain out every winter: the season decides. */
@Mixin(CubicWeather.class)
abstract class RainOrSnowMixin {
    @Inject(method = "precipitation", at = @At("HEAD"), cancellable = true)
    private static void elysium$bySeason(Level level, Biome biome, Biome.Precipitation seasonal, CallbackInfoReturnable<Biome.Precipitation> info) {
        if (level != null && MapChecker.isValidDimension(level)) info.setReturnValue(seasonal);
    }
}
