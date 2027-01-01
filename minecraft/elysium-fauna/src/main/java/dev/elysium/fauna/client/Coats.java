package dev.elysium.fauna.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.elysium.fauna.ElysiumFauna;
import dev.elysium.fauna.Forms;
import dev.elysium.guide.Almanac;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Paints an animal's own texture in the coat of its form, the first time one is on screen. tools/sheet.sh draws the coats of a region
 * without the game.
 */
public final class Coats {
    /** A form, and which of a few shades of it this animal is. */
    public record Worn(Forms.Form form, int shade) {}

    private static final RenderStateDataKey<Worn> KEY = RenderStateDataKey.create(() -> "elysium_fauna:coat");
    public static final int SHADES = 4;

    private record Key(String form, int shade, Identifier base) {}
    private static final Map<Key, Identifier> PAINTED = new HashMap<>();
    private static Worn last;
    private static int next;
    private static boolean winter;

    public static void dress(Entity e, EntityRenderState state) {
        Forms.Form form = Forms.get(ElysiumFauna.form(e));
        Worn worn = form == null ? null : new Worn(form, (int) (e.getUUID().getMostSignificantBits() >>> 20) & SHADES - 1);
        FabricRenderState data = (FabricRenderState) state;
        if (worn != null || data.getData(KEY) != null) data.setData(KEY, worn);
    }

    /** The painted texture for what is being drawn, or the animal's own. */
    public static Identifier of(EntityRenderState state, Identifier base) {
        Worn worn = base == null ? null : ((FabricRenderState) state).getData(KEY);
        last = worn;
        if (worn == null) return base;
        Key key = new Key(worn.form.id(), worn.shade, base);
        Identifier done = PAINTED.get(key);
        if (done == null) PAINTED.put(key, done = paint(worn, base));
        return done;
    }

    /** The same for a layer over the animal drawn last. */
    public static Identifier again(Identifier base) {
        Worn worn = last;
        return worn == null ? base : PAINTED.computeIfAbsent(new Key(worn.form.id(), worn.shade, base), k -> paint(worn, base));
    }

    static void forget() {
        for (var e : PAINTED.entrySet()) if (!e.getValue().equals(e.getKey().base)) Minecraft.getInstance().getTextureManager().release(e.getValue());
        PAINTED.clear();
    }

    /** Hares turn white from early November to early April. */
    static void season(ClientLevel level) {
        if (level.getGameTime() % 40 != 0) return;
        int term = Almanac.term(level);
        boolean now = term >= 0 && (term <= 3 || term >= 18);
        if (now == winter) return;
        winter = now;
        PAINTED.entrySet().removeIf(e -> {
            Forms.Form f = Forms.get(e.getKey().form);
            if (f == null || f.coat().winter() == null) return false;
            if (!e.getValue().equals(e.getKey().base)) Minecraft.getInstance().getTextureManager().release(e.getValue());
            return true;
        });
    }

    private static Identifier paint(Worn worn, Identifier base) {
        Forms.Form form = worn.form;
        String from = form.coat().winter() != null && winter ? form.coat().winter() : form.coat().texture();
        Identifier source = base;
        if (from != null && !base.getPath().contains("/baby_")) {   // young ones have a texture of their own beside it
            source = Identifier.parse(from);
            if (base.getPath().endsWith("_baby.png")) source = source.withPath(p -> p.replace(".png", "_baby.png"));
        }
        var found = Minecraft.getInstance().getResourceManager().getResource(source);
        if (found.isEmpty() && source != base) found = Minecraft.getInstance().getResourceManager().getResource(base);
        if (found.isEmpty()) return base;
        try (InputStream in = found.get().open()) {
            NativeImage image = NativeImage.read(in);
            if (image.getHeight() > image.getWidth() && found.get().metadata().getSection(AnimationMetadataSection.TYPE).isPresent()) {
                NativeImage first = new NativeImage(image.getWidth(), image.getWidth(), false);    // an animated texture: its first picture, which every one of them shares
                for (int y = 0; y < first.getHeight(); y++) for (int x = 0; x < first.getWidth(); x++) first.setPixel(x, y, image.getPixel(x, y));
                image.close();
                image = first;
            }
            NativeImage coat = image;
            int[] pixels = image.getPixels();
            Paint.coat(pixels, image.getWidth(), image.getHeight(), form, worn.shade, source.toString());
            for (int i = 0; i < pixels.length; i++) image.setPixel(i % image.getWidth(), i / image.getWidth(), pixels[i]);
            Identifier id = Identifier.fromNamespaceAndPath("elysium_fauna", "coat/" + next++);
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> form.id() + " " + worn.shade, coat));
            return id;
        } catch (Exception e) {
            ElysiumFauna.LOG.warn("cannot paint {} on {}", form.id(), base, e);
            return base;
        }
    }

    private Coats() {}
}
