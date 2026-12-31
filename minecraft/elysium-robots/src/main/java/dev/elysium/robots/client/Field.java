package dev.elysium.robots.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.robots.ElysiumRobots;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The force shield: a curved wall of six-sided cells standing off the walker's front. It covers just what it stops, so
 * where it ends is where to hit. A blow lights the cells round it; as it weakens, cells go dark for good.
 */
record Field(Matrix4f hull, float left, float flash, float flashAt, float time, int seed) {
    private static final RenderType SKIN = RenderTypes.entityTranslucentEmissive(ElysiumRobots.id("textures/entity/light.png"));
    private static final float REACH = 3.0f, CELL = 9.2f, WIDE = 60, LOW = -34, HIGH = 40;

    void draw(PoseStack pose, SubmitNodeCollector out) {
        out.submitCustomGeometry(pose, SKIN, (at, to) -> {
            float across = CELL * 1.732f, up = CELL * 1.5f;
            int n = 0;
            for (int row = 0; LOW + row * up <= HIGH; row++) {
                float el = LOW + row * up, shift = row % 2 == 0 ? 0 : across / 2;
                for (float az = -WIDE + shift; az <= WIDE; az += across, n++) cell(at, to, az, el, n);
            }
        });
    }

    private void cell(PoseStack.Pose at, VertexConsumer to, float az, float el, int n) {
        float luck = Mth.frac(Mth.sin(n * 12.9898f + (seed & 1023) * 0.37f) * 43758.547f);
        if (luck > left * 1.15f + 0.08f) return;                       // burnt out
        float shimmer = 0.5f + 0.5f * Mth.sin(time * 0.11f + luck * 40), hit = flash * Mth.clamp(1.25f - Math.abs(az + flashAt) / 38 - Math.abs(el) / 90, 0, 1);
        // failing cells stutter
        if (left < 0.5f && Mth.sin(time * (0.7f + luck) + luck * 90) > 0.3f + left * 1.4f) return;
        int skin = (int) Math.min(230, 5 + 7 * shimmer + 150 * hit), rim = (int) Math.min(255, 66 + 34 * shimmer + 160 * hit);
        Vector3f[] outer = new Vector3f[6], inner = new Vector3f[6];
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(60 * i + 30);
            outer[i] = spot(az + (float) Math.cos(a) * CELL * 0.96f, el + (float) Math.sin(a) * CELL * 0.96f);
            inner[i] = spot(az + (float) Math.cos(a) * CELL * 0.86f, el + (float) Math.sin(a) * CELL * 0.86f);
        }
        int cold = hit > 0.4f ? 0xE8F6FF : 0x8CC8F0;
        for (int i = 0; i < 6; i++) {
            int k = (i + 1) % 6;
            quad(at, to, outer[i], outer[k], inner[k], inner[i], rim << 24 | cold);
        }
        quad(at, to, inner[0], inner[1], inner[2], inner[3], skin << 24 | cold);
        quad(at, to, inner[0], inner[3], inner[4], inner[5], skin << 24 | cold);
    }

    private Vector3f spot(float az, float el) {
        float a = az * Mth.DEG_TO_RAD, e = el * Mth.DEG_TO_RAD, c = Mth.cos(e);
        return hull.transformPosition(new Vector3f(Mth.sin(a) * c * REACH, Mth.sin(e) * REACH * 0.95f - 0.15f, Mth.cos(a) * c * REACH));
    }

    /** From both sides. */
    private static void quad(PoseStack.Pose at, VertexConsumer to, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color) {
        for (Vector3f v : new Vector3f[] {a, b, c, d}) vertex(at, to, v, color);
        for (Vector3f v : new Vector3f[] {d, c, b, a}) vertex(at, to, v, color);
    }

    static void vertex(PoseStack.Pose at, VertexConsumer to, Vector3f v, int color) {
        to.addVertex(at, v.x, v.y, v.z).setColor(color).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(at, 0, 1, 0);
    }
}
