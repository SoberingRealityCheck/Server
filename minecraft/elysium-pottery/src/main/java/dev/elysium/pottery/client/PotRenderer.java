package dev.elysium.pottery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.pottery.PotEntity;
import dev.elysium.pottery.clay.Pot;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class PotRenderer implements BlockEntityRenderer<PotEntity, PotRenderer.State> {
    /** Light from above and a little to one side, as through a window. */
    static final Vector3f LIGHT = new Vector3f(.35f, .8f, .5f).normalize();

    public static final class State extends BlockEntityRenderState {
        PotSkin skin;
        RenderType filling;
        float x, z, turn, share;
        boolean near, inside;
        int tint;
        final Vector3f eye = new Vector3f(), light = new Vector3f();
    }

    public PotRenderer(BlockEntityRendererProvider.Context c) {}

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(PotEntity e, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay cracks) {
        BlockEntityRenderer.super.extractRenderState(e, s, partial, camera, cracks);
        Pot pot = e.hands != null ? e.hands : e.pot();
        s.skin = pot == null ? null : PotSkin.of(pot);
        if (s.skin == null) return;
        s.x = e.x() / 16; s.z = e.z() / 16; s.turn = e.turn();
        if (CloseUp.open instanceof PaintScreen p && p.on(e)) s.turn += p.spin;
        e.shown = FireboxRenderer.ease(e.shown, e.glow(), e.glow() > e.shown ? 15 : 60);
        s.tint = -1;
        if (e.shown > .02f) {
            float g = Math.min(1, e.shown);
            s.tint = 0xFF000000 | dev.elysium.pottery.clay.Heat.mix(0xFFFFFF, dev.elysium.pottery.clay.Heat.color(g), Math.min(1, g * 4));
            s.lightCoords = LightCoordsUtil.pack(Math.max(LightCoordsUtil.block(s.lightCoords), (int) (15 * Math.min(1, g * 2.5f))), LightCoordsUtil.sky(s.lightCoords));
        }
        var at = e.getBlockPos();
        s.eye.set((float) (camera.x - at.getX() - .5 - s.x), (float) (camera.y - at.getY()), (float) (camera.z - at.getZ() - .5 - s.z));
        float far = s.eye.length();
        s.near = far < 12;
        s.inside = far < 24 && s.eye.y > 0;
        s.eye.rotateY((float) -Math.toRadians(s.turn));
        s.light.set(LIGHT).rotateY((float) -Math.toRadians(s.turn));
        var held = e.contents();
        s.filling = s.inside ? Filling.look(held) : null;
        s.share = held.isEmpty() ? 0 : Math.min(1, held.getCount() / (float) Math.max(1, held.getMaxStackSize()));
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector to, CameraRenderState camera) {
        if (s.skin == null) return;
        pose.pushPose();
        pose.translate(.5f + s.x, 0, .5f + s.z);
        pose.mulPose(Axis.YP.rotationDegrees(s.turn));
        s.skin.submit(pose, to, s.lightCoords, OverlayTexture.NO_OVERLAY, s.tint, s.eye, false, s.near ? s.light : null, s.inside);
        Filling.submit(s.skin.pot, s.filling, s.share, pose, to, s.lightCoords);
        pose.popPose();
    }
}
