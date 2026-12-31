package dev.elysium.gear.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.elysium.gear.client.Lean;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Running on a wall widens the view a little more than sprinting does. The game's FOV Effects setting scales it. */
@Mixin(AbstractClientPlayer.class)
public class WideViewMixin {
    @ModifyReturnValue(method = "getFieldOfViewModifier", at = @At("RETURN"))
    private float elysium$widen(float usual, boolean firstPerson, float effects) {
        return firstPerson && (Object) this instanceof LocalPlayer ? Lean.wide(usual, effects) : usual;
    }
}
