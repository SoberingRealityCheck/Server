package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.elysium.atlas.nether.HangingRoof;
import dev.elysium.atlas.nether.NetherMap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The Nether is filled to {@link HangingRoof#HEIGHT} where it mirrors its overworld. In code, because Matcha ships its own settings. */
@Mixin(NoiseGeneratorSettings.class)
public class NetherNoiseHeightMixin {
    @ModifyReturnValue(method = "noiseSettings", at = @At("RETURN"))
    private NoiseSettings elysium$tallNether(NoiseSettings was) {
        if (was.height() != 128 || was.minY() != 0 || !NetherMap.active()) return was;
        if (!((NoiseGeneratorSettings) (Object) this).defaultBlock().is(Blocks.NETHERRACK)) return was;
        return new NoiseSettings(0, HangingRoof.HEIGHT, was.noiseSizeHorizontal(), was.noiseSizeVertical());
    }
}
