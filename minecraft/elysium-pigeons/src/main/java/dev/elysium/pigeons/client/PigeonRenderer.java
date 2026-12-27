package dev.elysium.pigeons.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.birdsandflocks.variant.fabric.mc26_2.bird.SmallBird;
import dev.elysium.pigeons.ElysiumPigeons;
import dev.elysium.pigeons.PigeonColor;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Pose;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

final class PigeonRenderer extends MobRenderer<SmallBird, PigeonRenderer.State, PigeonModel> {
    /** Envelope's bird is as big as a chicken; ours is a little smaller. */
    private static final float SIZE = 0.8f;
    private static final Map<PigeonColor, Identifier> TEXTURES = new EnumMap<>(PigeonColor.class);
    static {
        for (PigeonColor c : PigeonColor.values())
            TEXTURES.put(c, Identifier.fromNamespaceAndPath(ElysiumPigeons.ID, "textures/entity/pigeon/" + c.name().toLowerCase(Locale.ROOT) + ".png"));
    }

    static final class State extends LivingEntityRenderState {
        PigeonColor color = PigeonColor.GRAY;
        boolean flying, sitting, eating;
        float glide, bank, climb, peck;
        /** 0 to 1, different for every bird, so that a flock does not move as one. */
        float own;
    }

    PigeonRenderer(EntityRendererProvider.Context context) { super(context, new PigeonModel(), 0.35f * SIZE); }

    @Override public Identifier getTextureLocation(State state) { return TEXTURES.get(state.color); }
    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(SmallBird bird, State state, float partial) {
        super.extractRenderState(bird, state, partial);
        state.color = PigeonColor.of(bird.getUUID());
        state.flying = bird.isFlying();
        state.sitting = bird.getPose() == Pose.SITTING;
        state.eating = !bird.getMainHandItem().isEmpty();
        state.glide = bird.flightGlide(partial);
        state.bank = bird.flightBank(partial);
        state.climb = bird.flightPitch(partial);
        state.peck = bird.groundPeck(partial);
        state.own = (bird.getUUID().getLeastSignificantBits() & 255) / 256f;
    }

    @Override
    protected void scale(State state, PoseStack pose) {
        float size = SIZE * (0.94f + 0.12f * state.own);
        pose.scale(size, size, size);
    }
}
