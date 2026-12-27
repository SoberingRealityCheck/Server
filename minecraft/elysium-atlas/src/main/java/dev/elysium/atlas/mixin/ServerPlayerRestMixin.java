package dev.elysium.atlas.mixin;

import dev.elysium.atlas.bonfire.Rest;
import dev.elysium.atlas.bonfire.ReturnBone;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Waking by a bonfire, falling back to the bed when it has gone out, and a blow breaking off the way home. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerRestMixin {
    // after the block is looked up, so that anything which loads the ground first (the 1:1 world does) has done it
    @Inject(method = "findRespawnAndUseSpawnBlock", cancellable = true,
            at = @At(value = "INVOKE_ASSIGN", target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static void elysium$byTheFire(ServerLevel level, ServerPlayer.RespawnConfig config, boolean keepInventory,
                                          CallbackInfoReturnable<Optional<?>> result) {
        BlockPos pos = config.respawnData().pos();
        if (Rest.burning(level.getBlockState(pos))) result.setReturnValue(Rest.beside(level, pos));
    }

    @Inject(method = "findRespawnPositionAndUseSpawnBlock", at = @At("RETURN"), cancellable = true)
    private void elysium$orTheBed(boolean alive, TeleportTransition.PostTeleportTransition then,
                                  CallbackInfoReturnable<TeleportTransition> result) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (result.getReturnValue().missingRespawnBlock() && Rest.backToBed(player))
            result.setReturnValue(player.findRespawnPositionAndUseSpawnBlock(alive, then));
    }

    @Inject(method = "hurtServer", at = @At("RETURN"))
    private void elysium$broken(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> result) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (result.getReturnValue() && player.getUseItem().is(ReturnBone.CHARRED)) player.stopUsingItem();
    }
}
