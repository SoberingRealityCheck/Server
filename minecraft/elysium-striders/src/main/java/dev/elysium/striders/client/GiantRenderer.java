package dev.elysium.striders.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.striders.ElysiumStriders;
import dev.elysium.striders.Finery;
import dev.elysium.striders.Giant;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class GiantRenderer extends MobRenderer<Strider, GiantState, GiantModel> {
    /** Out of sixteen: brown most often. */
    private static final String[] COATS = {"umber", "umber", "umber", "umber", "umber", "umber", "umber", "basalt", "basalt", "basalt", "basalt", "basalt", "rust", "rust", "rust", "rust"};
    private static final RenderType GLOW = glow("glow"), BOIL_A = glow("molten_glow_a"), BOIL_B = glow("molten_glow_b");
    private static final BlockDisplayContext HUNG = BlockDisplayContext.create();
    private final BlockModelResolver blocks;

    private static RenderType glow(String name) { return RenderTypes.eyes(ElysiumStriders.id("textures/entity/" + name + ".png")); }

    GiantRenderer(EntityRendererProvider.Context context) {
        super(context, new GiantModel(), 1.6f);
        blocks = context.getBlockModelResolver();
        addLayer(new RenderLayer<>(this) {
            @Override
            public void submit(PoseStack pose, SubmitNodeCollector out, int light, GiantState s, float yRot, float xRot) {
                if (s.isInvisible) return;
                float alive = (1 - Mth.clamp(s.deathTime / 20, 0, 1)) * (s.cold ? 0.25f : 1), age = s.ageInTicks + s.seed % 97;
                // The boil runs through it in two halves that take turns.
                if (s.heat > 0) {
                    float turn = 0.5f + 0.5f * Mth.sin(age * 0.11f);
                    shine(pose, out, light, s, BOIL_A, alive * s.heat * turn);
                    shine(pose, out, light, s, BOIL_B, alive * s.heat * (1 - turn));
                }
                if (s.heat < 1) shine(pose, out, light, s, GLOW, alive * (1 - s.heat) * (0.88f + 0.12f * Mth.sin(age * 0.05f)));
            }

            private void shine(PoseStack pose, SubmitNodeCollector out, int light, GiantState s, RenderType type, float by) {
                out.order(1).submitModel(getParentModel(), s, pose, type, light, OverlayTexture.NO_OVERLAY, ARGB.colorFromFloat(by, 1, 1, 1), null, s.outlineColor, null);
            }
        });
        addLayer(new FineryLayer(this));
    }

    @Override public GiantState createRenderState() { return new GiantState(); }

    /** The legs, the head and the horns are well outside the hitbox. */
    @Override protected AABB getBoundingBoxForCulling(Strider e) { return super.getBoundingBoxForCulling(e).inflate(4.5, 3.5, 4.5); }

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
        s.heat = 1 - giant.elysium$cooled(partial);
        // It lights itself.
        if (s.heat > 0.5f && !s.cold) s.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        s.charmed = giant.elysium$state() == Giant.CHARMED;
        Finery finery = e.isBaby() ? Finery.NONE : giant.elysium$finery();
        for (int i = 0; i < Finery.LANTERNS; i++) {
            if (i >= finery.lanterns().size()) { s.lanterns[i] = null; continue; }
            BlockState b = finery.lanterns().get(i).defaultBlockState();
            if (s.lanterns[i] == null) s.lanterns[i] = new BlockModelRenderState();
            blocks.update(s.lanterns[i], b.hasProperty(BlockStateProperties.HANGING) ? b.setValue(BlockStateProperties.HANGING, true) : b, HUNG);
        }
        s.ribbonCount = finery.ribbons().size();
        for (int i = 0; i < s.ribbonCount; i++) s.ribbons[i] = finery.ribbons().get(i);
        s.coat = ElysiumStriders.id("textures/entity/" + (s.heat > 0.5f ? "molten" : COATS[s.seed >> 4 & 15]) + (s.cold ? "_cold" : "") + ".png");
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
