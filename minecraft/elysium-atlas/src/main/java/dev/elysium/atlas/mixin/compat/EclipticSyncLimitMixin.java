package dev.elysium.atlas.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Ecliptic Seasons sends one snow-depth byte per registry biome and caps the packet at 1024. With the regional
 * variants the registry is ~2,700 biomes, so joining failed ("ByteArray with size 2684 is bigger than allowed
 * 1024"). Raise the cap. Do not shorten Ecliptic's biome list instead: it stores registry ids in chunk data and
 * indexes the list with them, so a shorter list returns wrong biomes and logs millions of lookup failures.
 * Optional: skipped when Ecliptic is absent.
 */
@Pseudo
@Mixin(targets = "com.teamtea.eclipticseasons.common.network.message.BiomeWeatherMessage", remap = false)
abstract class EclipticSyncLimitMixin {
    @ModifyConstant(method = "<clinit>", constant = @Constant(intValue = 1024), require = 0)
    private static int elysium_atlas$allowVariants(int limit) {
        return 1 << 16;
    }
}
