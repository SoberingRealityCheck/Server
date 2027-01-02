package dev.elysium.striders.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.elysium.striders.ElysiumStriders;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** What has been hung on the horns. Lanterns are the blocks themselves, small, from the tips of the antlers; ribbons are strips of cloth in flat folds. */
final class FineryLayer extends RenderLayer<GiantState, GiantModel> {
    private static final RenderType CLOTH = RenderTypes.entityCutout(ElysiumStriders.id("textures/entity/ribbon.png"));
    /** Filled side by side, highest first. */
    private static final String[] TIPS = {"hang1l", "hang1r", "hang3l", "hang3r", "hang4l", "hang4r", "hang0l", "hang0r", "hang2l", "hang2r"}, TIES = {"tie1l", "tie1r", "tie0l", "tie0r"};

    FineryLayer(RenderLayerParent<GiantState, GiantModel> parent) { super(parent); }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector out, int light, GiantState s, float yRot, float xRot) {
        if (s.isInvisible || s.ribbonCount == 0 && s.lanterns[0] == null) return;
        GiantModel model = getParentModel();
        model.setupAnim(s);
        float age = s.ageInTicks + (s.seed & 255), swing = 0.05f + 0.12f * s.walk;
        for (int i = 0; i < s.lanterns.length; i++) {
            if (s.lanterns[i] == null) continue;
            Vector3f at = model.at(TIPS[i]);
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            // The model is drawn upside down; a lantern hangs the right way up.
            pose.mulPose(Axis.ZP.rotation(Mth.PI + Mth.sin(age * 0.13f + i * 1.9f) * swing));
            pose.mulPose(Axis.XP.rotation(Mth.cos(age * 0.11f + i * 1.3f) * swing));
            pose.scale(0.72f, 0.72f, 0.72f);
            pose.translate(-0.5f, -1, -0.5f);
            s.lanterns[i].submit(pose, out, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, s.outlineColor);
            pose.popPose();
        }
        for (int i = 0; i < s.ribbonCount; i++) {
            Vector3f at = model.at(TIES[i]);
            int n = i, color = 0xFF000000 | s.ribbons[i];
            out.submitCustomGeometry(pose, CLOTH, (p, to) -> {
                for (int k = 0; k < 2; k++) strip(p, to, at, age + n * 40 + k * 17, n % 2 == 0 ? 1 : -1, k, s.walk, color, light);
            });
        }
    }

    /** One end of a ribbon: flat lengths, each bent from the last, trailing back as the animal goes. */
    private static void strip(PoseStack.Pose pose, VertexConsumer to, Vector3f at, float age, int side, int k, float walk, int color, int light) {
        int lengths = 5 + k;
        float wide = 1.5f / 16, x = at.x + side * (0.03f + 0.05f * k), y = at.y, z = at.z + 0.06f * k;
        for (int i = 0; i < lengths; i++) {
            float back = 0.12f + 0.30f * walk + Mth.sin(age * 0.10f - i * 0.9f) * (0.16f + 0.16f * walk), out = side * 0.05f + Mth.sin(age * 0.07f - i * 0.7f + 2) * 0.10f;
            float l = 4.5f / 16, nx = x + out * l, ny = y + l * Mth.cos(back), nz = z + l * Mth.sin(back), top = i / 6f, end = (i == lengths - 1 ? 6 : i + 1) / 6f;
            if (i == lengths - 1) top = 5 / 6f;
            vertex(pose, to, x, y, z - wide, 0, top, color, light);
            vertex(pose, to, x, y, z + wide, 1, top, color, light);
            vertex(pose, to, nx, ny, nz + wide, 1, end, color, light);
            vertex(pose, to, nx, ny, nz - wide, 0, end, color, light);
            x = nx; y = ny; z = nz;
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer to, float x, float y, float z, float u, float v, int color, int light) {
        to.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 1, 0, 0);
    }
}
