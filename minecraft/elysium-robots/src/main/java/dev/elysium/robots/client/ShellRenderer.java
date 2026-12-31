package dev.elysium.robots.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.robots.ElysiumRobots;
import dev.elysium.robots.Shell;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** A mortar bomb, tumbling as it goes over. */
class ShellRenderer extends EntityRenderer<Shell, ShellRenderer.State> {
    private static final RenderType SKIN = RenderTypes.entityCutout(ElysiumRobots.id("textures/entity/walker_0.png"));
    private static final Shape SHAPE = Shape.load("walker");

    static class State extends net.minecraft.client.renderer.entity.state.EntityRenderState { Vec3 way = Vec3.ZERO; }

    ShellRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(Shell e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.way = e.getDeltaMovement().normalize();
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.way.lengthSqr() < 0.5) return;
        Vec3 middle = new Vec3(0, 0.2, 0);
        Matrix4f m = MachineRenderer.between(middle, middle.add(s.way), new Vec3(0, 1, 0.01), 1).rotateX((float) Math.sin(s.ageInTicks * 0.5f) * 0.4f).scale(1.5f);
        out.submitCustomGeometry(pose, SKIN, (at, to) -> SHAPE.draw("bomb", m, at, to, -1, s.lightCoords, OverlayTexture.NO_OVERLAY));
    }
}
