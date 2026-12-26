package dev.elysium.atlas.mixin;

import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps the open basin floors and bare mountain tops of the massifs free of trees, whichever mod's tree it is. */
@Mixin(ConfiguredFeature.class)
abstract class TreeGroundMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void elysium_atlas$openGround(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos at,
                                          CallbackInfoReturnable<Boolean> cir) {
        // by class name: vanilla TreeFeature, and the template and fallen trees of the flora mods
        String kind = ((ConfiguredFeature<?, ?>) (Object) this).feature().getClass().getSimpleName();
        if (kind.contains("Tree") && Atlas.active() && level.getLevel().dimension() == Level.OVERWORLD
                && Atlas.get().noTree(at.getX(), at.getZ())) cir.setReturnValue(false);
    }
}
