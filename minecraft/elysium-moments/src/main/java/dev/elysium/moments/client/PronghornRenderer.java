package dev.elysium.moments.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.moments.ElysiumMoments;
import dev.elysium.moments.Pronghorn;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

class PronghornRenderer extends MobRenderer<Pronghorn, PronghornRenderer.State, PronghornRenderer.Model> {
    private static final Identifier COAT = ElysiumMoments.id("textures/entity/pronghorn.png");

    static class State extends LivingEntityRenderState { float down, flare, run, build, horn; int tint; }

    static class Model extends Beast<State> {
        private final ModelPart flare;
        private final ModelPart[] horns;

        Model(Geo geo) {
            super(geo);
            flare = geo.part("flare");
            horns = new ModelPart[]{geo.part("left_horn"), geo.part("right_horn")};
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            step(s.walkAnimationPos * 0.8f, Math.min(1, s.walkAnimationSpeed), s.run);
            look(s, 1 - s.down);
            // Head in the grass, tearing a little at it.
            neck.xRot += s.down * (1.42f + Mth.sin(s.ageInTicks * 0.31f) * 0.05f);
            head.xRot += s.down * (0.1f + Mth.sin(s.ageInTicks * 0.31f + 1) * 0.1f);
            neck.xRot -= (s.flare - s.run) * 0.14f;                       // up and staring
            flare.visible = s.flare > 0.05f;
            flare.xScale = flare.yScale = Math.max(0.05f, s.flare);
            tail.xRot += s.flare * 1.1f;
            for (ModelPart h : horns) h.xScale = h.yScale = h.zScale = s.horn;
        }
    }

    PronghornRenderer(EntityRendererProvider.Context context) { super(context, new Model(new Geo("pronghorn")), 0.45f); }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Pronghorn e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.down = e.down(partial);
        s.flare = e.flare(partial);
        s.run = e.run(partial);
        // Bucks and does, large and small, a shade apart: from the animal's own id.
        long id = e.getUUID().getLeastSignificantBits();
        boolean buck = (id & 3) == 0;
        s.build = (buck ? 1.0f : 0.88f) + (id >> 4 & 31) / 31f * 0.1f;
        s.horn = buck ? 1 : 0.34f + (id >> 10 & 15) / 15f * 0.16f;
        float shade = 0.9f + (id >> 16 & 31) / 31f * 0.1f;
        s.tint = ARGB.colorFromFloat(1, shade, shade * (0.98f + (id >> 22 & 15) / 15f * 0.02f), shade * 0.98f);
    }

    @Override protected int getModelTint(State s) { return s.tint; }
    @Override protected void scale(State s, PoseStack pose) { pose.scale(s.build, s.build, s.build); }
    @Override public Identifier getTextureLocation(State s) { return COAT; }
}
