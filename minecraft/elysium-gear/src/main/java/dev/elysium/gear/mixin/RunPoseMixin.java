package dev.elysium.gear.mixin;

import dev.elysium.gear.client.Lean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Vector2f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Running on a wall: the near hand is up against it and the feet step along it. Angles are radians, eased in with the lean. */
@Mixin(value = HumanoidModel.class, priority = 1400)
public class RunPoseMixin {
    /** The legs' swing to the wall; the foot coming forward lifts off it by LIFT. The far leg reaches a little more. */
    private static final float FEET = 0.42F, LIFT = 0.3F, FAR = 0.14F;
    /** The near arm: out and up, ahead of the shoulder, giving a little with each stride. */
    private static final float OUT = 1.85F, AHEAD = -0.45F, GIVE = 0.12F;
    /** The far arm held out for balance, and the head kept nearer level than the body. */
    private static final float BALANCE = 0.35F, LEVEL = 0.22F;

    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void elysium$run(HumanoidRenderState state, CallbackInfo ci) {
        if (!(state instanceof AvatarRenderState runner)) return;
        Vector2f lean = Lean.of(runner.id, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true));
        if (lean == null) return;
        // how squarely the wall is on the body's right (positive) or left
        double yaw = Math.toRadians(state.bodyRot);
        float wall = (float) (Math.cos(yaw) * lean.x + Math.sin(yaw) * lean.y), much = Math.min(1, Math.abs(wall));
        if (much < 0.02F) return;
        int side = wall > 0 ? 1 : -1;
        float stride = state.walkAnimationPos * 0.6662F;

        elysium$step(rightLeg, side, much, stride, side > 0);
        elysium$step(leftLeg, side, much, stride + Mth.PI, side < 0);
        head.zRot -= side * LEVEL * much;
        ModelPart near = side > 0 ? rightArm : leftArm, far = side > 0 ? leftArm : rightArm;
        if (elysium$free(state, side > 0 ? HumanoidArm.RIGHT : HumanoidArm.LEFT)) {
            near.xRot = Mth.lerp(much, near.xRot, AHEAD + Mth.sin(stride * 2) * GIVE);
            near.yRot = Mth.lerp(much, near.yRot, 0);
            near.zRot = Mth.lerp(much, near.zRot, side * OUT);
        }
        if (elysium$free(state, side > 0 ? HumanoidArm.LEFT : HumanoidArm.RIGHT)) far.zRot -= side * BALANCE * much;
    }

    private static void elysium$step(ModelPart leg, int side, float much, float stride, boolean near) {
        float forward = Math.max(0, Mth.sin(stride));               // the leg swings back while this is zero: that foot is on the wall
        leg.zRot += side * much * (FEET + (near ? 0 : FAR) - LIFT * forward);
    }

    /** Not swinging, aiming, eating or blocking with this hand. */
    private static boolean elysium$free(HumanoidRenderState state, HumanoidArm arm) {
        HumanoidModel.ArmPose pose = arm == HumanoidArm.RIGHT ? state.rightArmPose : state.leftArmPose;
        return !(state.attackTime > 0 && state.attackArm == arm) && (pose == HumanoidModel.ArmPose.EMPTY || pose == HumanoidModel.ArmPose.ITEM);
    }
}
