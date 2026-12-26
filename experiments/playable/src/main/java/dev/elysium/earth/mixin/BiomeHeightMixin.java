package dev.elysium.earth.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.pirut.chunks3.CubicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The Earth's biomes are chosen by height, so their temperature is that of their height already. Vanilla takes off more
 * for every block above the sea, which would freeze each lake above about 1,000 m and lay snow round it all summer.
 */
@Mixin(Biome.class)
abstract class BiomeHeightMixin {
    @WrapOperation(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Biome;warmEnoughToRain(Lnet/minecraft/core/BlockPos;I)Z"))
    private boolean elysium$freeze(Biome biome, BlockPos pos, int seaLevel, Operation<Boolean> original, LevelReader level) {
        return original.call(biome, pos, elysium$from(level, pos, seaLevel));
    }

    @WrapOperation(method = "shouldSnow", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private Biome.Precipitation elysium$snow(Biome biome, BlockPos pos, int seaLevel, Operation<Biome.Precipitation> original, LevelReader level) {
        return original.call(biome, pos, elysium$from(level, pos, seaLevel));
    }

    /** The height that cooling counts from: the place's own on cubes. */
    private static int elysium$from(LevelReader level, BlockPos pos, int seaLevel) {
        return level instanceof Level plain && CubicLevel.of(plain) != null ? pos.getY() : seaLevel;
    }
}
