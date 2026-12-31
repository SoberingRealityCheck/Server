package dev.elysium.combat.mixin;

import dev.elysium.combat.client.Sweeping;
import dev.elysium.combat.client.Vaulting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Going over the pole: both hands on it, knees up and forward. Angles in radians. */
@Mixin(value = HumanoidModel.class, priority = 1300)
public class HumanoidModelMixin {
    private static final float ARMS = -110 * Mth.DEG_TO_RAD, IN = 0.42F, LEAD = -1.35F, TRAIL = -0.75F, OUT = -80 * Mth.DEG_TO_RAD;

    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void elysium$vault(HumanoidRenderState state, CallbackInfo ci) {
        if (!(state instanceof AvatarRenderState who)) return;
        float on = Vaulting.on(who.id, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true));
        if (on <= 0) return;
        elysium$to(rightArm, on, ARMS, -0.05F);
        elysium$to(leftArm, on, ARMS + 0.25F, IN);
        rightLeg.xRot = Mth.lerp(on, rightLeg.xRot, LEAD);
        leftLeg.xRot = Mth.lerp(on, leftLeg.xRot, TRAIL);
    }

    /** A halberd held straight out in both hands while the body turns. */
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void elysium$sweep(HumanoidRenderState state, CallbackInfo ci) {
        if (!Sweeping.on(state)) return;
        float on = Sweeping.level(state.attackTime);
        boolean right = state.attackArm == HumanoidArm.RIGHT;
        elysium$to(right ? rightArm : leftArm, on, OUT, 0);
        elysium$to(right ? leftArm : rightArm, on, OUT, right ? 0.6F : -0.6F);
    }

    private static void elysium$to(ModelPart arm, float on, float x, float y) {
        arm.xRot = Mth.lerp(on, arm.xRot, x);
        arm.yRot = Mth.lerp(on, arm.yRot, y);
        arm.zRot = Mth.lerp(on, arm.zRot, 0);
    }
}
