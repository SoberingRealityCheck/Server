package dev.elysium.robots.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.robots.ElysiumRobots;
import dev.elysium.robots.Mark;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Vector3f;

/** Where something will come down: a dashed ring as wide as the blow, and another that closes on the middle as it lands. */
class MarkRenderer extends EntityRenderer<Mark, MarkRenderer.State> {
    private static final RenderType SKIN = RenderTypes.entityTranslucentEmissive(ElysiumRobots.id("textures/entity/light.png"));

    static class State extends EntityRenderState { float wide, run; }

    MarkRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Mark e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.wide = e.wide();
        s.run = e.run(partial);
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (Beam.shadows()) return;
        out.submitCustomGeometry(pose, SKIN, (at, to) -> {
            int n = 48, alpha = 120 + (int) (110 * s.run);
            float near = s.wide * (1 - s.run);
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * i / n, b = Math.PI * 2 * (i + 1) / n;
                if (i % 4 != 3) ring(at, to, a, b, s.wide - 0.16f, s.wide, alpha << 24 | 0xFF4A24, 0);
                if (near > 0.1f) ring(at, to, a, b, near - 0.08f, near, alpha << 24 | 0xFFA040, 0.01f);
            }
        });
    }

    private static void ring(PoseStack.Pose at, com.mojang.blaze3d.vertex.VertexConsumer to, double a, double b, float in, float wide, int color, float y) {
        Vector3f[] v = {on(a, in, y), on(b, in, y), on(b, wide, y), on(a, wide, y)};
        for (int i = 0; i < 4; i++) Field.vertex(at, to, v[i], color);
        for (int i = 3; i >= 0; i--) Field.vertex(at, to, v[i], color);
    }

    private static Vector3f on(double a, float r, float y) { return new Vector3f((float) Math.cos(a) * r, y, (float) Math.sin(a) * r); }
}
