package dev.elysium.sentry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.sentry.Slug;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/** A laser bolt: a short bright dash, so it reads apart from the long aiming beam. */
public class SlugRenderer extends EntityRenderer<Slug, SlugRenderer.State> {
    public static class State extends EntityRenderState {
        float yRot, xRot, width;
        boolean spent;
    }

    /** In blocks: how long a bolt is, and how thick its core is up close. */
    private static final float LENGTH = 0.45f, WIDTH = 0.03f;
    private final Laser laser = new Laser();

    public SlugRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Slug slug, State s, float partial) {
        super.extractRenderState(slug, s, partial);
        s.yRot = slug.getYRot(partial);
        s.xRot = slug.getXRot(partial);
        s.spent = slug.spent();
        // swollen just enough with distance that far ones don't drop below a couple of screen pixels
        s.width = (float) Math.max(WIDTH, Math.sqrt(s.distanceToCameraSq) * 0.002);
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.spent || ShaderShadows.drawing()) return;           // light doesn't cast a shadow
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(s.yRot));
        pose.mulPose(Axis.XP.rotationDegrees(-s.xRot));
        laser.draw(pose, out, -LENGTH / 2, LENGTH, s.width);
        pose.popPose();
    }
}
