package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import dev.elysium.earth.compat.SeasonView;
import io.github.pirut.chunks3.CubeKey;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import io.github.pirut.chunks3.client.CubeRenderer;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Meshes the cubes at the surface again when the season has changed their colours or snow. */
@Mixin(CubeRenderer.class)
abstract class CubeRendererMixin {
    @Shadow @Final private ClientCubeWorld world;
    @Shadow @Final private LongOpenHashSet building, compiled;
    @Shadow private void markDirty(long key) {}

    @Inject(method = "tick", at = @At("TAIL"))
    private void elysium$season(CallbackInfo info) {
        if (!SeasonView.changed()) return;
        for (long key : compiled) elysium$ifSurface(key);
        for (long key : building) elysium$ifSurface(key);
    }

    @Unique private void elysium$ifSurface(long key) {
        int[] tops = world.columnTops(CubeKey.x(key), CubeKey.z(key));
        int top = (CubeKey.y(key) << 4) + 16;
        if (tops != null) for (int y : tops) if (y <= top) { markDirty(key); return; }
    }
}
