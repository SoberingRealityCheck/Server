package dev.elysium.sentry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.sentry.ElysiumSentry;
import dev.elysium.sentry.Slug;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** A glowing tracer: a thin lit bar along the direction of flight. */
public class SlugRenderer extends EntityRenderer<Slug, SlugRenderer.State> {
    public static class State extends EntityRenderState { float yRot, xRot, width; }

    // Not eyes(): it writes no depth, and Illuminate never draws it. The opaque beacon beam type glows with and
    // without shaders. Its shader has no cutout, so the texture must stay fully opaque.
    private static final RenderType TRACER = RenderTypes.beaconBeam(ElysiumSentry.id("textures/entity/slug.png"), false);
    private final Model.Simple model;
    /** Up close, in blocks. The model's bar is one pixel square. */
    private static final float WIDTH = 0.025f;

    public SlugRenderer(EntityRendererProvider.Context context) {
        super(context);
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("bar", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5f, -0.5f, -8, 1, 1, 16),
                PartPose.ZERO);
        model = new Model.Simple(LayerDefinition.create(mesh, 32, 16).bakeRoot(), id -> TRACER);
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Slug slug, State s, float partial) {
        super.extractRenderState(slug, s, partial);
        s.yRot = slug.getYRot(partial);
        s.xRot = slug.getXRot(partial);
        // a thin streak, swollen just enough with distance that far ones don't drop below a couple of screen pixels
        s.width = (float) Math.max(WIDTH, Math.sqrt(s.distanceToCameraSq) * 0.003);
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (ShaderShadows.drawing()) return;           // light doesn't cast a shadow
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(s.yRot));
        pose.mulPose(Axis.XP.rotationDegrees(-s.xRot));
        pose.scale(s.width * 16, s.width * 16, 1);
        out.submitModel(model, net.minecraft.util.Unit.INSTANCE, pose, TRACER, 0xF000F0, OverlayTexture.NO_OVERLAY, 0, null);
        pose.popPose();
    }
}
