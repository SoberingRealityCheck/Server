package dev.elysium.forage.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.birdsandflocks.variant.fabric.mc26_2.bird.SmallBird;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HoldingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** Draws Birds and Flocks' raven in our own shape, with whatever it carries in its bill. */
final class RavenRenderer extends MobRenderer<SmallBird, RavenRenderer.State, RavenModel> {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("elysium_forage", "textures/entity/raven.png");

    static final class State extends HoldingEntityRenderState {
        boolean flying;
        float glide, bank, climb, peck;
        /** 0 to 1, different for every raven, so that a flock does not move as one. */
        float own;
    }

    RavenRenderer(EntityRendererProvider.Context context) {
        super(context, new RavenModel(), 0.2f);
        addLayer(new RenderLayer<State, RavenModel>(this) {
            @Override
            public void submit(PoseStack pose, SubmitNodeCollector out, int light, State state, float yaw, float pitch) {
                if (state.heldItem.isEmpty()) return;
                pose.pushPose();
                getParentModel().toBill(pose);
                pose.mulPose(Axis.XP.rotationDegrees(80));
                pose.scale(0.85f, 0.85f, 0.85f);
                state.heldItem.submit(pose, out, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
                pose.popPose();
            }
        });
    }

    @Override
    public Identifier getTextureLocation(State state) { return TEXTURE; }

    @Override
    public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(SmallBird bird, State state, float partial) {
        super.extractRenderState(bird, state, partial);
        HoldingEntityRenderState.extractHoldingEntityRenderState(bird, state, itemModelResolver);
        state.flying = bird.isFlying();
        state.glide = bird.flightGlide(partial);
        state.bank = bird.flightBank(partial);
        state.climb = bird.flightPitch(partial);
        state.peck = bird.groundPeck(partial);
        state.own = (bird.getUUID().getLeastSignificantBits() & 255) / 256f;
    }

    @Override
    protected void scale(State state, PoseStack pose) {
        float size = model.scale * (0.94f + 0.12f * state.own);
        pose.scale(size, size, size);
    }
}
