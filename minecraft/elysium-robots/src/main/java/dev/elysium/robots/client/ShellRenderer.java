package dev.elysium.robots.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.robots.ElysiumRobots;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** A mortar bomb or a missile, nose the way it goes. */
class ShellRenderer<T extends Entity> extends EntityRenderer<T, ShellRenderer.State> {
    private static final RenderType SKIN = RenderTypes.entityCutout(ElysiumRobots.id("textures/entity/walker_0.png"));
    private static final Shape SHAPE = Shape.load("walker");

    static class State extends net.minecraft.client.renderer.entity.state.EntityRenderState { Vec3 way = Vec3.ZERO; }

    private final String part;
    private final float big;

    ShellRenderer(EntityRendererProvider.Context context, String part, float big) {
        super(context);
        this.part = part;
        this.big = big;
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(T e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.way = e.getDeltaMovement().normalize();
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.way.lengthSqr() < 0.5) return;
        Vec3 middle = new Vec3(0, 0.2, 0);
        Matrix4f m = MachineRenderer.between(middle, middle.add(s.way), new Vec3(0, 1, 0.01), 1).rotateX(part.equals("bomb") ? (float) Math.sin(s.ageInTicks * 0.5f) * 0.4f : 0).scale(big);
        out.submitCustomGeometry(pose, SKIN, (at, to) -> SHAPE.draw(part, m, at, to, -1, s.lightCoords, OverlayTexture.NO_OVERLAY));
        // a missile's fire can be followed across the sky, however far off it is
        if (part.equals("missile") && !Beam.shadows()) Beam.glare(pose, out, middle.subtract(s.way.scale(0.9)), camera.pos.subtract(s.x, s.y, s.z), 1.5f + 0.3f * (float) Math.sin(s.ageInTicks * 2.1f), false);
    }
}
