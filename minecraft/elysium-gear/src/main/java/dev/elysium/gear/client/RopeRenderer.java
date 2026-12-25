package dev.elysium.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.gear.ElysiumGear;
import dev.elysium.gear.GrappleHook;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** A cord from the anchor back to the player's hip. */
public class RopeRenderer extends EntityRenderer<GrappleHook, RopeRenderer.State> {
    public static class State extends EntityRenderState { float yRot, xRot, start, length; }

    private static final RenderType ROPE = RenderTypes.entitySolid(ElysiumGear.id("textures/entity/rope.png"));
    private final Model.Simple model;

    public RopeRenderer(EntityRendererProvider.Context context) {
        super(context);
        MeshDefinition mesh = new MeshDefinition();
        // one block long, one pixel square, starting at the anchor
        mesh.getRoot().addOrReplaceChild("cord", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, -0.5F, 0, 1, 1, 16),
                PartPose.ZERO);
        model = new Model.Simple(LayerDefinition.create(mesh, 64, 32).bakeRoot(), id -> ROPE);
    }

    @Override public State createRenderState() { return new State(); }

    /** The cord reaches far outside the anchor's own box. */
    @Override public boolean shouldRender(GrappleHook hook, Frustum frustum, double x, double y, double z) { return true; }

    @Override
    public void extractRenderState(GrappleHook hook, State s, float partial) {
        super.extractRenderState(hook, s, partial);
        Player p = hook.owner();
        s.length = 0;
        if (p == null) return;
        Vec3 to = p.getPosition(partial).add(0, p.getBbHeight() * 0.5, 0).subtract(hook.getPosition(partial));
        // the hook flies out before it bites: draw the cord paying out from the player
        float out = Math.min(1, (hook.tickCount + partial) / GrappleHook.TRAVEL);
        s.start = (1 - out) * (float) to.length();
        s.length = out * (float) to.length();
        s.yRot = (float) Math.toDegrees(Math.atan2(to.x, to.z));
        s.xRot = (float) Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.length <= 0) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(s.yRot));
        pose.mulPose(Axis.XP.rotationDegrees(-s.xRot));
        pose.translate(0, 0, s.start);
        // the claw at the far end
        pose.pushPose();
        pose.scale(3.5F, 3.5F, 0.2F);
        out.submitModel(model, net.minecraft.util.Unit.INSTANCE, pose, ROPE, s.lightCoords, OverlayTexture.NO_OVERLAY, 0, null);
        pose.popPose();
        pose.scale(1.1F, 1.1F, s.length);
        out.submitModel(model, net.minecraft.util.Unit.INSTANCE, pose, ROPE, s.lightCoords, OverlayTexture.NO_OVERLAY, 0, null);
        pose.popPose();
    }
}
