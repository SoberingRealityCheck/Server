package dev.elysium.cloaks.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.elysium.cloaks.Cut;
import dev.elysium.cloaks.ElysiumCloaks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/** Draws what is on the back: cloth, or a folded glider. (Elytra are drawn by the game's own layer; see WingsLayerMixin.) */
final class CloakLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final Identifier WOOL = Identifier.withDefaultNamespace("textures/block/white_wool.png");
    /** How dark its inside is. */
    private static final int LINING = 0xFFB4ACA8;
    private static final int KEPT = 64;
    private record Key(Cut cut, int color, boolean hoodUp, HoodFit fit, boolean armored) {}

    record Painted(Identifier id, int width, int height, int[] strips, int[] panels, int clasp) {}

    /** The newest pieces seen, painted. */
    private static final Map<Key, Painted> PAINTED = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Painted> eldest) {
            if (size() <= KEPT) return false;
            Minecraft.getInstance().getTextureManager().release(eldest.getValue().id);
            return true;
        }
    };

    CloakLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) { super(renderer); }

    /** After a resource pack change the wool may look different. */
    static void repaint() {
        PAINTED.values().forEach(p -> Minecraft.getInstance().getTextureManager().release(p.id));
        PAINTED.clear();
    }

    @Override
    public void submit(PoseStack stack, SubmitNodeCollector out, int light, AvatarRenderState state, float yRot, float xRot) {
        Worn.Back back = ((Worn) state).elysium$back();
        if (state.isInvisible || back.cloth == null && back.folded.isEmpty()) return;
        stack.pushPose();
        getParentModel().body.translateAndRotate(stack);
        int overlay = net.minecraft.client.renderer.entity.LivingEntityRenderer.getOverlayCoords(state, 0);
        if (back.cloth != null) {
            Cloth.Frame f = back.cloth;
            Painted p = painted(f.cloth(), back.color);
            stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
            float bent = getParentModel().head.xRot - getParentModel().body.xRot, turned = getParentModel().head.yRot - getParentModel().body.yRot;
            out.submitCustomGeometry(stack, RenderTypes.entityCutoutCull(p.id), (pose, to) -> new Sheets(pose, to, p, light, overlay).all(f, bent, turned));
        } else {
            boolean over = !state.chestEquipment.isEmpty();
            stack.translate(0, 0.36F, over ? 0.24F : 0.18F);
            stack.mulPose(Axis.ZP.rotationDegrees(135));
            stack.scale(0.85F, 0.85F, 0.85F);
            back.folded.submit(stack, out, light, overlay, state.outlineColor);
        }
        stack.popPose();
        if (back.cloth != null && back.cloth.cloth().cut == Cut.CLOAK) {
            stack.pushPose();
            getParentModel().head.translateAndRotate(stack);
            stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
            Painted p = painted(back.cloth.cloth(), back.color);
            Shape shape = back.cloth.cloth().shape;
            Vector3f slide = slide(shape, back.cloth.cloth().fit, getParentModel().head.xRot - getParentModel().body.xRot, getParentModel().head.yRot - getParentModel().body.yRot);
            out.submitCustomGeometry(stack, RenderTypes.entityCutoutCull(p.id), (pose, to) -> new Sheets(pose, to, p, light, overlay).stiff(shape, true, slide));
            stack.popPose();
        }
    }

    /** The way out over the chest and a little down it, as the head sees it. */
    static Vector3f slide(Shape shape, HoodFit fit, float bent, float turned) {
        float by = shape.slid(fit, bent);
        return new Vector3f(0, 0.5F * by, -by).rotateY(-turned).rotateX(-bent);
    }

    private static Painted painted(Cloth cloth, int color) {
        Key key = new Key(cloth.cut, color, cloth.hoodUp, cloth.fit, cloth.armored);
        Painted have = PAINTED.get(key);
        if (have != null) return have;
        Weave w = new Weave(cloth, color, wool());
        NativeImage image = new NativeImage(w.width, w.height, false);
        for (int y = 0; y < w.height; y++) for (int x = 0; x < w.width; x++) image.setPixel(x, y, w.argb[y * w.width + x]);
        Identifier id = ElysiumCloaks.id("woven/" + cloth.cut.id + "_" + Integer.toHexString(color) + (cloth.hoodUp ? "_up" : "") + (cloth.fit == HoodFit.BARE ? "" : "_" + Integer.toHexString(cloth.fit.hashCode())) + (cloth.armored ? "_armor" : ""));
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
        Painted p = new Painted(id, w.width, w.height, w.strips, w.panels, w.clasp);
        PAINTED.put(key, p);
        return p;
    }

    private static int[] wool() {
        int[] out = new int[256];
        java.util.Arrays.fill(out, 0xFFE9ECEC);
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(WOOL); NativeImage image = NativeImage.read(in)) {
            int step = Math.max(1, image.getWidth() / 16);
            for (int i = 0; i < 256; i++) out[i] = image.getPixel(i % 16 * step, i / 16 * step);
        } catch (IOException e) {
            System.err.println("[elysium_cloaks] no wool texture, weaving plain: " + e);
        }
        return out;
    }

    /** Writes flat panels with two sides, one shade each. */
    record Sheets(PoseStack.Pose pose, VertexConsumer to, Painted p, int light, int overlay) {
        /** How far the head is bent forward and turned, which tucks the cloth away under the chin of a cloak or a mask. */
        void all(Cloth.Frame f, float bent, float turned) {
            Shape shape = f.cloth().shape;
            float tucked = f.cloth().cut == Cut.CLOAK || shape.loose > 0 ? shape.tucked(f.cloth().fit, bent, turned) : 0;
            Vector3f down = new Vector3f(), across = new Vector3f(), corner = new Vector3f(), normal = new Vector3f();
            for (int k = 0; k < shape.strips.size(); k++) {
                Shape.Strip s = shape.strips.get(k);
                int a = s.first, z = a + s.panels;
                float hidden = s.out.z < 0 && s.top.y > 0 ? tucked : 0;
                // a strip may lean sideways as a whole, but its panels all turn on hinges that lie the same way
                down.set(f.x()[z] - f.x()[a], f.y()[z] - f.y()[a], f.z()[z] - f.z()[a]).normalize();
                float aside = Math.clamp(down.dot(s.across), -0.16F, 0.16F);
                across.set(s.across).fma(-aside, down).normalize();
                // every other strip a hair further out, so that they overlap and never flicker
                corner.set(f.x()[a], f.y()[a], f.z()[a]).fma(-0.5F * s.width, across).fma(k % 3 * 0.12F, s.out);
                Vector3f wide = new Vector3f(across).mul(s.width);
                for (int r = 0; r < s.panels; r++) {
                    int i = a + r;
                    down.set(f.x()[i + 1] - f.x()[i], f.y()[i + 1] - f.y()[i], f.z()[i + 1] - f.z()[i]);
                    down.fma(-down.dot(across), across).normalize(s.length);
                    across.cross(down, normal).normalize();
                    boolean flipped = normal.dot(s.out) < 0;
                    if (flipped) normal.negate();
                    float from = Math.clamp(hidden / s.length - r, 0, 1);
                    if (from < 1) quad(corner, wide, down, normal, flipped, p.strips[k], r * s.length, s.width, s.length, new float[]{0, from, 1, from, 1, 1, 0, 1});
                    corner.add(down);
                }
            }
            stiff(shape, false, new Vector3f(0, tucked, -0.4F * tucked));
            if (f.cloth().cut == Cut.CAPE) clasp(f.cloth(), tucked);
        }

        /** Slide: how far the band under the chin has slid, in the frame of what it is on. */
        void stiff(Shape shape, boolean onHead, Vector3f slide) {
            for (int k = 0; k < shape.panels.size(); k++) {
                Panel q = shape.panels.get(k);
                if (q.onHead != onHead || q.kind == Panel.Kind.HIDDEN) continue;
                Vector3f corner = q.slides ? new Vector3f(q.corner).add(slide) : q.corner;
                for (float[] part : q.parts) quad(corner, q.across, q.down, q.normal, q.flipped, p.panels[k], 0, q.w, q.h, part);
            }
        }

        /** At: the texture's column and row, packed. */
        private void quad(Vector3f o, Vector3f u, Vector3f v, Vector3f n, boolean flipped, int at, int below, int w, int h) {
            quad(o, u, v, n, flipped, at, below, w, h, Panel.WHOLE);
        }

        /** The part of it between four corners, each so far across and so far down. */
        private void quad(Vector3f o, Vector3f u, Vector3f v, Vector3f n, boolean flipped, int at, int below, int w, int h, float[] part) {
            float in = 0.01F, u0 = ((at & 0xFFFF) + in) / p.width, u1 = ((at & 0xFFFF) + w - in) / p.width;
            float v0 = ((at >>> 16) + below + in) / p.height, v1 = ((at >>> 16) + below + h - in) / p.height;
            for (int face = 0; face < 2; face++) {
                boolean good = face == 0;
                float s = good ? 1 : -1;
                for (int k = 0; k < 4; k++) {
                    int c = good != flipped ? k : 3 - k;
                    float a = part[2 * c], b = part[2 * c + 1];
                    vertex(o.x + u.x * a + v.x * b, o.y + u.y * a + v.y * b, o.z + u.z * a + v.z * b, u0 + (u1 - u0) * a, v0 + (v1 - v0) * b,
                            n.x * s, n.y * s, n.z * s, good ? -1 : LINING);
                }
            }
        }

        private void vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz, int color) {
            to.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        }

        /** On the scarf, below the shoulder the cape hangs from. */
        private void clasp(Cloth cloth, float tucked) {
            float grow = cloth.armored ? Shape.ARMOR : 0;
            quad(new Vector3f(cloth.shape.side * 3.6F - 1.5F, -1 - grow * 0.7F + cloth.shape.loose + tucked, -5.3F - grow - 0.4F * tucked), new Vector3f(3, 0, 0), new Vector3f(0, 3, 0), new Vector3f(0, 0, -1), true, p.clasp, 0, 4, 4);
        }
    }
}
