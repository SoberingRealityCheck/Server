package dev.elysium.earth.mixin.passage;

import dev.elysium.earth.passage.Keeping;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every long move of a player passes here: portals, commands and mods alike. Kept players are out of sight. */
@Mixin(ServerPlayer.class)
abstract class TravellerMixin {
    @Inject(method = "teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/server/level/ServerPlayer;", at = @At("HEAD"), cancellable = true)
    private void elysium$keepUntilReady(TeleportTransition to, CallbackInfoReturnable<ServerPlayer> result) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (Keeping.INSTANCE.catches(self, to)) result.setReturnValue(self);
    }

    @Inject(method = "broadcastToPlayer", at = @At("HEAD"), cancellable = true)
    private void elysium$outOfSight(ServerPlayer watcher, CallbackInfoReturnable<Boolean> result) {
        if (Keeping.INSTANCE.holds((ServerPlayer) (Object) this)) result.setReturnValue(false);
    }
}
