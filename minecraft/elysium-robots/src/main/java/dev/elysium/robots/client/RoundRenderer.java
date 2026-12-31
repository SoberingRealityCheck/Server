package dev.elysium.robots.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.robots.Round;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;

/** A tracer: a short streak of burning metal. */
class RoundRenderer extends EntityRenderer<Round, RoundRenderer.State> {
    static class State extends EntityRenderState { Vec3 way = Vec3.ZERO; }

    RoundRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Round e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.way = e.spent() ? Vec3.ZERO : e.getDeltaMovement().normalize();
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (!Beam.shadows() && s.way.lengthSqr() > 0.5) Beam.tracer(pose, out, s.way.scale(-0.75), s.way.scale(0.1), 0.045f);
    }
}
