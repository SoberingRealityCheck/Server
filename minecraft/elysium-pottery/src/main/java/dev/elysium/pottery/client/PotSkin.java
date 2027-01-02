package dev.elysium.pottery.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.pottery.ElysiumPottery;
import dev.elysium.pottery.clay.Pot;
import dev.elysium.pottery.clay.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** One pot's panels and its place in a texture shared by many, so that a shelf of pots is drawn in one go. */
public final class PotSkin {
    private static final int SLOT = 64 * 2, ROW = 8;
    /** A place nobody has looked at for this long may go to another pot. */
    private static final long KEEP = 3000;

    private static final class Sheet {
        final DynamicTexture color, gloss;
        final RenderType plain, shine;
        final PotSkin[] in = new PotSkin[ROW * ROW];
        Sheet(int n) {
            color = new DynamicTexture("pottery " + n, SLOT * ROW, SLOT * ROW, true);
            gloss = new DynamicTexture("pottery gloss " + n, SLOT * ROW, SLOT * ROW, true);
            Identifier a = ElysiumPottery.id("pots/" + n), b = ElysiumPottery.id("gloss/" + n);
            Minecraft.getInstance().getTextureManager().register(a, color);
            Minecraft.getInstance().getTextureManager().register(b, gloss);
            plain = RenderTypes.entityCutoutCull(a); shine = RenderTypes.entityTranslucent(b);
        }
    }

    private static final List<Sheet> SHEETS = new ArrayList<>();
    private static final Map<Pot, PotSkin> BY_LOOK = new HashMap<>();
    /** The same pot object comes back frame after frame; this saves comparing its whole surface. */
    private static final Map<Pot, PotSkin> BY_OBJECT = new IdentityHashMap<>();

    public final Pot pot;
    private final Sheet sheet;
    /** For each panel its normal, then four corners of x, y, z, u, v, in blocks. */
    private final float[][] walls, hollow;
    private long seen;

    public static PotSkin of(Pot pot) {
        PotSkin s = BY_OBJECT.get(pot);
        if (s == null) {
            s = BY_LOOK.get(pot);
            if (s == null) s = bake(pot);
            if (BY_OBJECT.size() > 4096) BY_OBJECT.clear();
            BY_OBJECT.put(pot, s);
        }
        s.seen = Util.getMillis();
        return s;
    }

    /** This look won't be wanted again: a pot being worked has a new one many times a second. */
    static void done(Pot pot) { PotSkin s = BY_LOOK.get(pot); if (s != null) s.seen = 0; }

    private static PotSkin bake(Pot pot) {
        long now = Util.getMillis();
        for (Sheet s : SHEETS) for (int i = 0; i < s.in.length; i++) {
            PotSkin old = s.in[i];
            if (old != null && now - old.seen < KEEP) continue;
            if (old != null) { BY_LOOK.remove(old.pot); BY_OBJECT.values().removeIf(v -> v == old); }
            return s.in[i] = new PotSkin(pot, s, i % ROW * SLOT, i / ROW * SLOT);
        }
        Sheet s = new Sheet(SHEETS.size());
        SHEETS.add(s);
        return s.in[0] = new PotSkin(pot, s, 0, 0);
    }

    private PotSkin(Pot pot, Sheet sheet, int x0, int y0) {
        this.pot = pot; this.sheet = sheet;
        Shape shape = new Shape(pot, 2);
        try (NativeImage c = new NativeImage(SLOT, SLOT, false); NativeImage g = new NativeImage(SLOT, SLOT, false)) {
            for (int v = 0; v < SLOT; v++) for (int u = 0; u < SLOT; u++) {
                c.setPixel(u, v, shape.color[v * SLOT + u]);
                g.setPixel(u, v, glint(shape.color[v * SLOT + u], shape.gloss[v * SLOT + u] & 255));
            }
            var to = RenderSystem.getDevice().createCommandEncoder();
            to.writeToTexture(sheet.color.getTexture(), c.getPixelBytes(), 0, 0, x0, y0, SLOT, SLOT);
            to.writeToTexture(sheet.gloss.getTexture(), g.getPixelBytes(), 0, 0, x0, y0, SLOT, SLOT);
        }
        List<float[]> out = new ArrayList<>(), in = new ArrayList<>();
        for (Shape.Panel p : shape.panels) {
            float[] f = new float[23];
            System.arraycopy(p.normal, 0, f, 0, 3);
            for (int i = 0; i < 4; i++) {
                for (int k = 0; k < 3; k++) f[3 + i * 5 + k] = p.at[i][k] / 16;
                f[6 + i * 5] = (x0 + p.uv[i][0]) / (SLOT * ROW); f[7 + i * 5] = (y0 + p.uv[i][1]) / (SLOT * ROW);
            }
            (p.part == Shape.Part.IN || p.part == Shape.Part.FLOOR ? in : out).add(f);
        }
        walls = out.toArray(float[][]::new); hollow = in.toArray(float[][]::new);
        BY_LOOK.put(pot, this);
    }

