package dev.elysium.gear.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.gear.client.Walls;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** One press of jump either kicks off a wall or opens an elytra, not both. */
@Mixin(LocalPlayer.class)
public class KickMixin {
    @WrapOperation(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;tryToStartFallFlying()Z"))
    private boolean elysium$kickFirst(LocalPlayer self, Operation<Boolean> open) { return !Walls.kicked() && open.call(self); }
}
