package dev.elysium.robots.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The parts of one machine, from the json that tools/gen_models.py writes: boxes about each part's own joint, in blocks. */
final class Shape {
    private record Quad(Vector3f[] at, float[] uv, Vector3f normal) {}

    private final Map<String, List<Quad>> parts = new HashMap<>();

    static Shape load(String name) {
        try (Reader r = new InputStreamReader(Shape.class.getResourceAsStream("/assets/elysium_robots/" + name + ".json"), StandardCharsets.UTF_8)) {
            JsonObject m = JsonParser.parseReader(r).getAsJsonObject();
            float w = m.get("width").getAsFloat(), h = m.get("height").getAsFloat();
            Shape s = new Shape();
            for (var part : m.getAsJsonObject("parts").entrySet()) {
                List<Quad> quads = new ArrayList<>();
                for (JsonElement e : part.getValue().getAsJsonArray()) {
                    float[] b = new float[8];
                    for (int i = 0; i < 8; i++) b[i] = e.getAsJsonArray().get(i).getAsFloat();
                    box(quads, b, w, h);
                }
                s.parts.put(part.getKey(), quads);
            }
            return s;
        } catch (IOException e) {
            throw new UncheckedIOException(name, e);
        }
    }

    private static void box(List<Quad> out, float[] b, float tw, float th) {
        float x = b[0] / 16, y = b[1] / 16, z = b[2] / 16, w = b[3] / 32, h = b[4] / 32, d = b[5] / 32, W = b[3], H = b[4], D = b[5], u = b[6], v = b[7];
        Vector3f c = new Vector3f(x, y, z);
        // corner, along the texture's width, along its height, normal; then where on the sheet and how big
        quad(out, c, -w, h, d, 2 * w, 0, 0, 0, -2 * h, 0, 0, 0, 1, u + D, v + D, W, H, tw, th);
        quad(out, c, w, h, -d, -2 * w, 0, 0, 0, -2 * h, 0, 0, 0, -1, u + 2 * D + W, v + D, W, H, tw, th);
        quad(out, c, w, h, d, 0, 0, -2 * d, 0, -2 * h, 0, 1, 0, 0, u + D + W, v + D, D, H, tw, th);
        quad(out, c, -w, h, -d, 0, 0, 2 * d, 0, -2 * h, 0, -1, 0, 0, u, v + D, D, H, tw, th);
        quad(out, c, -w, h, -d, 2 * w, 0, 0, 0, 0, 2 * d, 0, 1, 0, u + D, v, W, D, tw, th);
        quad(out, c, -w, -h, d, 2 * w, 0, 0, 0, 0, -2 * d, 0, -1, 0, u + D + W, v, W, D, tw, th);
    }

    private static void quad(List<Quad> out, Vector3f c, float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz,
                             float nx, float ny, float nz, float u, float v, float fw, float fh, float tw, float th) {
        Vector3f o = new Vector3f(ox, oy, oz).add(c), a = new Vector3f(ux, uy, uz), b = new Vector3f(vx, vy, vz);
        // wound so that the side the normal is on is the front
        Vector3f[] at = {o, new Vector3f(o).add(b), new Vector3f(o).add(b).add(a), new Vector3f(o).add(a)};
        float u0 = u / tw, v0 = v / th, u1 = (u + fw) / tw, v1 = (v + fh) / th;
        out.add(new Quad(at, new float[] {u0, v0, u0, v1, u1, v1, u1, v0}, new Vector3f(nx, ny, nz)));
    }

    void draw(String part, Matrix4f m, PoseStack.Pose pose, VertexConsumer to, int color, int light, int overlay) {
        Vector3f p = new Vector3f(), n = new Vector3f();
        for (Quad q : parts.get(part)) {
            m.transformDirection(q.normal, n).normalize();
            for (int i = 0; i < 4; i++) {
                m.transformPosition(q.at[i], p);
                to.addVertex(pose, p.x, p.y, p.z).setColor(color).setUv(q.uv[i * 2], q.uv[i * 2 + 1]).setOverlay(overlay).setLight(light).setNormal(pose, n.x, n.y, n.z);
            }
        }
    }
}
