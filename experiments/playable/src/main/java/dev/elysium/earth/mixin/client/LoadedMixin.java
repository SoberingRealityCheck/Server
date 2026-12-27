package dev.elysium.earth.mixin.client;

import io.github.pirut.chunks3.client.ClientCubeWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * On the Earth the loading screen stays until the land about the player is drawn. Vanilla waits for the chunk section they
 * stand in, and as they are far above the few blocks its chunks have here, it took the screen down at once.
 */
@Mixin(LevelLoadTracker.class)
abstract class LoadedMixin {
    /** The longest wait, in milliseconds, as long as vanilla's own. */
    @Unique private static final long LONGEST = 30_000;
    @Unique private long elysium$since;
    @Unique private boolean elysium$drawn;

    @Inject(method = "startClientLoad", at = @At("HEAD"))
    private void elysium$again(CallbackInfo info) { elysium$since = 0; elysium$drawn = false; }

    @Inject(method = "isLevelReady", at = @At("RETURN"), cancellable = true)
    private void elysium$landToo(CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() || elysium$drawn) return;
        long now = Util.getMillis();
        if (elysium$since == 0) elysium$since = now;
        var player = Minecraft.getInstance().player;
        ClientCubeWorld world = ClientCubeWorld.current();
        elysium$drawn = world == null || player == null || !player.isAlive() || player.isSpectator() || now - elysium$since > LONGEST
                || world.renderer().drawnAround(player.blockPosition(), 2, 1);
        if (!elysium$drawn) result.setReturnValue(false);
    }
}
