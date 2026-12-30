package dev.elysium.mounts.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.moments.client.Geo;
import dev.elysium.mounts.ElysiumMounts;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

import java.util.function.Predicate;

/** Something strapped to an animal's body: drawn where the body part of its model stands. */
final class Tack<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
    /** Set on a horse's render state by HorseRendererMixin, and on an elk's by its renderer. */
    static final RenderStateDataKey<Boolean> BAGS = RenderStateDataKey.create(() -> "elysium_mounts:bags");

    private final ModelPart shape;
    private final Identifier texture;
    private final Predicate<S> worn;

    Tack(RenderLayerParent<S, M> of, String name, Predicate<S> worn) {
        super(of);
        shape = new Geo(ElysiumMounts.ID, name).part("body");
        texture = ElysiumMounts.id("textures/entity/" + name + ".png");
        this.worn = worn;
    }

    static boolean bags(LivingEntityRenderState s) { return Boolean.TRUE.equals(((FabricRenderState) (Object) s).getData(BAGS)); }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector out, int light, S state, float yRot, float xRot) {
        if (state.isInvisible || state.isBaby || !worn.test(state)) return;
        ModelPart body = getParentModel().root().getChild("body");
        shape.loadPose(body.storePose());
        out.submitModelPart(shape, pose, RenderTypes.entityCutout(texture), light, OverlayTexture.NO_OVERLAY, null);
    }
}
