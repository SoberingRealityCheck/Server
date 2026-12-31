package dev.elysium.combat.mixin;

import dev.elysium.combat.client.Vaulting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The vault takes over just before the player moves, once the game's own jump is done. Client only. */
@Mixin(Player.class)
public class PlayerTravelMixin {
    @Inject(method = "travel", at = @At("HEAD"))
    private void elysium$vault(Vec3 input, CallbackInfo ci) {
        if ((Object) this instanceof LocalPlayer self) Vaulting.carry(self);
    }
}
