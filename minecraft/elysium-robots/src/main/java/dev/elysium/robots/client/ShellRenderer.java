package dev.elysium.robots.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.robots.Shell;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;

/** A slug of light with a tail, fat enough to see coming. */
class ShellRenderer extends EntityRenderer<Shell, ShellRenderer.State> {
    static class State extends net.minecraft.client.renderer.entity.state.EntityRenderState {
        Vec3 way = Vec3.ZERO;
    }

    ShellRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Shell e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.way = e.getDeltaMovement().normalize();
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (Beam.shadows() || s.way.lengthSqr() < 0.5) return;
        Vec3 middle = new Vec3(0, 0.2, 0);
        Beam.draw(pose, out, middle.subtract(s.way.scale(0.2)), middle.add(s.way.scale(0.25)), 0.24f, true);
        Beam.draw(pose, out, middle.subtract(s.way.scale(1.1)), middle.subtract(s.way.scale(0.2)), 0.09f, false);
    }
}
