package dev.elysium.combat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.combat.Spears;
import dev.elysium.combat.client.Vaulting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.effects.SpearAnimations;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.KineticWeapon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Where the spear itself goes in a throw and a vault. */
@Mixin(SpearAnimations.class)
public class SpearAnimationsMixin {
    /** Your own view. Throw: up beside the head and drawn back. Vault: the point stays on its mark as you rise. */
    @Inject(method = "firstPersonUse", at = @At("HEAD"))
    private static void elysium$first(float hit, PoseStack pose, float held, HumanoidArm arm, ItemStack stack, CallbackInfo ci) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        float partial = held - Mth.floor(held);
        if (Spears.throwing(p)) {
            float back = Mth.clamp(held / 10, 0, 1);
            back = back * back * (3 - 2 * back);
            float shake = back < 1 ? 0 : Mth.sin(held * 1.3F) * 0.003F;
            pose.translate(0, 0.42F * back + shake, 0.35F * back);
            pose.mulPose(Axis.XP.rotationDegrees(-6 * back));
            return;
        }
        float on = Vaulting.on(p.getId(), partial);
        if (on > 0) pose.mulPose(Axis.XP.rotationDegrees(on * Mth.clamp(Vaulting.pitch(p.getId(), partial) + p.getViewXRot(partial), -80, 10)));
    }

    /** A throw takes the pose of the lowered spear at once, and never tires. */
    @ModifyVariable(method = "firstPersonUse", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private static float elysium$hold(float held, float hit, PoseStack pose, float again, HumanoidArm arm, ItemStack stack) {
        LocalPlayer p = Minecraft.getInstance().player;
        KineticWeapon weapon = stack.get(DataComponents.KINETIC_WEAPON);
        return p != null && weapon != null && Spears.throwing(p) ? Math.min(held * 2, weapon.delayTicks()) : held;
    }

    @Inject(method = "thirdPersonUseItem", at = @At("HEAD"), cancellable = true)
    private static void elysium$third(ArmedEntityRenderState state, PoseStack pose, float held, HumanoidArm arm, ItemStack stack, CallbackInfo ci) {
        if (!(state instanceof AvatarRenderState who) || held == 0) return;
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true), on = Vaulting.on(who.id, partial);
        if (on < 0.5F) return;
        // with the arms at VAULT_ARM this much of a turn points the spear at its mark
        float turn = -4 + 110 - Vaulting.pitch(who.id, partial);
        pose.translate(0, 0, -0.2F);
        pose.rotateAround(Axis.XN.rotationDegrees(turn), 0, -0.03125F, 0.125F);
        pose.rotateAround(Axis.YP.rotationDegrees(arm == HumanoidArm.RIGHT ? 90 : -90), 0, 0, 0.125F);
        pose.translate(0, 0.75F, 0); // gripped near the butt
        ci.cancel();
    }
}
