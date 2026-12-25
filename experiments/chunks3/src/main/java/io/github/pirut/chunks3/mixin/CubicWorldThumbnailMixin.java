package io.github.pirut.chunks3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import io.github.pirut.chunks3.client.WorldThumbnailReadiness;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps vanilla's capture/retry/crop/save path, using cubic terrain instead of empty carrier sections. */
@Mixin(GameRenderer.class)
abstract class CubicWorldThumbnailMixin {
    @WrapOperation(method = "takeAutoScreenshot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;countRenderedSections()I"))
    private int chunks3$thumbnailSections(LevelExtractor renderer, Operation<Integer> original) {
        ClientCubeWorld world = ClientCubeWorld.current();
        if (world == null) return original.call(renderer);
        return WorldThumbnailReadiness.ready(world.renderer().visibleMeshCount(), world.renderer().pendingCount(),
                world.far().drawnRanges(), world.far().settledInViewPercent()) ? 11 : 0;
    }
}
