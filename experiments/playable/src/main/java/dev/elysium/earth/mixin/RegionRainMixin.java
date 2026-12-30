package dev.elysium.earth.mixin;

import dev.elysium.atlas.RegionRain;
import dev.elysium.earth.compat.RainRegion;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The atlas finds a place's region on its map of 15 m a block. Here the biomes say which it is, see {@link RainRegion}. */
@Mixin(value = RegionRain.class, remap = false)
abstract class RegionRainMixin {
    @Inject(method = "reaches", at = @At("HEAD"), cancellable = true)
    private static void elysium$byBiome(Level level, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
        if (level.dimension() != Level.OVERWORLD || !(CubicLevel.of(level) instanceof CubeWorld cubes)) return;
        int region = RainRegion.at(level, cubes, pos);
        info.setReturnValue(region == RainRegion.NONE || RegionRain.takesPart(level, region));
    }
}
