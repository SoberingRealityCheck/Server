package dev.elysium.guide.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Progress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * The player's own field photographs, small square PNGs in gamedir/elysium-guide/(progress id)/, and the guide's own
 * picture of each region, which is the same for everybody.
 */
final class Photos {
    private static final Map<Path, Identifier> LOADED = new HashMap<>();

    static Path file(String book, String key) {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("elysium-guide").resolve(book)
                .resolve(key.replaceAll("[^a-zA-Z0-9_.-]", "_") + ".png");
    }

    /** Crops the current frame to the given share of its height, shift heights right of centre, and saves it at width x height. */
    static void take(String book, String key, double cropHeight, double shift, double centreY, int width, int height) {
        Path out = file(book, key);
        Screenshot.takeScreenshot(Minecraft.getInstance().gameRenderer.mainRenderTarget(), frame -> {
            try (frame; NativeImage small = new NativeImage(width, height, false)) {
                int h = (int) (frame.getHeight() * cropHeight);
                int w = Math.min(frame.getWidth(), h * width / height);
                h = w * height / width;
                int x = Math.max(0, Math.min(frame.getWidth() - w, (int) (frame.getWidth() / 2.0 + shift * frame.getHeight()) - w / 2));
                int y = Math.max(0, Math.min(frame.getHeight() - h, (int) (frame.getHeight() * centreY) - h / 2));
                frame.resizeSubRectTo(x, y, w, h, small);
                for (int py = 0; py < height; py++)
                    for (int px = 0; px < width; px++) small.setPixel(px, py, small.getPixel(px, py) | 0xff000000);
                Files.createDirectories(out.getParent());
                small.writeToFile(out);
                Minecraft.getInstance().execute(() -> drop(out));
            } catch (Exception e) {
                ElysiumGuide.LOG.warn("could not save photograph {}", out, e);
            }
        });
    }

    private static void drop(Path path) {
        Identifier old = LOADED.remove(path);
        if (old != null) Minecraft.getInstance().getTextureManager().release(old);
    }

    /** A picture taken before the animal was told apart by region has its old id. */
    private static Path before(String book, String key, Path path) {
        Progress p = ElysiumGuideClient.progress();
        if (p != null) for (var e : p.carried().entrySet())
            if (e.getValue().equals(key) && Files.exists(file(book, e.getKey()))) return file(book, e.getKey());
        return path;
    }

    /** The texture of a photograph, or null if there is none on this computer. */
    static Identifier get(String book, String key) {
        Path path = file(book, key);
        if (LOADED.containsKey(path)) return LOADED.get(path);
        Identifier id = null;
        Path from = Files.exists(path) ? path : before(book, key, path);
        if (Files.exists(from)) {
            try (InputStream in = Files.newInputStream(from)) {
                NativeImage image = NativeImage.read(in);
                id = ElysiumGuide.id("photo/" + Integer.toHexString(path.hashCode()));
                Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(path::toString, image));
            } catch (Exception e) {
                ElysiumGuide.LOG.warn("could not read photograph {}", path, e);
            }
        }
        LOADED.put(path, id);
        return id;
    }

    /** The size of a region's picture, regions/(ecoregion id).jpg in the assets. See tools/region_pictures. */
    static final int REGION_W = 384, REGION_H = 192;
    private static final Map<Integer, Identifier> REGIONS = new HashMap<>();

    /** The texture of a region's picture, or null if the guide has none. */
    static Identifier region(int eco) {
        if (REGIONS.containsKey(eco)) return REGIONS.get(eco);
        Identifier id = null;
        try (InputStream in = Photos.class.getResourceAsStream("/assets/elysium_guide/regions/" + eco + ".jpg")) {
            if (in != null) {
                NativeImage image = jpeg(in.readAllBytes());
                id = ElysiumGuide.id("region/" + eco);
                Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "region " + eco, image));
            }
        } catch (Exception e) {
            ElysiumGuide.LOG.warn("could not read the picture of region {}", eco, e);
        }
        REGIONS.put(eco, id);
        return id;
    }

    /** The game itself only reads PNG, and as PNG these would be five times as large. */
    private static NativeImage jpeg(byte[] file) throws IOException {
        ByteBuffer raw = MemoryUtil.memAlloc(file.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            raw.put(file).flip();
            IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), channels = stack.mallocInt(1);
            ByteBuffer pixels = STBImage.stbi_load_from_memory(raw, w, h, channels, 3);
            if (pixels == null) throw new IOException(STBImage.stbi_failure_reason());
            NativeImage image = new NativeImage(w.get(0), h.get(0), false);
            for (int y = 0, i = 0; y < image.getHeight(); y++)
                for (int x = 0; x < image.getWidth(); x++, i += 3)
                    image.setPixel(x, y, 0xff000000 | (pixels.get(i) & 255) << 16 | (pixels.get(i + 1) & 255) << 8 | pixels.get(i + 2) & 255);
            STBImage.stbi_image_free(pixels);
            return image;
        } finally {
            MemoryUtil.memFree(raw);
        }
    }

    private Photos() {}
}
