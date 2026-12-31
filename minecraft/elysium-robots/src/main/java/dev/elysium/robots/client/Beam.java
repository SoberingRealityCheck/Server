package dev.elysium.robots.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.robots.ElysiumRobots;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;

/** A straight line of light. The beacon beam's kind of surface shows with and without a shader pack, and Illuminate blooms it. */
final class Beam {
    private static final RenderType LIGHT = RenderTypes.beaconBeam(ElysiumRobots.id("textures/entity/light.png"), false);
    private static Object iris;
    private static Method shadowPass;

    static {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            iris = api.getMethod("getInstance").invoke(null);
            shadowPass = api.getMethod("isRenderingShadowPass");
        } catch (ReflectiveOperationException none) {
            shadowPass = null;
        }
    }

    /** Whether a shader pack is drawing its shadow map just now: light casts none. */
    static boolean shadows() {
        try {
            return shadowPass != null && (boolean) shadowPass.invoke(iris);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    static void draw(PoseStack pose, SubmitNodeCollector out, Vec3 a, Vec3 b, float width, boolean hot) {
        int color = hot ? 0xFFFFC890 : 0xFFFF5A1E;
        out.submitCustomGeometry(pose, LIGHT, (at, to) -> bar(at, to, a, b, width / 2, color));
        out.submitCustomGeometry(pose, RenderTypes.lightning(), (at, to) -> {
            strip(at, to, a, b, width * 1.6f, hot ? 90 : 60);
            strip(at, to, a, b, width * 3.2f, hot ? 50 : 26);
        });
    }

    /** A lamp seen end on: a small star of light turned to the viewer, never smaller than the eye can find from afar. */
    static void glare(PoseStack pose, SubmitNodeCollector out, Vec3 at, Vec3 eye, float wide, boolean hot) {
        Vec3 to = eye.subtract(at);
        double k = wide * Math.max(1, to.length() / 16);
        Vec3 n = to.normalize(), x = n.cross(new Vec3(0, 1, 0)).normalize(), y = x.cross(n), c = at.add(n.scale(0.25));
        int color = hot ? 0xFFFFF4DC : 0xFFFF8A2A;
        out.submitCustomGeometry(pose, LIGHT, (p, v) -> {
            for (int i = 0; i < 4; i++) {
                double a = i * Math.PI / 4, l = k * (i % 2 == 0 ? 0.62 : 0.3), t = k * 0.085;
                Vec3 u = x.scale(Math.cos(a)).add(y.scale(Math.sin(a))), w = n.cross(u);
                // a thin diamond: from tip to tip, thickest in the middle
                for (Vec3 q : new Vec3[] {u.scale(l), w.scale(t), u.scale(-l), w.scale(-t), w.scale(-t), u.scale(-l), w.scale(t), u.scale(l)})
                    v.addVertex(p, (float) (c.x + q.x), (float) (c.y + q.y), (float) (c.z + q.z)).setColor(color).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
                            .setNormal(p, (float) n.x, (float) n.y, (float) n.z);
            }
        });
    }

    static void tracer(PoseStack pose, SubmitNodeCollector out, Vec3 a, Vec3 b, float width) {
        out.submitCustomGeometry(pose, LIGHT, (at, to) -> bar(at, to, a, b, width / 2, 0xFFFFC070));
    }

    private static void bar(PoseStack.Pose at, VertexConsumer to, Vec3 a, Vec3 b, float half, int color) {
        Vec3[] ring = ring(a, b, half);
        for (int k = 0; k < 4; k++) {
            Vec3 p = ring[k], q = ring[(k + 1) % 4], n = p.add(q).normalize();
            for (Vec3 v : new Vec3[] {a.add(p), a.add(q), b.add(q), b.add(p)}) {
                to.addVertex(at, (float) v.x, (float) v.y, (float) v.z).setColor(color).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
                        .setNormal(at, (float) n.x, (float) n.y, (float) n.z);
            }
        }
    }

    private static void strip(PoseStack.Pose at, VertexConsumer to, Vec3 a, Vec3 b, float half, int alpha) {
        Vec3[] ring = ring(a, b, half);
        for (int k = 0; k < 4; k++) {                                // both crossed strips, from both sides
            Vec3 p = ring[k], q = p.scale(-1);
            for (Vec3 v : new Vec3[] {a.add(p), a.add(q), b.add(q), b.add(p)}) {
                to.addVertex(at, (float) v.x, (float) v.y, (float) v.z).setColor(255, 90, 24, alpha);
            }
        }
    }

    private static Vec3[] ring(Vec3 a, Vec3 b, double half) {
        Vec3 way = b.subtract(a).normalize(), x = way.cross(Math.abs(way.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(half), y = way.cross(x);
        return new Vec3[] {x, y, x.scale(-1), y.scale(-1)};
    }
}
