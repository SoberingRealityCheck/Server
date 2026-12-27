package dev.elysium.moments.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.moments.Elk;
import dev.elysium.moments.ElysiumMoments;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

class ElkRenderer extends MobRenderer<Elk, ElkRenderer.State, ElkRenderer.Model> {
    private static final Identifier COAT = ElysiumMoments.id("textures/entity/elk.png");

    static class State extends LivingEntityRenderState { float raise, lower, build; }

    static class Model extends Beast<State> {
        private final ModelPart jaw;
        private final ModelPart[] ears;

        Model(Geo geo) {
            super(geo);
            jaw = geo.part("jaw");
            ears = new ModelPart[]{geo.part("left_ear"), geo.part("right_ear")};
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float calm = 1 - Math.max(s.raise, s.lower);
            step(s.walkAnimationPos, Math.min(1, s.walkAnimationSpeed), Mth.clamp((s.walkAnimationSpeed - 0.75f) * 4, 0, 1) * calm);
            look(s, calm);
            body.y += Mth.sin(s.ageInTicks * 0.07f) * 0.12f;
            // Bugling: neck out and up, muzzle to the sky, antlers laid along the back, the throat shaking.
            float shake = Mth.sin(s.ageInTicks * 1.9f) * 0.02f * s.raise;
            neck.xRot += (0.34f + shake) * s.raise;
            head.xRot -= 0.82f * s.raise;
            jaw.xRot += (0.42f + shake * 3) * s.raise;
            // Fighting: head down and in, antlers forward, the body behind it pushing.
            float push = Mth.sin(s.ageInTicks * 0.23f) * 0.07f;
            neck.xRot += (0.82f + push) * s.lower;
            head.xRot += (0.62f - push) * s.lower;
            head.zRot += Mth.sin(s.ageInTicks * 0.17f) * 0.13f * s.lower;
            body.xRot += 0.06f * s.lower;
            for (int i = 0; i < 2; i++) ears[i].yRot += (i == 0 ? -1 : 1) * (0.6f * Math.max(s.raise, s.lower) + (Mth.sin(s.ageInTicks * 0.05f + i * 2) > 0.95f ? 0.35f : 0));
            tail.xRot += Mth.sin(s.ageInTicks * 0.11f) * 0.08f;
        }
    }

    ElkRenderer(EntityRendererProvider.Context context) { super(context, new Model(new Geo("elk")), 0.8f); }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Elk e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.raise = e.raise(partial);
        s.lower = e.lower(partial);
        s.build = 0.96f + (e.getUUID().getLeastSignificantBits() & 63) / 63f * 0.12f;      // no two bulls the same size
    }

    @Override protected void scale(State s, PoseStack pose) { pose.scale(s.build, s.build, s.build); }
    @Override public Identifier getTextureLocation(State s) { return COAT; }
}
