package dev.elysium.striders.mixin.client;

import dev.elysium.striders.Giant;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Somebody on the chains climbs, facing the animal; they don't sit in the air. */
@Mixin(HumanoidMobRenderer.class)
abstract class ClimbPoseMixin {
    @Inject(method = "extractHumanoidRenderState", at = @At("TAIL"))
    private static void elysium$climb(LivingEntity e, HumanoidRenderState s, float partial, ItemModelResolver items, CallbackInfo ci) {
        if (!(e.getVehicle() instanceof LivingEntity animal) || !(animal instanceof Giant g)) return;
        float t = g.elysium$climbed(partial);
        if (t >= 0.9f) return;
        s.isPassenger = false;
        s.walkAnimationPos = t * 22;
        s.walkAnimationSpeed = 0.9f;
        s.bodyRot = (float) (Mth.atan2(animal.getZ() - e.getZ(), animal.getX() - e.getX()) * Mth.RAD_TO_DEG) - 90;
        s.yRot = 0;
        s.xRot = -35;
    }
}
