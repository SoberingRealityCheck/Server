package dev.elysium.earth.mixin.passage;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.earth.passage.Keeping;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A kept player counts as one whose game is still loading, whom vanilla neither hurts nor listens to, and time stands still for them. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ConnectionMixin {
    @Shadow public ServerPlayer player;
    @Shadow public abstract void resetFlyingTicks();

    @Inject(method = "hasClientLoaded", at = @At("HEAD"), cancellable = true)
    private void elysium$notWhileKept(CallbackInfoReturnable<Boolean> result) {
        if (Keeping.INSTANCE.holds(player)) result.setReturnValue(false);
    }

    @Inject(method = "handleAcceptPlayerLoad", at = @At("TAIL"))
    private void elysium$loaded(ServerboundPlayerLoadedPacket packet, CallbackInfo info) { Keeping.INSTANCE.settled(player); }

    @WrapOperation(method = "tickPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;doTick()V"))
    private void elysium$standStill(ServerPlayer player, Operation<Void> tick) {
        if (Keeping.INSTANCE.holds(player)) resetFlyingTicks();
        else tick.call(player);
    }

    /** Living again asks for the land there, which held the whole server up for ten seconds. */
    @Inject(method = "handleClientCommand", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V"), cancellable = true)
    private void elysium$readyFirst(ServerboundClientCommandPacket packet, CallbackInfo info) {
        if (packet.getAction() == ServerboundClientCommandPacket.Action.PERFORM_RESPAWN && !Keeping.INSTANCE.mayRespawn(player)) info.cancel();
    }
}
