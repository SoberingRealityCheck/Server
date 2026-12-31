package dev.elysium.atlas.mixin;

import dev.elysium.atlas.RegionRain;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Rain and snow only where the region takes part, see {@link RegionRain}. */
@Mixin(Level.class)
public abstract class RegionRainMixin implements RegionRain.WorldWeather {
    @Shadow protected float rainLevel;
    @Shadow protected float thunderLevel;

    @Override public float elysium$rain() { return rainLevel; }
    @Override public float elysium$thunder() { return thunderLevel; }

    @Inject(method = "precipitationAt", at = @At("HEAD"), cancellable = true)
    private void elysium$dryRegion(BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> cir) {
        Level level = (Level) (Object) this;
        if (level.isRaining() && !RegionRain.reaches(level, pos)) cir.setReturnValue(Biome.Precipitation.NONE);
    }

    /** The client's rain level drives the sky, the sound, the particles and the shader's rainStrength. */
    @Inject(method = "getRainLevel", at = @At("RETURN"), cancellable = true)
    private void elysium$localRain(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (((Level) (Object) this).isClientSide()) cir.setReturnValue(cir.getReturnValueF() * RegionRain.localShare);
    }

    /** Thunder is the region's own, whatever the world's. A client has no other place to ask about than the player's. */
    @Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
    private void elysium$localThunder(float partialTick, CallbackInfoReturnable<Float> cir) {
        Level level = (Level) (Object) this;
        if (level.isClientSide() && level.dimension() == Level.OVERWORLD) cir.setReturnValue(level.getRainLevel(partialTick) * RegionRain.localThunder);
    }
}
