package dev.elysium.timber.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.elysium.timber.PlacedLogs;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.spongepowered.asm.mixin.Mixin;

/** Saplings grow through here, so what it sets is a tree's own wood. */
@Mixin(ConfiguredFeature.class)
abstract class ConfiguredFeatureMixin {
    @WrapMethod(method = "place")
    private boolean elysium$grow(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, Operation<Boolean> original) {
        PlacedLogs.growing(1);
        try { return original.call(level, generator, random, pos); }
        finally { PlacedLogs.growing(-1); }
    }
}
