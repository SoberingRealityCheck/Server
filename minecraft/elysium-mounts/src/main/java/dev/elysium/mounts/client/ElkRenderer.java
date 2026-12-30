package dev.elysium.mounts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.moments.client.Beast;
import dev.elysium.moments.client.Geo;
import dev.elysium.mounts.Elk;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** The elk of the autumn scenes (elysium-moments), without antlers for cows and with a saddle for whoever wears one. */
final class ElkRenderer extends MobRenderer<Elk, ElkRenderer.State, ElkRenderer.Model> {
    private static final Identifier COAT = Identifier.fromNamespaceAndPath("elysium_moments", "textures/entity/elk.png");

    static final class State extends LivingEntityRenderState { boolean bull, saddled; float build; }

    static final class Model extends Beast<State> {
        private final ModelPart[] ears, antlers;

        Model(Geo geo) {
            super(geo);
            ears = new ModelPart[]{geo.part("left_ear"), geo.part("right_ear")};
            antlers = new ModelPart[]{geo.part("left_antler"), geo.part("right_antler")};
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            for (ModelPart a : antlers) a.visible = s.bull && !s.isBaby;
            step(s.walkAnimationPos, Math.min(1, s.walkAnimationSpeed), Mth.clamp((s.walkAnimationSpeed - 0.75f) * 4, 0, 1));
            look(s, 1);
            body.y += Mth.sin(s.ageInTicks * 0.07f) * 0.12f;
            for (int i = 0; i < 2; i++) ears[i].yRot += Mth.sin(s.ageInTicks * 0.05f + i * 2) > 0.95f ? (i == 0 ? -0.35f : 0.35f) : 0;
            tail.xRot += Mth.sin(s.ageInTicks * 0.11f) * 0.08f;
        }
    }

    ElkRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(new Geo("elk")), 0.8f);
        addLayer(new Tack<>(this, "elk_saddle", s -> s.saddled));
        addLayer(new Tack<>(this, "elk_bags", Tack::bags));
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Elk e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.bull = e.isBull();
        s.saddled = e.isSaddled();
        Bags.note(e, s);
        s.build = e.build();
    }

    @Override protected void scale(State s, PoseStack pose) { float k = s.build * (s.isBaby ? 0.55f : 1); pose.scale(k, k, k); }
    @Override public Identifier getTextureLocation(State s) { return COAT; }
}
