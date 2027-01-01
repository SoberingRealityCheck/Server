package dev.elysium.wings.mixin;

import dev.elysium.wings.client.Flight;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No walking in the air: the legs hang and trail, and a hand with nothing to do floats a little out from the side. */
@Mixin(value = HumanoidModel.class, priority = 1400)
public class HoverPoseMixin {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void elysium$hover(HumanoidRenderState state, CallbackInfo ci) {
        Flight.Frame f = Flight.of(state);
        if (f == null || f.hover() < 0.01F) return;
        float much = f.hover(), drift = f.sway() * 0.06F;
        elysium$leg(rightLeg, much, 0.12F + f.trail() * 0.35F + drift, 0.05F);
        elysium$leg(leftLeg, much, 0.3F + f.trail() * 0.5F - drift, -0.05F);
        head.xRot -= f.lean() * 0.85F * much;           // the eyes stay on the way ahead
        elysium$arm(state, HumanoidArm.RIGHT, rightArm, state.rightArmPose, f, much, 1);
        elysium$arm(state, HumanoidArm.LEFT, leftArm, state.leftArmPose, f, much, -1);
    }

    private static void elysium$leg(ModelPart leg, float much, float back, float out) {
        leg.xRot = Mth.lerp(much, leg.xRot, back);
        leg.yRot = Mth.lerp(much, leg.yRot, 0);
        leg.zRot = Mth.lerp(much, leg.zRot, out);
    }

    private static void elysium$arm(HumanoidRenderState state, HumanoidArm side, ModelPart arm, HumanoidModel.ArmPose pose, Flight.Frame f, float much, int sign) {
        boolean busy = state.attackTime > 0 && state.attackArm == side
                || pose != HumanoidModel.ArmPose.EMPTY && pose != HumanoidModel.ArmPose.ITEM;
        if (busy) return;
        float held = pose == HumanoidModel.ArmPose.ITEM ? -0.25F : 0;
        arm.xRot = Mth.lerp(much, arm.xRot, held + f.trail() * 0.45F + sign * f.sway() * 0.04F);
        arm.yRot = Mth.lerp(much, arm.yRot, 0);
        arm.zRot = Mth.lerp(much, arm.zRot, sign * (0.2F + f.trail() * 0.1F));
    }
}
