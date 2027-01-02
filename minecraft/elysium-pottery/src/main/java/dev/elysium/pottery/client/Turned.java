package dev.elysium.pottery.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Eight-sided discs and posts, the same as a pot's sides, with a block's texture at its own size. Lengths in pixels. */
final class Turned {
    private Turned() {}

    static void disc(PoseStack.Pose at, VertexConsumer v, float r, float y0, float y1, int color, int light) {
        for (int s = 0; s < 8; s++) {
            float ax = x(r, s), az = z(r, s), bx = x(r, s + 1), bz = z(r, s + 1), n = (float) Math.PI * (2 * s + 1) / 8;
            float nx = (float) Math.cos(n), nz = (float) Math.sin(n), half = (float) (r * Math.tan(Math.PI / 8));
            at(at, v, ax, y1, az, 8 - half, 8 - y1 + y0, color, light, nx, 0, nz); at(at, v, bx, y1, bz, 8 + half, 8 - y1 + y0, color, light, nx, 0, nz);
            at(at, v, bx, y0, bz, 8 + half, 8, color, light, nx, 0, nz); at(at, v, ax, y0, az, 8 - half, 8, color, light, nx, 0, nz);
        }
        lid(at, v, r, y1, 1, color, light);
        lid(at, v, r, y0, -1, color, light);
    }

    /** A level eight-sided face, looking up or down. */
    static void lid(PoseStack.Pose at, VertexConsumer v, float r, float y, int up, int color, int light) {
        for (int s = 0; s < 8; s += 2) {
            int a = up > 0 ? s : s + 2, c = up > 0 ? s + 2 : s;
            at(at, v, 0, y, 0, 8, 8, color, light, 0, up, 0);
            at(at, v, x(r, c), y, z(r, c), 8 + x(r, c), 8 + z(r, c), color, light, 0, up, 0);
            at(at, v, x(r, s + 1), y, z(r, s + 1), 8 + x(r, s + 1), 8 + z(r, s + 1), color, light, 0, up, 0);
            at(at, v, x(r, a), y, z(r, a), 8 + x(r, a), 8 + z(r, a), color, light, 0, up, 0);
        }
    }

    /** A level face of any outline, looking up. */
    static void level(PoseStack.Pose at, VertexConsumer v, float[] x, float[] z, float y, int light) {
        int n = x.length;
        for (int s = 0; s < n; s += 2) {
            at(at, v, 0, y, 0, 8, 8, -1, light, 0, 1, 0);
            for (int k : new int[]{(s + 2) % n, s + 1, s}) at(at, v, x[k], y, z[k], 8 + x[k], 8 + z[k], -1, light, 0, 1, 0);
        }
    }

