package dev.elysium.striders.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.striders.ElysiumStriders;
import dev.elysium.striders.Giant;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class GiantRenderer extends MobRenderer<Strider, GiantState, GiantModel> {
    /** Out of sixteen: reddest most often. */
    private static final String[] COATS = {"crimson", "crimson", "crimson", "crimson", "crimson", "crimson", "crimson", "basalt", "basalt", "basalt", "basalt", "basalt", "rust", "rust", "rust", "rust"};
    private static final RenderType GLOW = RenderTypes.eyes(ElysiumStriders.id("textures/entity/glow.png"));

    GiantRenderer(EntityRendererProvider.Context context) {
        super(context, new GiantModel(), 1.5f);
        addLayer(new RenderLayer<>(this) {
            @Override
            public void submit(PoseStack pose, SubmitNodeCollector out, int light, GiantState s, float yRot, float xRot) {
                if (s.isInvisible) return;
                // The heat in it comes and goes like embers in a draught. In the cold only the eyes are left, and faint.
                float heat = s.cold ? 0.22f : 0.86f + 0.14f * Mth.sin(s.ageInTicks * 0.08f + s.seed % 7);
                heat *= 1 - Mth.clamp(s.deathTime / 20, 0, 1);
                out.order(1).submitModel(getParentModel(), s, pose, GLOW, light, OverlayTexture.NO_OVERLAY, ARGB.colorFromFloat(1, heat, heat, heat), null, s.outlineColor, null);
            }
        });
    }

    @Override public GiantState createRenderState() { return new GiantState(); }

    /** The legs, the head and the horns are well outside the hitbox. */
    @Override protected AABB getBoundingBoxForCulling(Strider e) { return super.getBoundingBoxForCulling(e).inflate(4, 2, 4); }

    @Override
    public void extractRenderState(Strider e, GiantState s, float partial) {
        super.extractRenderState(e, s, partial);
        Giant giant = (Giant) e;
        s.seed = Giant.seed(e);
        s.build = Giant.build(e, e.isBaby());
        s.height = giant.elysium$height(partial);
        s.saddled = e.isSaddled();
        s.cold = e.isSuffocating();
        s.walk = Math.min(1, s.walkAnimationSpeed * 1.6f);
        s.coat = ElysiumStriders.id("textures/entity/" + COATS[s.seed >> 4 & 15] + (s.cold ? "_cold" : "") + ".png");
        Gait gait = gait(e);
        s.lift = Mth.lerp(partial, gait.liftO, gait.lift) / s.build;
        s.roll = Mth.lerp(partial, gait.rollO, gait.roll);
        s.pitch = Mth.lerp(partial, gait.pitchO, gait.pitch);
        Vec3 origin = e.getPosition(partial);
        double a = s.bodyRot * Mth.DEG_TO_RAD, cos = Math.cos(a), sin = Math.sin(a), k = 16 / (s.build * s.scale);
        for (int i = 0; i < 4; i++) {
            Gait.Foot f = gait.feet[i];
            Vec3 d = f.was.lerp(f.tip, partial).subtract(origin);
            s.soles[i][0] = (float) ((d.x * cos + d.z * sin) * k);
            s.soles[i][1] = (float) (d.y * k);
            s.soles[i][2] = (float) ((d.x * sin - d.z * cos) * k);
            s.steps[i] = f.step;
        }
    }

    static Gait gait(Strider e) {
        Giant giant = (Giant) e;
        if (giant.elysium$gait() instanceof Gait g) return g;
        Gait g = new Gait();
        giant.elysium$gait(g);
        g.tick(e);
        return g;
    }

    @Override protected void scale(GiantState s, PoseStack pose) { pose.scale(s.build, s.build, s.build); }
    @Override protected float getShadowRadius(GiantState s) { return 1.5f * s.build; }
    /** It doesn't topple over: see GiantModel. */
    @Override protected float getFlipDegrees() { return 0; }
    @Override public Identifier getTextureLocation(GiantState s) { return s.coat; }
}
