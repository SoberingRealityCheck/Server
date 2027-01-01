package dev.elysium.pottery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.pottery.FireboxBlock;
import dev.elysium.pottery.SpyEntity;
import dev.elysium.pottery.clay.Heat;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** The light of the fire in a spy hole: on the bricks around it and, like hot air, over what is seen through it. */
public final class SpyRenderer implements BlockEntityRenderer<SpyEntity, SpyRenderer.State> {
    private static final Identifier WHITE = Identifier.withDefaultNamespace("textures/block/white_concrete.png");
    private static final RenderType BRICK = FireboxRenderer.of("bricks"), HAZE = RenderTypes.entityTranslucent(WHITE);
    public static final class State extends BlockEntityRenderState { float heat, turn; boolean open; }

    public SpyRenderer(BlockEntityRendererProvider.Context c) {}
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(SpyEntity e, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(e, s, partial, camera, cracks);
        e.shown = FireboxRenderer.ease(e.shown, e.heat, e.heat > e.shown ? 15 : 60);
        s.heat = e.shown;
        s.open = e.getBlockState().getValue(BlockStateProperties.OPEN);
        s.turn = -e.getBlockState().getValue(FireboxBlock.FACING).toYRot() + 180;
    }
    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector to, CameraRenderState camera) {
        if (s.heat < .03f) return;
        pose.pushPose();
        pose.translate(.5f, 0, .5f);
        pose.mulPose(Axis.YP.rotationDegrees(s.turn));
        pose.translate(-.5f, 0, -.5f);
        int hot = Heat.color(s.heat), bright = LightCoordsUtil.pack(15, 15), wall = 0xFF000000 | Heat.mix(0xFFFFFF, hot, .85f);
        if (s.open) {
            to.submitCustomGeometry(pose, BRICK, (at, v) -> Turned.tube(at, v, 5.02f, 5.02f, 10.98f, 10.98f, .6f, 15.9f, wall, bright));
            to.submitCustomGeometry(pose, HAZE, (at, v) -> Turned.face(at, v, 5, 5, 11, 11, 15.4f, (int) (70 + 90 * s.heat) << 24 | hot, bright));
        } else to.submitCustomGeometry(pose, HAZE, (at, v) -> {                       // a line of light round the plug
            int c = (int) (230 * Math.min(1, s.heat * 2)) << 24 | hot;
            Turned.face(at, v, 5, 5, 11, 5.35f, .3f, c, bright); Turned.face(at, v, 5, 10.65f, 11, 11, .3f, c, bright);
            Turned.face(at, v, 5, 5.35f, 5.35f, 10.65f, .3f, c, bright); Turned.face(at, v, 10.65f, 5.35f, 11, 10.65f, .3f, c, bright);
        });
        pose.popPose();
    }
}
