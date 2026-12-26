package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.teamtea.eclipticseasons.api.constant.climate.ISnowTerm;
import com.teamtea.eclipticseasons.api.constant.solar.SolarTerm;
import dev.elysium.earth.compat.SnowLine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Snow instead of rain falls above the line. It is NONE outside cubic levels. */
@Mixin(ISnowTerm.class)
interface SnowTermMixin {
    @Inject(method = "maySnow(Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;Lnet/minecraft/world/level/biome/Biome;Lnet/minecraft/core/BlockPos;Z)Z",
            at = @At("HEAD"), cancellable = true)
    private void elysium$above(SolarTerm term, Biome biome, BlockPos pos, boolean isServer, CallbackInfoReturnable<Boolean> info) {
        if (biome.hasPrecipitation() && SnowLine.above(pos, isServer)) info.setReturnValue(true);
    }
}
