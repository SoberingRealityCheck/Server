package dev.elysium.earth.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.elysium.earth.LateLand;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;

/** A player's own tick runs with their connection, which throws them off the server when it fails. */
@Mixin(ServerPlayer.class)
abstract class LateLandPlayerMixin {
    @WrapMethod(method = "doTick")
    private void elysium$tickPlayer(Operation<Void> tick) {
        LateLand.tick(() -> tick.call());
    }
}
