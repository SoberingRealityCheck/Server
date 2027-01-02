package dev.elysium.combat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.combat.Spears;
import dev.elysium.combat.client.Sweeping;
import dev.elysium.combat.client.Vaulting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.effects.SpearAnimations;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Where the spear itself goes in a sweep and a vault. */
@Mixin(SpearAnimations.class)
public class SpearAnimationsMixin {
    /** Your own view of a vault: the point stays on its mark as you rise. */
    @Inject(method = "firstPersonUse", at = @At("HEAD"))
    private static void elysium$first(float hit, PoseStack pose, float held, HumanoidArm arm, ItemStack stack, CallbackInfo ci) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        float partial = held - Mth.floor(held);
        float on = Vaulting.on(p.getId(), partial);
        if (on > 0) pose.mulPose(Axis.XP.rotationDegrees(on * Mth.clamp(Vaulting.pitch(p.getId(), partial) + p.getViewXRot(partial), -80, 10)));
    }

    /** A halberd's sweep, your own view: levelled, once round the player, off to the left and back in from the right. */
    @Inject(method = "firstPersonAttack", at = @At("HEAD"), cancellable = true)
    private static void elysium$sweep(float swing, PoseStack pose, int side, HumanoidArm arm, CallbackInfo ci) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || swing <= 0 || !Spears.halberd(p.getMainHandItem())) return;
        if (!Sweeping.on(p.getId())) {
            // its stab has weight: drawn back, then thrown further forward than a spear, and slow to come back
            float draw = Mth.sin(Mth.clamp(swing / 0.12F, 0, 1) * Mth.PI), drive = Mth.clamp((swing - 0.08F) / 0.1F, 0, 1) * Mth.clamp((1 - swing) / 0.5F, 0, 1);
            pose.translate(-side * 0.12F * drive, 0.05F * drive, 0.25F * draw - 0.55F * drive);
            return;
        }
        float level = Sweeping.level(swing);
        // from where the game puts the hand, back to the eye, and round it
        pose.translate(-side * 0.56F, 0.52F, 0.72F);
        pose.mulPose(Axis.YP.rotationDegrees(Sweeping.turn(swing)));
        pose.translate(side * 0.56F, -0.52F + 0.3F * level, -0.72F);
        pose.mulPose(Axis.XP.rotationDegrees(-66 * level));
        ci.cancel();
    }

    /** The same from outside: the body turns (AvatarRendererMixin), the spear stands straight out from it. */
    @Inject(method = "thirdPersonAttackItem", at = @At("HEAD"), cancellable = true)
    private static void elysium$sweepSeen(ArmedEntityRenderState state, PoseStack pose, CallbackInfo ci) {
        if (!(state instanceof AvatarRenderState who) || !Sweeping.on(who)) return;
        pose.rotateAround(Axis.XN.rotationDegrees(80 * Sweeping.level(state.attackTime)), 0, -0.03125F, 0.125F);
        ci.cancel();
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
