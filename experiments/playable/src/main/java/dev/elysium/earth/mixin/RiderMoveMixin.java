package dev.elysium.earth.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.gamerules.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * A rider goes on while the server pauses, and their steps arrive together afterwards. Vanilla then took a horse that came more
 * than 10 blocks for cheating and put it back where it was. The gamerule player_movement_check turns that off for players on
 * foot only; here it goes for what they ride too.
 */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class RiderMoveMixin {
    @Shadow public ServerPlayer player;

    @ModifyConstant(method = "handleMoveVehicle", constant = @Constant(doubleValue = 100.0))
    private double elysium$farStep(double most) {
        return player.level().getGameRules().get(GameRules.PLAYER_MOVEMENT_CHECK) ? most : Double.MAX_VALUE;
    }
}
