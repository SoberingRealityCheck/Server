package io.github.mortuusars.envelope.client.renderer.entity.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.mortuusars.envelope.client.model.PigeonModel;
import io.github.mortuusars.envelope.client.renderer.entity.state.PigeonRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** The green glow of a ghost pigeon. */
public class PigeonGhostLayer extends RenderLayer<PigeonRenderState, PigeonModel> {
    public PigeonGhostLayer(RenderLayerParent<PigeonRenderState, PigeonModel> renderer) {
        super(renderer);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, PigeonRenderState state, float yRot, float xRot) {
        if (state.ghost) {
            collector.order(1).submitModel(getParentModel(), state, poseStack, RenderTypes.entityTranslucentEmissive(state.texture),
                  0xF000F0, OverlayTexture.NO_OVERLAY, 0x7F93FF93, null, state.outlineColor, null);
        }
    }
}
