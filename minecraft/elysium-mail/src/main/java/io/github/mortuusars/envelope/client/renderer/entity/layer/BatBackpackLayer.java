package io.github.mortuusars.envelope.client.renderer.entity.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.client.model.BatBackpackModel;
import io.github.mortuusars.envelope.client.model.CourierBatModel;
import io.github.mortuusars.envelope.client.renderer.entity.state.CourierBatRenderState;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

public class BatBackpackLayer extends RenderLayer<CourierBatRenderState, CourierBatModel> {
    public static final ModelLayerLocation MODEL_LAYER = new ModelLayerLocation(Envelope.resource("bat_backpack"), "main");

    protected final BatBackpackModel model;

    public BatBackpackLayer(RenderLayerParent<CourierBatRenderState, CourierBatModel> renderer, ModelPart root) {
        super(renderer);
        model = new BatBackpackModel(root);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, CourierBatRenderState state, float yRot, float xRot) {
        if (!state.hasMail) {
            return;
        }
        poseStack.pushPose();
        getParentModel().root().getChild("body").translateAndRotate(poseStack);
        coloredCutoutModelCopyLayerRender(model, BatBackpackModel.TEXTURE, poseStack, collector, light, state, -1, 1);
        poseStack.popPose();
    }
}
