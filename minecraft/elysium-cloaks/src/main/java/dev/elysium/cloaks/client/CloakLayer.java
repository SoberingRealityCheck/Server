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

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/** Draws what is on the back: cloth, or a folded glider. (Elytra are drawn by the game's own layer; see WingsLayerMixin.) */
final class CloakLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    private static final Identifier WOOL = Identifier.withDefaultNamespace("textures/block/white_wool.png");
    /** Half the thickness of the cloth, in pixels, and how dark its inside is. */
    private static final float HALF = 0.08F;
    private static final int LINING = 0xFFB4ACA8;
    private static final int KEPT = 64;
    /** Rows of each cut that its mantle hides, which are left out. */
    private static final int[] UNDER_MANTLE = {0, 1, 0};

    private record Key(Cut cut, int weave, int color, boolean hoodUp) {}

    private record Painted(Identifier id, int width, int height, int[] tops) {}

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
            out.submitCustomGeometry(stack, RenderTypes.entityCutoutCull(p.id), (pose, to) -> new Sheets(pose, to, p, light, overlay).all(f));
        } else {
            boolean over = !state.chestEquipment.isEmpty();
            stack.translate(0, 0.36F, over ? 0.24F : 0.18F);
            stack.mulPose(Axis.ZP.rotationDegrees(135));
            stack.scale(0.85F, 0.85F, 0.85F);
            back.folded.submit(stack, out, light, overlay, state.outlineColor);
        }
        stack.popPose();
        if (back.cloth != null && back.cloth.cloth().hoodUp) {
            stack.pushPose();
            getParentModel().head.translateAndRotate(stack);
            stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
            Painted p = painted(back.cloth.cloth(), back.color);
            out.submitCustomGeometry(stack, RenderTypes.entityCutoutCull(p.id), (pose, to) -> new Sheets(pose, to, p, light, overlay).trims(back.cloth.cloth(), true));
            stack.popPose();
        }
    }

    private static Painted painted(Cloth cloth, int color) {
        Key key = new Key(cloth.cut, cloth.weave, color, cloth.hoodUp);
        Painted have = PAINTED.get(key);
        if (have != null) return have;
        Weave w = new Weave(cloth, color, wool());
        NativeImage image = new NativeImage(w.width, w.height, false);
        for (int y = 0; y < w.height; y++) for (int x = 0; x < w.width; x++) image.setPixel(x, y, w.argb[y * w.width + x]);
        Identifier id = ElysiumCloaks.id("woven/" + cloth.cut.id + "_" + Integer.toHexString(cloth.weave) + "_" + Integer.toHexString(color) + (cloth.hoodUp ? "_up" : ""));
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
        Painted p = new Painted(id, w.width, w.height, w.tops);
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

    /** Writes grids of points as cloth with two sides. */
    private record Sheets(PoseStack.Pose pose, VertexConsumer to, Painted p, int light, int overlay) {
        void all(Cloth.Frame f) {
            Shape s = f.cloth().shape;
            grid(s.rows, s.cols, f.x(), f.y(), f.z(), f.nx(), f.ny(), f.nz(), 0, UNDER_MANTLE[f.cloth().cut.ordinal()]);
            trims(f.cloth(), false);
            if (f.cloth().trims.length > 0) clasp(f.cloth());
        }

        void trims(Cloth cloth, boolean onHead) {
            Trim[] trims = cloth.trims;
            for (int i = 0; i < trims.length; i++) {
                Trim t = trims[i];
                if (t.onHead != onHead) continue;
                float[] nx = new float[t.x.length], ny = new float[nx.length], nz = new float[nx.length];
                Cloth.normals(t.rows, t.cols, t.x, t.y, t.z, nx, ny, nz);
                if (t.onHead) {                                          // its two sides meet in one line behind
                    for (int k = t.x.length - t.cols; k < t.x.length; k++) {
                        nx[k] = ny[k] = 0;
                        nz[k] = 1;
                    }
                }
                for (int r = 0; r < t.rows; r++) {                       // both ends of a full ring face the same way
                    int from = r * t.cols, end = from + t.cols - 1;
                    if (t.onHead || t.x[from] != t.x[end] || t.z[from] != t.z[end]) continue;
                    nx[from] = nx[end] = 0;
                    ny[from] = ny[end] = (ny[from] + ny[end]) / 2;
                    nz[from] = nz[end] = (nz[from] + nz[end]) / 2;
                }
                grid(t.rows, t.cols, t.x, t.y, t.z, nx, ny, nz, p.tops[i], 0);
            }
        }

        private void grid(int rows, int cols, float[] x, float[] y, float[] z, float[] nx, float[] ny, float[] nz, int top, int first) {
            float du = (float) Weave.CELL / p.width, dv = (float) Weave.CELL / p.height, v0 = (float) top / p.height;
            float in = 0.02F / Math.max(p.width, p.height);          // never the dots outside the piece
            for (int r = first; r < rows - 1; r++) {
                for (int c = 0; c < cols - 1; c++) {
                    int a = r * cols + c, b = a + 1, d = a + cols, e = d + 1;
                    float u = c * du + in, v = v0 + r * dv + in;
                    point(x, y, z, nx, ny, nz, a, u, v, 1);
                    point(x, y, z, nx, ny, nz, b, u + du - 2 * in, v, 1);
                    point(x, y, z, nx, ny, nz, e, u + du - 2 * in, v + dv - 2 * in, 1);
                    point(x, y, z, nx, ny, nz, d, u, v + dv - 2 * in, 1);
                    point(x, y, z, nx, ny, nz, d, u, v + dv - 2 * in, -1);
                    point(x, y, z, nx, ny, nz, e, u + du - 2 * in, v + dv - 2 * in, -1);
                    point(x, y, z, nx, ny, nz, b, u + du - 2 * in, v, -1);
                    point(x, y, z, nx, ny, nz, a, u, v, -1);
                }
            }
        }

        private void point(float[] x, float[] y, float[] z, float[] nx, float[] ny, float[] nz, int i, float u, float v, int side) {
            float h = HALF * side;
            vertex(x[i] + nx[i] * h, y[i] + ny[i] * h, z[i] + nz[i] * h, u, v, nx[i] * side, ny[i] * side, nz[i] * side, side > 0 ? -1 : LINING);
        }

        private void vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz, int color) {
            to.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
        }

        private void clasp(Cloth cloth) {
            boolean cape = cloth.cut == Cut.CAPE;
            float grow = cloth.armored ? Trim.ARMOR : 0, s = cape ? 1.6F : 2, x0 = cape ? 2.4F - s : -s, y0 = (cape ? 0.4F : 0.7F) - grow * 0.7F, z = (cape ? -5.3F : -5.2F) - grow;
            float v0 = (float) p.tops[p.tops.length - 1] / p.height, v1 = v0 + 4F / p.height, u1 = 4F / p.width;
            vertex(x0, y0, z, u1, v0, 0, 0, -1, -1);
            vertex(x0, y0 + 2 * s, z, u1, v1, 0, 0, -1, -1);
            vertex(x0 + 2 * s, y0 + 2 * s, z, 0, v1, 0, 0, -1, -1);
            vertex(x0 + 2 * s, y0, z, 0, v0, 0, 0, -1, -1);
        }
    }
}
