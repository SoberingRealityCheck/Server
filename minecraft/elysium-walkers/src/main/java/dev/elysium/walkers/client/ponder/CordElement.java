package dev.elysium.walkers.client.ponder;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zurrtum.create.client.ponder.api.level.PonderLevel;
import com.zurrtum.create.client.ponder.foundation.element.AnimatedSceneElementBase;
import dev.elysium.walkers.client.Cords;
import java.util.function.Function;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;

/** A cord in a scene, tied to two points that may move. */
final class CordElement extends AnimatedSceneElementBase {
    private final Function<Float, Vec3> from, to;
    DyeColor color = DyeColor.BLACK;
    double sag = 0.3;

    CordElement(Function<Float, Vec3> from, Function<Float, Vec3> to) { this.from = from; this.to = to; setVisible(true); }

    @Override protected void renderLast(EntityRenderDispatcher entities, ItemModelResolver items, PonderLevel world, SubmitNodeCollector out, CameraRenderState camera, PoseStack ms, float fade, float partial) {
        int light = lightCoordsFromFade(fade);
        Cords.hang(ms, out, from.apply(partial), to.apply(partial), sag, color, Vec3.ZERO, p -> light);
    }
}
