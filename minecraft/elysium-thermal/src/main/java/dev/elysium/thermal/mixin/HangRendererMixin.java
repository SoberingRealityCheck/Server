package dev.elysium.thermal.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.thermal.client.Hang;
import dev.elysium.thermal.client.Hanging;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Swings the whole body, glider and all, about the hands. */
@Mixin(AvatarRenderer.class)
public class HangRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void elysium$read(Avatar avatar, AvatarRenderState state, float partial, CallbackInfo ci) {
        ((Hanging) state).elysium$hang(avatar instanceof Player p ? Hang.pose(p, partial, state.ageInTicks) : null);
    }

    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"))
    private void elysium$swing(AvatarRenderState state, PoseStack stack, float bodyRot, float scale, CallbackInfo ci) {
        Hang.Pose h = ((Hanging) state).elysium$hang();
        if (h == null) return;
        float grip = 1.9F * scale;
        stack.translate(0, grip, 0);
        stack.mulPose(Axis.ZP.rotation(-h.bank()));
        stack.mulPose(Axis.XP.rotation(-h.lean()));
        stack.translate(0, -grip, 0);
    }
}
