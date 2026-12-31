package dev.elysium.gear.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.gear.client.Lean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Wall runners lean from the feet, before the body is turned to face its way. */
@Mixin(AvatarRenderer.class)
public class LeanBodyMixin {
    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("HEAD"))
    private void elysium$lean(AvatarRenderState state, PoseStack pose, float bodyRot, float scale, CallbackInfo info) {
        Vector2f lean = Lean.of(state.id, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true));
        float much = lean == null ? 0 : lean.length();
        if (much > 0.01F) pose.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(Lean.BODY * much), lean.y / much, 0, -lean.x / much));
    }
}
