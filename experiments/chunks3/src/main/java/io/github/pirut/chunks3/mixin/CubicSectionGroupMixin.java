package io.github.pirut.chunks3.mixin;

import com.mojang.blaze3d.textures.GpuSampler;
import io.github.pirut.chunks3.client.CubicClient;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The cubes and far terrain draw just after the game's own sections of each group. The whole method is wrapped rather
 * than hooked at its end: Sodium cancels it at its start and draws its own sections, which skips any hook further on.
 */
@Mixin(ChunkSectionsToRender.class)
abstract class CubicSectionGroupMixin {
    @WrapMethod(method = "renderGroup")
    private void chunks3$afterGroup(ChunkSectionLayerGroup group, GpuSampler sampler, Operation<Void> original) {
        original.call(group, sampler);
        CubicClient.afterSectionGroup(group == ChunkSectionLayerGroup.OPAQUE, sampler);
    }
}
