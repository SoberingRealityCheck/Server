package dev.elysium.combat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.combat.ThrownSpear;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;

/** The spear itself, as held, point first: whatever metal and model it has. */
public class ThrownSpearRenderer extends EntityRenderer<ThrownSpear, ThrownSpearRenderer.State> {
    public static class State extends EntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float yRot, xRot, shake;
        boolean leaving;
    }

    /** The size it has in a hand; its picture runs corner to corner, so it is 1.41 times this long. */
    private static final float SIZE = 1.7F, BACK = 1.0F;
    private final ItemModelResolver items;

    public ThrownSpearRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemModelResolver();
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(ThrownSpear spear, State s, float partial) {
        super.extractRenderState(spear, s, partial);
        s.yRot = spear.getYRot(partial);
        s.xRot = spear.getXRot(partial);
        s.shake = spear.shakeTime - partial;
        // as the game does for thrown items: not across the thrower's own eyes
        s.leaving = spear.tickCount < 2 && s.distanceToCameraSq < 12.25;
        items.updateForNonLiving(s.item, spear.spear(), ItemDisplayContext.NONE, spear);
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.leaving) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(s.yRot - 90));
        pose.mulPose(Axis.ZP.rotationDegrees(s.xRot + (s.shake > 0 ? (float) Math.sin(s.shake * 3) * s.shake : 0)));
        pose.translate(-BACK, 0, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(-135));
        pose.scale(SIZE, SIZE, SIZE / 2);
        s.item.submit(pose, out, s.lightCoords, OverlayTexture.NO_OVERLAY, s.outlineColor);
        pose.popPose();
        super.submit(s, pose, out, camera);
    }

    @Override protected AABB getBoundingBoxForCulling(ThrownSpear spear) { return super.getBoundingBoxForCulling(spear).inflate(2); }
}
