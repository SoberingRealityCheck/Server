package dev.elysium.routes.client;

import com.mojang.blaze3d.platform.NativeImage;
import folk.sisby.antique_atlas.MarkerTexture;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/** The color of a marker that was given none: what its picture looks like from afar, its strongest colors counting most. */
final class Tints {
    private static final int STEEL = 0xA9BDBF;
    private static final Map<Identifier, Integer> KNOWN = new HashMap<>();

    static int of(MarkerTexture sign) { return KNOWN.computeIfAbsent(sign.id(), Tints::read); }

    private static int read(Identifier id) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(id); NativeImage image = NativeImage.read(in)) {
            double red = 0, green = 0, blue = 0, all = 0;
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int c = image.getPixel(x, y), r = ARGB.red(c), g = ARGB.green(c), b = ARGB.blue(c);
                int most = Math.max(r, Math.max(g, b)), least = Math.min(r, Math.min(g, b));
                double counts = ARGB.alpha(c) / 255.0 * (most - least) * (most - least) * most;
                red += r * counts; green += g * counts; blue += b * counts; all += counts;
            }
            if (all < 1) return STEEL;
            // Bright enough to glow.
            double up = 235 * all / Math.max(red, Math.max(green, blue)) / all;
            return ARGB.color(0, (int) (red * up), (int) (green * up), (int) (blue * up));
        } catch (IOException | RuntimeException gone) {
            return STEEL;
        }
    }
}
