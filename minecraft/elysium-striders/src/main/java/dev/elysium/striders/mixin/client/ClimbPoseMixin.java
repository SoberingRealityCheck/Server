package dev.elysium.striders.mixin.client;

import dev.elysium.striders.Giant;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Somebody on the chains climbs; they don't sit in the air. */
@Mixin(LivingEntityRenderer.class)
abstract class ClimbPoseMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
    private void elysium$climb(LivingEntity e, LivingEntityRenderState s, float partial, CallbackInfo ci) {
        if (!(e.getVehicle() instanceof Giant g) || !(s instanceof HumanoidRenderState h)) return;
        float t = g.elysium$climbed(partial);
        if (t >= 0.9f) return;
        h.isPassenger = false;
        h.walkAnimationPos = t * 22;
        h.walkAnimationSpeed = 0.9f;
    }
}
