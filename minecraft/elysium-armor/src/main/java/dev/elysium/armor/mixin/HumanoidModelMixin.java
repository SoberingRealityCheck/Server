package dev.elysium.armor.mixin;

import dev.elysium.armor.ArmorDraw;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shorter steps in a long robe, so that the legs stay inside it. Only the look: speed is untouched. */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin<T extends HumanoidRenderState> {
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void elysium$stride(T state, CallbackInfo ci) {
        if (state.isBaby || state.isPassenger || state.legsEquipment.isEmpty()) return;
        float stride = ArmorDraw.stride(state.legsEquipment);
        rightLeg.xRot *= stride;
        leftLeg.xRot *= stride;
    }
}
