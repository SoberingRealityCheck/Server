package dev.elysium.wings.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.wings.ElysiumWings;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws the wings: a carbon mount on the spine and four flat wings, each three stiff panels hinged end to end behind a
 * carbon spar. Lengths are model pixels in the torso's frame: x to the player's left, y down from the neck, z behind.
 */
final class FourWingsLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final Identifier SKIN = ElysiumWings.id("textures/entity/hover_elytra.png"), LIT = ElysiumWings.id("textures/entity/hover_elytra_lit.png");
    private static final float SHEET_W = 64, SHEET_H = 32;
    private static final int PANELS = 3;

    /** Length and chord in dots, and the row of the sheet it is painted on. */
    private record Wing(int length, int chord, int row, Rest folded, Rest hover, Rest glide) {}

    /** Where a wing's root is, and how it is turned: tilt back from the body, sweep back, droop, twist about its length. */
    private record Rest(float x, float y, float z, float tilt, float sweep, float droop, float twist) {
        Rest to(Rest o, float t) {
            return t <= 0 ? this : new Rest(Mth.lerp(t, x, o.x), Mth.lerp(t, y, o.y), Mth.lerp(t, z, o.z), Mth.lerp(t, tilt, o.tilt),
                    Mth.lerp(t, sweep, o.sweep), Mth.lerp(t, droop, o.droop), Mth.lerp(t, twist, o.twist));
        }
    }

    private static final Wing FRONT = new Wing(20, 8, 0,
            new Rest(4.6F, 0.6F, 2.45F, 0.2F, 0, 1.36F, 0), new Rest(2, 1.5F, 1.4F, 0, 0.3F, -0.5F, 0.2F), new Rest(2, 1.5F, 1.4F, 0, 0.04F, -0.16F, 0));
    private static final Wing HIND = new Wing(17, 7, 9,
            new Rest(4.2F, 3.5F, 2.1F, 0.16F, 0, 1.12F, 0), new Rest(2, 5.5F, 1.2F, 0, 0.3F, 0.16F, 0.2F), new Rest(2, 5.5F, 1.2F, 0, 0.04F, 0.34F, 0));

    FourWingsLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) { super(renderer); }

    @Override
    public void submit(PoseStack stack, SubmitNodeCollector out, int light, AvatarRenderState state, float yRot, float xRot) {
        Flight.Frame f = Flight.of(state);
        if (f == null || state.isInvisible) return;
        stack.pushPose();
        getParentModel().body.translateAndRotate(stack);
        stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
        int overlay = LivingEntityRenderer.getOverlayCoords(state, 0);
        draw(stack, out, RenderTypes.entityCutoutCull(SKIN), f, light, overlay);
        draw(stack, out, RenderTypes.eyes(LIT), f, LightCoordsUtil.FULL_BRIGHT, overlay);
        stack.popPose();
    }

    private static void draw(PoseStack stack, SubmitNodeCollector out, RenderType type, Flight.Frame f, int light, int overlay) {
        out.submitCustomGeometry(stack, type, (pose, to) -> new Pen(pose, to, light, overlay).all(f));
    }

    private record Pen(PoseStack.Pose pose, VertexConsumer to, int light, int overlay) {
        void all(Flight.Frame f) {
            float back = f.room() ? 4.4F : 2.1F;
            box(new Matrix4f().translate(-2, 0.5F, back), 4, 7, 2, 44, 0);
            for (int side = -1; side <= 1; side += 2) {
                // in a climb or a hover the pairs beat against each other, at speed they close up, as a dragonfly's do
                wing(FRONT, f, side, back, f.beat());
                wing(HIND, f, side, back, f.beat() + Mth.lerp(f.trail(), Mth.PI, 1.5F));
            }
        }

        private void wing(Wing w, Flight.Frame f, int side, float back, float beat) {
            float hover = (float) Mth.smoothstep(f.hover()), glide = (float) Mth.smoothstep(f.glide()) * (1 - hover);
            Rest r = w.folded.to(w.glide, glide).to(w.hover, hover);
            float stroke = hover * Mth.lerp(f.effort(), 0.34F, 0.58F), tremble = glide * 0.02F;
            float sweep = r.sweep + Mth.sin(beat) * (stroke + tremble), twist = r.twist + Mth.cos(beat) * stroke * 0.8F;
            float bend = -Mth.cos(beat) * stroke * 0.24F + glide * 0.05F;
            float lift = side > 0 ? 0 : 0.35F * (1 - hover);        // folded wings lie over one another
            Matrix4f hinge = new Matrix4f().translate(side * r.x, r.y, back + r.z + lift).scale(side, 1, 1).rotateX(r.tilt);
            Matrix4f m = new Matrix4f(hinge).rotateY(-sweep).rotateZ(r.droop).rotateX(twist);
            Matrix4f still = hinge.rotateY(-r.sweep).rotateZ(r.droop);
            // the arm that carries it, from the mount to the root
            Vector3f root = m.transformPosition(new Vector3f(0, 0.5F, 0));
            beam(new Vector3f(side * 1.5F, Math.min(r.y + 0.5F, 6.5F), back + 1), root);
            float done = 0;
            for (int i = 0; i < PANELS; i++) {
                float len = Math.round(w.length * (i + 1) / (float) PANELS) - done;
                box(new Matrix4f(m).translate(0, -0.5F, -0.5F), len, 1, 1, done, 20);
                sheet(m, still, len, w.chord, done, w.row);
                done += len;
                m.translate(len, 0, 0).rotateY(-bend);
            }
        }

        /** One flat panel with two sides, in the plane of x and y. It is lit as the wing at rest would be: lit as it beats, it flickers. */
        private void sheet(Matrix4f m, Matrix4f still, float w, float h, float u, float v) {
            quad(m, still, new Vector3f(0, 0, 0), new Vector3f(w, 0, 0), new Vector3f(w, h, 0), new Vector3f(0, h, 0), u, v, w, h);
            quad(m, still, new Vector3f(w, 0, 0), new Vector3f(0, 0, 0), new Vector3f(0, h, 0), new Vector3f(w, h, 0), u + w, v, -w, h);
        }

        private void beam(Vector3f a, Vector3f b) {
            Vector3f way = new Vector3f(b).sub(a);
            float long_ = way.length();
            if (long_ < 0.5F) return;
            box(new Matrix4f().translate(a).rotateTowards(way.normalize(), new Vector3f(0, 1, 0)).translate(-0.5F, -0.5F, 0), 1, 1, long_, 0, 23);
        }

        /** Painted as the game paints its boxes: sides in a row, top and bottom above them. */
        private void box(Matrix4f m, float w, float h, float d, float u, float v) {
            Vector3f[] c = new Vector3f[8];
            for (int i = 0; i < 8; i++) c[i] = new Vector3f((i & 1) * w, (i >> 1 & 1) * h, (i >> 2) * d);
            quad(m, m, c[0], c[1], c[3], c[2], u + d, v + d, w, h);
            quad(m, m, c[5], c[4], c[6], c[7], u + 2 * d + w, v + d, w, h);
            quad(m, m, c[4], c[0], c[2], c[6], u, v + d, d, h);
            quad(m, m, c[1], c[5], c[7], c[3], u + d + w, v + d, d, h);
            quad(m, m, c[4], c[5], c[1], c[0], u + d, v, w, d);
            quad(m, m, c[2], c[3], c[7], c[6], u + d + w, v, w, d);
        }

        /** Corners clockwise from the top left as seen from its good side. A mirrored wing turns them round again. */
        private void quad(Matrix4f m, Matrix4f lit, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float u, float v, float w, float h) {
            Vector3f[] at = {new Vector3f(a), new Vector3f(b), new Vector3f(c), new Vector3f(d)};
            for (Vector3f p : at) m.transformPosition(p);
            boolean mirrored = m.determinant3x3() < 0;
            Vector3f n = lit.transformDirection(new Vector3f(b).sub(a)).cross(lit.transformDirection(new Vector3f(d).sub(a))).normalize(mirrored ? 1 : -1);
            for (int k = 0; k < 4; k++) {
                int i = mirrored ? k : 3 - k;
                float x = i == 1 || i == 2 ? 1 : 0, y = i >= 2 ? 1 : 0;
                to.addVertex(pose, at[i].x, at[i].y, at[i].z).setColor(-1).setUv((u + w * x) / SHEET_W, (v + h * y) / SHEET_H)
                        .setOverlay(overlay).setLight(light).setNormal(pose, n.x, n.y, n.z);
            }
        }
    }
}