    /**
     * @param eye where the looker is, from the foot of the pot, in the pot's own turn; or null
     * @param tint  the colour it is seen in: -1 as it is, otherwise red hot
     * @param still  the eye is only good for the shine, as in a hand or a slot, and every side is drawn
     * @param toLight the same for the light, which only says which way; null for no shine
     */
    public void submit(PoseStack pose, SubmitNodeCollector to, int light, int overlay, int tint, Vector3f eye, boolean still, Vector3f toLight, boolean inside) {
        to.submitCustomGeometry(pose, sheet.plain, (at, v) -> {
            Vector3f from = still || Shadows.drawing() ? null : eye;                 // a shadow needs the sides nobody sees
            for (float[] p : walls) if (faces(p, from)) quad(at, v, p, tint, light, overlay);
            if (inside) for (float[] p : hollow) if (faces(p, from)) quad(at, v, p, tint, light, overlay);
        });
        if (toLight == null || eye == null || pot.firing() == null || pot.coats().isEmpty()) return;
        Vector3f half = new Vector3f(eye).normalize().add(toLight).normalize();
        to.submitCustomGeometry(pose, sheet.shine, (at, v) -> {
            if (Shadows.drawing()) return;
            shine(at, v, walls, half, light, 135);
            if (inside) shine(at, v, hollow, half, light, 70);
        });
    }

    /** Glaze shines in its own colour, only paler, and the darker it is the less: white over black would look like grey paint. */
    private static int glint(int c, int gloss) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        float bright = (.3f * r + .59f * g + .11f * b) / 255;
        return (int) (gloss * (.4f + .6f * bright)) << 24 | r + (255 - r) * 5 / 9 << 16 | g + (255 - g) * 5 / 9 << 8 | b + (255 - b) * 5 / 9;
    }

    private static boolean faces(float[] p, Vector3f eye) {
        return eye == null || p[0] * (eye.x - p[3]) + p[1] * (eye.y - p[4]) + p[2] * (eye.z - p[5]) > 0;
    }

    /** The glint on glaze, a streak on each panel, brightest where the panel would mirror the light. */
    private static void shine(PoseStack.Pose at, VertexConsumer v, float[][] panels, Vector3f half, int light, int most) {
        for (float[] p : panels) {
            float d = p[0] * half.x + p[1] * half.y + p[2] * half.z;
            if (d < .8f) continue;
            int a = (int) (most * Math.pow((d - .8f) / .2f, 1.6));
            if (a > 6) quad(at, v, p, a << 24 | 0xFFFFFF, light, OverlayTexture.NO_OVERLAY);
        }
    }

    /** A shelf of pots is some ten thousand of these a frame, so the sums are done here, once for all four corners. */
    private static void quad(PoseStack.Pose at, VertexConsumer v, float[] p, int color, int light, int overlay) {
        Matrix4f m = at.pose();
        at.transformNormal(p[0], p[1], p[2], N);
        for (int i = 3; i < 23; i += 5) {
            float x = p[i], y = p[i + 1], z = p[i + 2];
            v.addVertex(m.m00() * x + m.m10() * y + m.m20() * z + m.m30(), m.m01() * x + m.m11() * y + m.m21() * z + m.m31(), m.m02() * x + m.m12() * y + m.m22() * z + m.m32(),
                    color, p[i + 3], p[i + 4], overlay, light, N.x, N.y, N.z);
        }
    }
    private static final Vector3f N = new Vector3f();
}
