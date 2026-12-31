package dev.elysium.combat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.combat.client.Aim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.Entity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The "ready to strike" mark under the crosshair also shows for a mob behind a plant, or right in front of a spear. */
@Mixin(Hud.class)
public class HudMixin {
    @ModifyExpressionValue(method = "extractCrosshair", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/Minecraft;crosshairPickEntity:Lnet/minecraft/world/entity/Entity;"))
    private Entity elysium$target(Entity seen) {
        if (seen != null) return seen;
        return Aim.special(Minecraft.getInstance());
    }

    @ModifyExpressionValue(method = "extractCrosshair", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/component/AttackRange;isInRange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/Vec3;)Z"))
    private boolean elysium$near(boolean inRange) { return inRange || Aim.special(Minecraft.getInstance()) != null; }
}
