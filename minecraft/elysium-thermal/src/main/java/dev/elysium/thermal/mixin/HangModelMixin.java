package dev.elysium.thermal.mixin;

import dev.elysium.thermal.client.Hang;
import dev.elysium.thermal.client.Hanging;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No walking in the air. Runs after Reliable Gliders has raised the gripping arm (hence the late priority). */
@Mixin(value = HumanoidModel.class, priority = 1500)
public class HangModelMixin {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void elysium$hang(HumanoidRenderState state, CallbackInfo ci) {
        if (!(state instanceof Hanging hanging) || hanging.elysium$hang() == null) return;
        Hang.Pose h = hanging.elysium$hang();
        // legs trail behind with speed and drift apart and together, never in step
        float kick = h.sway() * (0.05F + h.trail() * 0.08F);
        rightLeg.xRot = 0.08F + h.trail() * 0.5F + kick;
        leftLeg.xRot = 0.16F + h.trail() * 0.6F - kick * 0.7F;
        rightLeg.yRot = leftLeg.yRot = 0;
        rightLeg.zRot = 0.03F + h.bank() * 0.3F;
        leftLeg.zRot = -0.03F + h.bank() * 0.3F;
        // keep the eyes on where you are going while the body tips over
        head.xRot -= h.lean() * 0.8F;
        elysium$arm(rightArm, state, HumanoidArm.RIGHT, state.rightArmPose, h);
        elysium$arm(leftArm, state, HumanoidArm.LEFT, state.leftArmPose, h);
    }

    /** A hand with nothing to do is on the glider. A full one hangs quietly, unless it is busy using what it holds. */
    private void elysium$arm(ModelPart arm, HumanoidRenderState state, HumanoidArm side, HumanoidModel.ArmPose pose, Hang.Pose h) {
        boolean right = side == HumanoidArm.RIGHT;
        boolean empty = (right ? state.rightHandItemStack : state.leftHandItemStack).isEmpty();
        boolean raised = arm.xRot < -2.5F || arm.xRot > 2.5F;
        boolean busy = state.attackTime > 0 && state.attackArm == side
                || pose != HumanoidModel.ArmPose.EMPTY && pose != HumanoidModel.ArmPose.ITEM;
        if (raised || busy) return;
        if (empty) {
            arm.xRot = (float) Math.PI;
            arm.yRot = arm.zRot = 0;
        } else {
            arm.xRot = 0.1F + h.trail() * 0.35F + h.sway() * 0.04F;
            arm.yRot = 0;
            arm.zRot = (right ? 1 : -1) * 0.14F;
        }
    }
}