    /** A box whose texture keeps a block's scale. */
    static void box(PoseStack.Pose at, VertexConsumer v, float x0, float y0, float z0, float x1, float y1, float z1, int c, int light) {
        float w = Math.min(16, x1 - x0), h = Math.min(16, y1 - y0), d = Math.min(16, z1 - z0);
        at(at, v, x0, y1, z0, 0, 0, c, light, 0, 0, -1); at(at, v, x1, y1, z0, w, 0, c, light, 0, 0, -1); at(at, v, x1, y0, z0, w, h, c, light, 0, 0, -1); at(at, v, x0, y0, z0, 0, h, c, light, 0, 0, -1);
        at(at, v, x1, y1, z1, 0, 0, c, light, 0, 0, 1); at(at, v, x0, y1, z1, w, 0, c, light, 0, 0, 1); at(at, v, x0, y0, z1, w, h, c, light, 0, 0, 1); at(at, v, x1, y0, z1, 0, h, c, light, 0, 0, 1);
        at(at, v, x0, y1, z1, 0, 0, c, light, -1, 0, 0); at(at, v, x0, y1, z0, 0, d, c, light, -1, 0, 0); at(at, v, x0, y0, z0, h, d, c, light, -1, 0, 0); at(at, v, x0, y0, z1, h, 0, c, light, -1, 0, 0);
        at(at, v, x1, y1, z0, 0, 0, c, light, 1, 0, 0); at(at, v, x1, y1, z1, 0, d, c, light, 1, 0, 0); at(at, v, x1, y0, z1, h, d, c, light, 1, 0, 0); at(at, v, x1, y0, z0, h, 0, c, light, 1, 0, 0);
        at(at, v, x0, y1, z0, 0, 0, c, light, 0, 1, 0); at(at, v, x0, y1, z1, 0, d, c, light, 0, 1, 0); at(at, v, x1, y1, z1, w, d, c, light, 0, 1, 0); at(at, v, x1, y1, z0, w, 0, c, light, 0, 1, 0);
    }
    /** The inside of a square hole from front to back. */
    static void tube(PoseStack.Pose at, VertexConsumer v, float x0, float y0, float x1, float y1, float z0, float z1, int c, int light) {
        float d = z1 - z0;
        at(at, v, x0, y0, z0, 0, x0, c, light, 0, 1, 0); at(at, v, x0, y0, z1, d, x0, c, light, 0, 1, 0); at(at, v, x1, y0, z1, d, x1, c, light, 0, 1, 0); at(at, v, x1, y0, z0, 0, x1, c, light, 0, 1, 0);
        at(at, v, x1, y1, z0, 0, x1, c, light, 0, -1, 0); at(at, v, x1, y1, z1, d, x1, c, light, 0, -1, 0); at(at, v, x0, y1, z1, d, x0, c, light, 0, -1, 0); at(at, v, x0, y1, z0, 0, x0, c, light, 0, -1, 0);
        at(at, v, x0, y1, z0, 0, 16 - y1, c, light, 1, 0, 0); at(at, v, x0, y1, z1, d, 16 - y1, c, light, 1, 0, 0); at(at, v, x0, y0, z1, d, 16 - y0, c, light, 1, 0, 0); at(at, v, x0, y0, z0, 0, 16 - y0, c, light, 1, 0, 0);
        at(at, v, x1, y0, z0, 0, 16 - y0, c, light, -1, 0, 0); at(at, v, x1, y0, z1, d, 16 - y0, c, light, -1, 0, 0); at(at, v, x1, y1, z1, d, 16 - y1, c, light, -1, 0, 0); at(at, v, x1, y1, z0, 0, 16 - y1, c, light, -1, 0, 0);
    }
    /** A face toward the front of a block, at a depth. */
    static void face(PoseStack.Pose at, VertexConsumer v, float x0, float y0, float x1, float y1, float z, int c, int light) {
        at(at, v, x0, y0, z, x0, 16 - y0, c, light, 0, 0, -1); at(at, v, x0, y1, z, x0, 16 - y1, c, light, 0, 0, -1); at(at, v, x1, y1, z, x1, 16 - y1, c, light, 0, 0, -1); at(at, v, x1, y0, z, x1, 16 - y0, c, light, 0, 0, -1);
    }
    /** An upright sheet of a picture from the blocks' own atlas. */
    static void sheet(PoseStack.Pose at, VertexConsumer v, float x0, float y0, float x1, float y1, float z, net.minecraft.client.renderer.texture.TextureAtlasSprite s, int c, int light) {
        float[][] q = {{x0, y0, s.getU0(), s.getV1()}, {x0, y1, s.getU0(), s.getV0()}, {x1, y1, s.getU1(), s.getV0()}, {x1, y0, s.getU1(), s.getV1()}};
        for (float[] p : q) at(at, v, p[0], p[1], z, p[2] * 16, p[3] * 16, c, light, 0, 1, 0);
    }

    private static float x(float r, int s) { return (float) (r / Math.cos(Math.PI / 8) * Math.cos(Math.PI * s / 4)); }
    private static float z(float r, int s) { return (float) (r / Math.cos(Math.PI / 8) * Math.sin(Math.PI * s / 4)); }

    private static void at(PoseStack.Pose at, VertexConsumer v, float x, float y, float z, float tu, float tv, int color, int light, float nx, float ny, float nz) {
        v.addVertex(at, x / 16, y / 16, z / 16).setColor(color).setUv(tu / 16, tv / 16).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(at, nx, ny, nz);
    }
}
