package dev.elysium.radio.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zurrtum.create.client.AllPartialModels;
import com.zurrtum.create.client.catnip.render.CachedBuffers;
import com.zurrtum.create.client.content.kinetics.base.KineticBlockEntityRenderer;
import com.zurrtum.create.client.content.kinetics.base.SingleKineticRenderState;
import com.zurrtum.create.client.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import dev.elysium.radio.Transmitter;
import dev.elysium.radio.TransmitterEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The stub of shaft that turns in its back. */
final class TransmitterRenderer implements BlockEntityRenderer<TransmitterEntity, SingleKineticRenderState> {
    TransmitterRenderer(BlockEntityRendererProvider.Context context) {}

    @Override public SingleKineticRenderState createRenderState() { return new SingleKineticRenderState(); }

    @Override public void extractRenderState(TransmitterEntity set, SingleKineticRenderState state, float part, Vec3 camera, CrumblingOverlay cracks) {
        Level level = SmartBlockEntityRenderer.extractBase(set, state, cracks);
        Direction back = set.getBlockState().getValue(Transmitter.HORIZONTAL_FACING).getOpposite();
        state.model = CachedBuffers.partialFacing(AllPartialModels.SHAFT_HALF, set.getBlockState(), back).cardinalLighting(SmartBlockEntityRenderer.getCardinalLighting(level))
                .light(level == null ? 15728880 : LightCoordsUtil.getLightCoords(level, state.blockPos.relative(back))).color(KineticBlockEntityRenderer.getTintColor(set)).extractRenderState();
        state.angle = KineticBlockEntityRenderer.getRotateAngleWithoutBeOffset(back.getAxis(), set, state, level);
    }

    @Override public void submit(SingleKineticRenderState state, PoseStack pose, SubmitNodeCollector queue, CameraRenderState camera) { state.submit(pose, queue); }
}
