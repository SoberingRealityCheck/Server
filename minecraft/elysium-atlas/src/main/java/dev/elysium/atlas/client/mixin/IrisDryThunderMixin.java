package dev.elysium.atlas.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.atlas.client.DustStorm;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** A shader pack makes puddles wherever its biome can have rain. Under a dry thunderstorm the answer is that it can't. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.BiomeUniforms", remap = false)
abstract class IrisDryThunderMixin {
    @ModifyExpressionValue(method = "/^lambda\\$addBiomeUniforms/", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private static Biome.Precipitation elysium$dry(Biome.Precipitation falls) { return DustStorm.dryThunder() ? Biome.Precipitation.NONE : falls; }
}
