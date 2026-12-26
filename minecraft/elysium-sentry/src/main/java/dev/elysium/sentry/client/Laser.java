package dev.elysium.sentry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.sentry.ElysiumSentry;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Unit;

/**
 * A length of laser light: a hot hairline inside a red glow. The hairline uses the beacon beam type, which shows
 * with and without a shader pack. Without one the glow is added light drawn round it. Illuminate tints that tan and
 * blooms the hairline by itself, so under a pack the hairline is pure red and nothing is added. Beams, their dots
 * and the bolts are all made of it.
 */
final class Laser {
    private static final RenderType HOT = core("laser_core"), RED = core("laser_red");
    /** How much wider than the core the glow is, outer and inner layer. */
    private static final float HALO = 4f, INNER = 2f;

    private final Model.Simple hot = bar(HOT), red = bar(RED);

    private static RenderType core(String name) {
        return RenderTypes.beaconBeam(ElysiumSentry.id("textures/entity/" + name + ".png"), false);
    }

    private static Model.Simple bar(RenderType type) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("bar", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5f, -0.5f, 0, 1, 1, 16),
                PartPose.ZERO);
        return new Model.Simple(LayerDefinition.create(mesh, 32, 32).bakeRoot(), id -> type);
    }

    /**
     * Draws along +z of the pose.
     *
     * @param start  where it begins, in blocks along z
     * @param length in blocks
     * @param width  of the core, in blocks
     */
    void draw(PoseStack pose, SubmitNodeCollector out, float start, float length, float width) {
        boolean shading = ShaderShadows.shading();
        pose.pushPose();
        pose.translate(0, 0, start);
        pose.pushPose();
        pose.scale(width * 16, width * 16, length);
        out.submitModel(shading ? red : hot, Unit.INSTANCE, pose, shading ? RED : HOT, 0xF000F0,
                OverlayTexture.NO_OVERLAY, 0, null);
        pose.popPose();
        if (!shading) {
            out.submitCustomGeometry(pose, RenderTypes.lightning(), (at, to) -> {
                glow(at, to, width * HALO / 2, length, 45);
                glow(at, to, width * INNER / 2, length, 90);
            });
        }
        pose.popPose();
    }

    /** Two crossed strips, faced both ways, so there is something to see from any side. */
    private static void glow(PoseStack.Pose at, VertexConsumer to, float half, float length, int alpha) {
        // reaching a little past both ends, so a short piece doesn't stop square
        float from = -half / 2, end = length + half / 2;
        float[][] strips = {{half, 0}, {0, half}};
        for (float[] side : strips) {
            for (int way = 1; way >= -1; way -= 2) {
                float x = side[0] * way, y = side[1] * way;
                to.addVertex(at, -x, -y, from).setColor(255, 0, 45, alpha);
                to.addVertex(at, x, y, from).setColor(255, 0, 45, alpha);
                to.addVertex(at, x, y, end).setColor(255, 0, 45, alpha);
                to.addVertex(at, -x, -y, end).setColor(255, 0, 45, alpha);
            }
        }
    }
}
