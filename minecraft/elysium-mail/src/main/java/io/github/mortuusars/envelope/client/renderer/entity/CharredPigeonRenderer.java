package io.github.mortuusars.envelope.client.renderer.entity;

import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.client.model.CharredPigeonModel;
import io.github.mortuusars.envelope.client.renderer.entity.layer.CharredPigeonBackpackLayer;
import io.github.mortuusars.envelope.client.renderer.entity.layer.CharredPigeonFireLayer;
import io.github.mortuusars.envelope.client.renderer.entity.state.CharredPigeonRenderState;
import io.github.mortuusars.envelope.world.entity.CharredPigeon;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.AgeableMobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

public class CharredPigeonRenderer extends AgeableMobRenderer<CharredPigeon, CharredPigeonRenderState, CharredPigeonModel> {
    public static final ModelLayerLocation MODEL_LAYER = new ModelLayerLocation(Envelope.resource("charred_pigeon"), "main");
    public static final ModelLayerLocation BABY_MODEL_LAYER = new ModelLayerLocation(Envelope.resource("charred_pigeon_baby"), "main");
    public static final Identifier TEXTURE = Envelope.resource("textures/entity/charred_pigeon/charred_pigeon.png");

    public CharredPigeonRenderer(EntityRendererProvider.Context context) {
        super(context, new CharredPigeonModel(context.bakeLayer(MODEL_LAYER)), new CharredPigeonModel(context.bakeLayer(BABY_MODEL_LAYER)), 0.35f);
        addLayer(new CharredPigeonFireLayer(this));
        addLayer(new CharredPigeonBackpackLayer(this, context.getModelSet()));
    }

    @Override
    public CharredPigeonRenderState createRenderState() {
        return new CharredPigeonRenderState();
    }

    @Override
    public void extractRenderState(CharredPigeon pigeon, CharredPigeonRenderState state, float partialTick) {
        super.extractRenderState(pigeon, state, partialTick);
        state.flying = pigeon.isFlying();
        state.hasMail = pigeon.hasMail();
        state.wingBeat = (Mth.sin(Mth.lerp(partialTick, pigeon.oFlap, pigeon.flap)) + 1.0F) * Mth.lerp(partialTick, pigeon.oFlapSpeed, pigeon.flapSpeed);
    }

    @Override
    public Identifier getTextureLocation(CharredPigeonRenderState state) {
        return TEXTURE;
    }
}
