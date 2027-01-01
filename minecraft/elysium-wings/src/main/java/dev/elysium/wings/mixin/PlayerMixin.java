package dev.elysium.wings.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.elysium.wings.Hover;
import net.minecraft.world.entity.player.Player;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public class PlayerMixin {
    /** Whoever may fly never takes fall damage. With closed wings a fall still hurts. */
    @ModifyExpressionValue(method = "causeFallDamage", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/entity/player/Abilities;mayfly:Z"))
    private boolean elysium$fall(boolean mayfly) { return mayfly && !Hover.lent((Player) (Object) this); }

    @ModifyReturnValue(method = "getFlyingSpeed", at = @At("RETURN"))
    private float elysium$sprint(float speed) {
        Player self = (Player) (Object) this;
        return self.getAbilities().flying && !self.isPassenger() && self.isSprinting() && Hover.lent(self) ? Hover.SPEED * Hover.SPRINT : speed;
    }
}
