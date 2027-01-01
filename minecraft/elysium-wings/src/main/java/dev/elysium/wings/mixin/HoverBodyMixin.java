package dev.elysium.wings.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.wings.client.Flight;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tips a hovering body the way it is going, about the shoulders it hangs from. */
@Mixin(AvatarRenderer.class)
public class HoverBodyMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void elysium$read(Avatar avatar, AvatarRenderState state, float partial, CallbackInfo ci) {
        ((FabricRenderState) state).setData(Flight.KEY, Flight.read(avatar, partial));
    }

    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"))
    private void elysium$tip(AvatarRenderState state, PoseStack stack, float bodyRot, float scale, CallbackInfo ci) {
        Flight.Frame f = Flight.of(state);
        if (f == null || f.hover() < 0.01F) return;
        float shoulders = 1.4F * scale;
        stack.translate(0, shoulders + f.bob() * scale, 0);
        stack.mulPose(Axis.ZP.rotation(-f.bank()));
        stack.mulPose(Axis.XP.rotation(-f.lean()));
        stack.translate(0, -shoulders, 0);
    }
}
