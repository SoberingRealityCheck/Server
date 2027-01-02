package dev.elysium.netherlife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.netherlife.Netherlife;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Mob;

import java.util.function.Predicate;

public final class NetherlifeClient implements ClientModInitializer {
    private interface Reading<T> { void read(T e, Rig.State s, float partial); }

    private static final class Look<T extends Mob> extends MobRenderer<T, Rig.State, Rig> {
        private final Identifier skin;
        private final Reading<T> reading;

        Look(EntityRendererProvider.Context c, String name, Rig.Pose pose, float shadow, Reading<T> reading, String glow, Predicate<Rig.State> when) {
            super(c, new Rig(name, pose), shadow);
            skin = Netherlife.id("textures/entity/" + name + ".png");
            this.reading = reading;
            RenderType type = RenderTypes.eyes(Netherlife.id("textures/entity/" + glow + ".png"));
            addLayer(new RenderLayer<>(this) {
                @Override
                public void submit(PoseStack pose, SubmitNodeCollector out, int light, Rig.State s, float yaw, float pitch) {
                    if (when.test(s) && !s.isInvisible) out.order(1).submitModel(getParentModel(), s, pose, type, light, OverlayTexture.NO_OVERLAY, -1, null, s.outlineColor, null);
                }
            });
        }

        @Override public Rig.State createRenderState() { return new Rig.State(); }
        @Override public void extractRenderState(T e, Rig.State s, float partial) { super.extractRenderState(e, s, partial); reading.read(e, s, partial); }
        @Override public Identifier getTextureLocation(Rig.State s) { return skin; }
    }

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(Netherlife.TOAD, c -> new Look<>(c, "toad", Poses::toad, 0.5f, (e, s, t) -> {
            s.a = e.tongue.at(t);
            s.b = e.sit.at(t);
            if (e.prey() != null) s.c = Math.min(8, e.distanceTo(e.prey()) / e.getScale());
        }, "toad_glow", s -> true));
        EntityRendererRegistry.register(Netherlife.MOTH, c -> new Look<>(c, "moth", Poses::moth, 0.2f, (e, s, t) -> {}, "moth_glow", s -> true));
        EntityRendererRegistry.register(Netherlife.DROPBEAR, c -> new Look<>(c, "dropbear", Poses::dropbear, 0.8f, (e, s, t) -> {
            s.a = e.upside.at(t);
            s.b = e.dazed.at(t);
            s.c = e.growl.at(t);
            s.d = Math.clamp(1 - (e.tickCount + t - e.swiped) / 10, 0, 1);
        }, "dropbear_glow", s -> s.b < 0.5f));
        EntityRendererRegistry.register(Netherlife.MOSQUITO, c -> new Look<>(c, "mosquito", Poses::mosquito, 0.3f, (e, s, t) -> {
            s.a = e.perched.at(t);
            s.b += (e.blood() / 4f - s.b) * 0.15f;
        }, "mosquito_blood", s -> s.b > 0.05f));
    }
}
