package dev.elysium.atlas.client.mixin;

import dev.elysium.atlas.RegionRain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Particle Rain asks the biome alone what falls. In a region the rain leaves dry nothing does, so it blows dust there. */
@Pseudo
@Mixin(targets = "pigcart.particlerain.VersionUtil", remap = false)
abstract class ParticleRainMixin {
    @Inject(method = "getPrecipitationAt", at = @At("HEAD"), cancellable = true, require = 0)
    private static void elysium$dryRegion(Level level, Holder<Biome> biome, BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> info) {
        if (!RegionRain.reaches(level, pos)) info.setReturnValue(Biome.Precipitation.NONE);
    }
}
