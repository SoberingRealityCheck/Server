package dev.elysium.combat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.combat.Spears;
import dev.elysium.combat.Sweep;
import dev.elysium.combat.client.Aim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The mark under the crosshair. With most weapons it also shows for a mob behind a plant, or right in front of a spear.
 * With a halberd it is the sweep's: the bar is its recharge, and the full mark means that crouching and striking now would catch someone.
 */
@Mixin(Hud.class)
public class HudMixin {
    @ModifyExpressionValue(method = "extractCrosshair", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/Minecraft;crosshairPickEntity:Lnet/minecraft/world/entity/Entity;"))
    private Entity elysium$target(Entity seen) {
        LocalPlayer p = elysium$halberdier();
        if (p != null) return Aim.sweepable(p);
        return seen != null ? seen : Aim.special(Minecraft.getInstance());
    }

    @ModifyExpressionValue(method = "extractCrosshair", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/component/AttackRange;isInRange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/Vec3;)Z"))
    private boolean elysium$near(boolean inRange) { return inRange || elysium$halberdier() != null || Aim.special(Minecraft.getInstance()) != null; }

    /** Under the crosshair or beside the hotbar, as the player has it set. */
    @ModifyExpressionValue(method = {"extractCrosshair", "extractItemHotbar"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"))
    private float elysium$recharge(float arm) {
        LocalPlayer p = elysium$halberdier();
        return p == null ? arm : Sweep.charge(p, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
    }

    @Unique
    private static LocalPlayer elysium$halberdier() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && Spears.halberd(p.getMainHandItem()) ? p : null;
    }
}
