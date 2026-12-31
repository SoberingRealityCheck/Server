package dev.elysium.combat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A spear in a raised arm lies level over the shoulder, point forward. */
@Mixin(HumanoidModel.ArmPose.class)
public class ArmPoseMixin {
    @Inject(method = "animateUseItem", at = @At("HEAD"))
    private void elysium$level(ArmedEntityRenderState state, PoseStack pose, float ticks, HumanoidArm arm, ItemStack item, CallbackInfo ci) {
        if ((Object) this == HumanoidModel.ArmPose.THROW_TRIDENT && item.is(ItemTags.SPEARS)) {
            pose.rotateAround(Axis.XN.rotationDegrees(156), 0, -0.03125F, 0.125F);
        }
    }
}
