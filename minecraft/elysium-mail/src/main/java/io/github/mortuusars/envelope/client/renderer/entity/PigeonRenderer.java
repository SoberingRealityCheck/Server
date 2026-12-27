package io.github.mortuusars.envelope.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.client.model.PigeonModel;
import io.github.mortuusars.envelope.client.renderer.entity.layer.PigeonBackpackLayer;
import io.github.mortuusars.envelope.client.renderer.entity.layer.PigeonGhostLayer;
import io.github.mortuusars.envelope.client.renderer.entity.layer.PigeonHatLayer;
import io.github.mortuusars.envelope.client.renderer.entity.state.PigeonRenderState;
import io.github.mortuusars.envelope.world.entity.Pigeon;
import io.github.mortuusars.envelope.world.entity.PigeonVariant;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.AgeableMobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

public class PigeonRenderer extends AgeableMobRenderer<Pigeon, PigeonRenderState, PigeonModel> {
    public static final ModelLayerLocation MODEL_LAYER = new ModelLayerLocation(Envelope.resource("pigeon"), "main");
    public static final ModelLayerLocation BABY_MODEL_LAYER = new ModelLayerLocation(Envelope.resource("pigeon_baby"), "main");

    public PigeonRenderer(EntityRendererProvider.Context context) {
        super(context, new PigeonModel(context.bakeLayer(MODEL_LAYER)), new PigeonModel(context.bakeLayer(BABY_MODEL_LAYER)), 0.35f);
        addLayer(new PigeonGhostLayer(this));
        addLayer(new PigeonBackpackLayer(this, context.getModelSet()));
        addLayer(new PigeonHatLayer(this, context.getModelSet()));
    }

    @Override
    public PigeonRenderState createRenderState() {
        return new PigeonRenderState();
    }

    @Override
    public void extractRenderState(Pigeon pigeon, PigeonRenderState state, float partialTick) {
        super.extractRenderState(pigeon, state, partialTick);
        state.texture = pigeon.getVariant().value().texture();
        state.ghost = pigeon.getVariant().is(PigeonVariant.GHOST);
        state.hasMail = pigeon.hasMail();
        state.hasHat = pigeon.hasMailmanHat();
        state.posture = pigeon.isSitting() ? PigeonModel.State.SITTING : pigeon.isFlying() ? PigeonModel.State.FLYING : PigeonModel.State.STANDING;
        state.wingBeat = (Mth.sin(Mth.lerp(partialTick, pigeon.oFlap, pigeon.flap)) + 1.0F) * Mth.lerp(partialTick, pigeon.oFlapSpeed, pigeon.flapSpeed);
        state.eating = pigeon.getEatingTicks() > 0 ? Mth.clamp((pigeon.getEatingTicks() + partialTick) / 10f, 0.0f, 1.0f) : 0;
        String name = pigeon.getCustomName() == null ? "" : pigeon.getCustomName().getString();
        state.plump = name.equalsIgnoreCase("drumstick") || name.equalsIgnoreCase("matisslee");
    }

    /** The size of the wild ones on the rooftops (elysium_pigeons), which this one may have been. */
    @Override
    protected void scale(PigeonRenderState state, PoseStack pose) {
        pose.scale(0.8f, 0.8f, 0.8f);
    }

    @Override
    public Identifier getTextureLocation(PigeonRenderState state) {
        return state.texture;
    }

    @Override
    protected @Nullable RenderType getRenderType(PigeonRenderState state, boolean bodyVisible, boolean translucent, boolean glowing) {
        return state.ghost ? RenderTypes.entityTranslucent(state.texture) : super.getRenderType(state, bodyVisible, translucent, glowing);
    }

    /** Low opacity to block water and clouds; {@link PigeonGhostLayer} draws the glow over it. */
    @Override
    protected int getModelTint(PigeonRenderState state) {
        return state.ghost ? 0x22FFFFFF : super.getModelTint(state);
    }
}
