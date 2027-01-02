package dev.elysium.routes.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.elysium.routes.ElysiumRoutes;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/**
 * The atlas's pictures as the sky table throws them: what is ink and paper in the book is shade and light here. Every picture goes by the same rule when it is
 * first drawn, so that a new one, or a resource pack's, needs nothing of its own.
 */
public final class Lights {
    private static final Map<Identifier, Identifier> PLAIN = new HashMap<>(), TINTED = new HashMap<>();
    private static int made;

    private Lights() { }

    public static boolean on() { return Minecraft.getInstance().gui.screen() instanceof RouteScreen s && s.sky(); }

    /** Pictures may have changed since the last time a table was opened. */
    static void forget() {
        for (Map<Identifier, Identifier> all : java.util.List.of(PLAIN, TINTED)) {
            all.forEach((was, now) -> { if (!now.equals(was)) Minecraft.getInstance().getTextureManager().release(now); });
            all.clear();
        }
    }

    private static boolean grey(int tint) { return ARGB.red(tint) == ARGB.green(tint) && ARGB.green(tint) == ARGB.blue(tint); }

    /** What to draw in place of a picture that is to be drawn in this tint. */
    public static Identifier of(Identifier picture, int tint) {
        boolean plain = grey(tint);
        return (plain ? PLAIN : TINTED).computeIfAbsent(picture, id -> make(id, plain));
    }
    /** A color somebody chose stays as it is. Only the darkest are lifted until they can be seen against the glass. */
    public static int tint(int tint) {
        int most = Math.max(ARGB.red(tint), Math.max(ARGB.green(tint), ARGB.blue(tint)));
        if (grey(tint) || most >= 120) return tint;
        return ARGB.color(ARGB.alpha(tint), ARGB.red(tint) * 120 / most, ARGB.green(tint) * 120 / most, ARGB.blue(tint) * 120 / most);
    }

    private static Identifier make(Identifier id, boolean plain) {
        NativeImage image;
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(id)) { image = NativeImage.read(in); } catch (IOException | RuntimeException none) { return id; }
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int c = image.getPixel(x, y), r = ARGB.red(c), g = ARGB.green(c), b = ARGB.blue(c);
            // A strong color is no shade, however dark it is to the eye: red ink has to glow as well.
            float seen = Math.max(0.3f * r + 0.59f * g + 0.11f * b, 0.8f * Math.max(r, Math.max(g, b))) / 255, light = Math.clamp((seen - 0.2f) / 0.65f, 0, 1);
            int alpha = (int) (ARGB.alpha(c) * (0.72f + 0.28f * light));
            int to = plain ? ARGB.srgbLerp(light, 0xFF000000 | Glow.DARK, 0xFF000000 | Glow.LIGHT) : ARGB.srgbLerp(0.65f + 0.35f * light, 0xFF000000, 0xFFFFFFFF);
            image.setPixel(x, y, ARGB.color(alpha, to));
        }
        Identifier now = ElysiumRoutes.id("light/" + made++);
        Minecraft.getInstance().getTextureManager().register(now, new DynamicTexture(now::toString, image));
        return now;
    }
}
