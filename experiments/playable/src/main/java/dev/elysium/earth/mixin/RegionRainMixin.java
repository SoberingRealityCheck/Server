package dev.elysium.earth.mixin;

import dev.elysium.atlas.RegionRain;
import io.github.pirut.chunks3.CubicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The atlas finds a place's region on its map of 15 m a block. Here the biome says which it is: elysium:eco/REGION/NAME. */
@Mixin(value = RegionRain.class, remap = false)
abstract class RegionRainMixin {
    @Inject(method = "reaches", at = @At("HEAD"), cancellable = true)
    private static void elysium$byBiome(Level level, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
        if (level.dimension() != Level.OVERWORLD || CubicLevel.of(level) == null) return;
        String[] path = level.getBiome(pos).unwrapKey().map(key -> key.identifier().getPath()).orElse("").split("/");
        info.setReturnValue(path.length < 3 || !path[0].equals("eco") || RegionRain.takesPart(level, Integer.parseInt(path[1])));
    }
}
