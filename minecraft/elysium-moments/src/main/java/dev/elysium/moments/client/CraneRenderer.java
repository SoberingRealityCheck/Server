package dev.elysium.moments.client;

import dev.elysium.moments.Crane;
import dev.elysium.moments.ElysiumMoments;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

class CraneRenderer extends MobRenderer<Crane, CraneModel.State, CraneModel> {
    static final Identifier PLUMAGE = ElysiumMoments.id("textures/entity/crane.png");

    CraneRenderer(EntityRendererProvider.Context context) { super(context, new CraneModel(), 0.3f); }

    @Override public CraneModel.State createRenderState() { return new CraneModel.State(); }

    @Override
    public void extractRenderState(Crane e, CraneModel.State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.air = e.air(partial);
        s.peck = e.peck(partial);
        s.beat = s.ageInTicks * 0.72f + e.getId();
        s.bearing = (e.getUUID().getLeastSignificantBits() & 63) / 31.5f - 1;
    }

    @Override public Identifier getTextureLocation(CraneModel.State s) { return PLUMAGE; }
}
