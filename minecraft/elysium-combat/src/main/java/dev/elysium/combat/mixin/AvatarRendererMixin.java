package dev.elysium.combat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.combat.client.Sweeping;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sweeping a halberd, the whole player turns once round with it. */
@Mixin(AvatarRenderer.class)
public class AvatarRendererMixin {
    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"))
    private void elysium$turn(AvatarRenderState state, PoseStack pose, float body, float scale, CallbackInfo ci) {
        if (Sweeping.on(state)) pose.mulPose(Axis.YP.rotationDegrees(Sweeping.turn(state.attackTime)));
    }
}
