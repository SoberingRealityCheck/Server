package io.github.pirut.chunks3.mixin;

import io.github.pirut.chunks3.Cubic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A chunk tells the light engine which of its sections hold blocks once, before it is lit. A neighbour that still decorates at that
 * moment can put a glowing block into a section counted as empty, and nothing tells the engine: it then spreads light from a
 * section it keeps no light for, which stops the server. Seen once in the Nether of the 1:1 world, where a section can lie far from
 * any ground. Here the section is counted when its light is about to spread.
 */
@Mixin(BlockLightEngine.class)
abstract class LateLightSourceMixin {
    @Unique private static int chunks3$told;

    @Inject(method = "lambda$propagateLightSources$0", at = @At("HEAD"))
    private void chunks3$countSection(BlockPos pos, BlockState state, CallbackInfo info) {
        if (((LightStorageAccess) ((LightEngineAccess) this).chunks3$storage()).chunks3$stores(SectionPos.asLong(pos))) return;
        if (chunks3$told++ < 20) Cubic.LOGGER.warn("[chunks3] {} at {} glows in a section counted as empty; counting it now", state, pos.toShortString());
        ((LightEngine<?, ?>) (Object) this).updateSectionStatus(SectionPos.of(pos), false);
    }
}
