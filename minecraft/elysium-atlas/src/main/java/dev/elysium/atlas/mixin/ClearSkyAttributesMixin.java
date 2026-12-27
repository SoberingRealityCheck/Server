package dev.elysium.atlas.mixin;

import dev.elysium.atlas.DrySky;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.WeatherAttributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets {@link DrySky} build a level's attributes as they are in clear weather. */
@Mixin(WeatherAttributes.class)
abstract class ClearSkyAttributesMixin {
    @Inject(method = "addBuiltinLayers", at = @At("HEAD"), cancellable = true)
    private static void elysium$clear(EnvironmentAttributeSystem.Builder builder, WeatherAttributes.WeatherAccess weather, CallbackInfo ci) {
        if (DrySky.leaveOutWeather) ci.cancel();
    }
}
