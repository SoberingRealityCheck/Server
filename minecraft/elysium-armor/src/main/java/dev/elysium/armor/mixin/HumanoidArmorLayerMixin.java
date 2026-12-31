package dev.elysium.armor.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.armor.ArmorDraw;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Armor with a shape of ours is drawn by us; all other armor, and all armor on babies, as before. */
@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin<S extends HumanoidRenderState, M extends HumanoidModel<S>> extends RenderLayer<S, M> {
    private HumanoidArmorLayerMixin(RenderLayerParent<S, M> parent) { super(parent); }

    @Inject(method = "renderArmorPiece", at = @At("HEAD"), cancellable = true)
    private void elysium$shape(PoseStack stack, SubmitNodeCollector out, ItemStack item, EquipmentSlot slot, int light, S state, CallbackInfo ci) {
        if (!state.isBaby && ArmorDraw.submit(stack, out, item, slot, light, getParentModel(), state)) ci.cancel();
    }
}
