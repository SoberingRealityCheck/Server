package dev.elysium.pottery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.pottery.WheelEntity;
import dev.elysium.pottery.clay.Pot;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;

/** The parts of the wheel that turn: a stone to kick, its post, the head, and the clay on it. */
public final class WheelRenderer implements BlockEntityRenderer<WheelEntity, WheelRenderer.State> {
    /** Top of the wheel head, in pixels. */
    static final float HEAD = 12;
    private static final RenderType STONE = of("smooth_stone"), WOOD = of("stripped_spruce_log"), TOP = of("stripped_spruce_log_top");
    private static RenderType of(String block) { return RenderTypes.entityCutoutCull(Identifier.withDefaultNamespace("textures/block/" + block + ".png")); }

    public static final class State extends BlockEntityRenderState { PotSkin skin; float angle; }

    public WheelRenderer(BlockEntityRendererProvider.Context c) {}

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(WheelEntity e, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(e, s, partial, camera, cracks);
        Pot pot = e.hands != null ? e.hands : e.pot();
        s.skin = pot == null ? null : PotSkin.of(pot);
        long now = Util.getNanos();
        float step = e.drawn == 0 ? 0 : Math.min(.1f, (now - e.drawn) / 1e9f);
        e.drawn = now;
        float want = e.hands != null ? e.foot * 360 : e.turning() ? 540 : 0;
        boolean turning = want > 0;
        e.speed += (want - e.speed) * Math.min(1, step * (turning ? 2.5f : e.hands != null ? 4 : .7f));
        if (e.speed < 2) e.speed = 0;
        e.angle = (e.angle + e.speed * step) % 360;
        s.angle = e.angle;
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector to, CameraRenderState camera) {
        pose.pushPose();
        pose.translate(.5f, 0, .5f);
        pose.mulPose(Axis.YP.rotationDegrees(-s.angle));
        int light = s.lightCoords;
        to.submitCustomGeometry(pose, STONE, (at, v) -> Turned.disc(at, v, 6, 1, 3.5f, -1, light));
        to.submitCustomGeometry(pose, WOOD, (at, v) -> Turned.disc(at, v, 1, 3.5f, HEAD - 1, -1, light));
        to.submitCustomGeometry(pose, TOP, (at, v) -> Turned.disc(at, v, 5.5f, HEAD - 1, HEAD, -1, light));
        if (s.skin != null) {
            pose.translate(0, HEAD / 16, 0);
            s.skin.submit(pose, to, light, OverlayTexture.NO_OVERLAY, -1, null, true, null, true);
        }
        pose.popPose();
    }
}
