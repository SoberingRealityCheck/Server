package dev.elysium.armor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.trim.ArmorTrim;

/** The armor shapes, by the id of the equipment asset they replace, and their textures in any dye and trim. */
public final class ArmorModels {
    /** What a shape hangs from. The two tails hang from the belt and follow the legs. */
    public enum Part { HEAD, BODY, RARM, LARM, RLEG, LLEG, TAILF, TAILB }

    /** Each face: four corners of x, y, z (pixels from the part's joint), u, v (0..1), then the normal. */
    public static final int FACE = 23;

    public record Shape(Identifier id, Map<EquipmentSlot, Map<Part, float[]>> pieces) {}

    /** A worn look: dye -1 is the designed cloth, trim "" is none. */
    private record Dyed(Identifier shape, int color, String trim, String pattern) {}

    private static final int KEPT = 96;
    private static final Map<Identifier, Shape> SHAPES = new HashMap<>();
    private static final Map<Dyed, Identifier> DYED = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Dyed, Identifier> eldest) {
            if (size() <= KEPT) return false;
            release(eldest.getValue());
            return true;
        }
    };

    /** A pattern that paints fewer pixels than this on a piece (a brow band on a mouth mask) runs along its edges instead. */
    private static final int ENOUGH = 10;

    private ArmorModels() {}

    private static void release(Identifier look) {
        if (look.getPath().startsWith("worn/")) Minecraft.getInstance().getTextureManager().release(look);
    }

    public static Shape of(Identifier asset) { return SHAPES.get(asset); }

    static void load(ResourceManager manager) {
        DYED.values().forEach(ArmorModels::release);
        DYED.clear();
        SHAPES.clear();
        try (Reader in = manager.openAsReader(ElysiumArmor.id("armor_sets.json"))) {
            for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                try {
                    SHAPES.put(Identifier.parse(e.getKey()), read(manager, e.getValue().getAsString()));
                } catch (Exception broken) {                           // that set keeps its ordinary look
                    ElysiumArmor.LOG.error("armor shape {} not loaded", e.getKey(), broken);
                }
            }
        } catch (IOException e) {
            ElysiumArmor.LOG.error("no armor shapes", e);
        }
    }

    private static Shape read(ResourceManager manager, String name) throws IOException {
        JsonObject root;
        try (Reader in = manager.openAsReader(ElysiumArmor.id("models/armor/" + name + ".json"))) { root = JsonParser.parseReader(in).getAsJsonObject(); }
        float w = root.getAsJsonArray("size").get(0).getAsFloat(), h = root.getAsJsonArray("size").get(1).getAsFloat();
        Map<EquipmentSlot, Map<Part, float[]>> pieces = new EnumMap<>(EquipmentSlot.class);
        for (Map.Entry<String, JsonElement> piece : root.getAsJsonObject("pieces").entrySet()) {
            Map<Part, float[]> parts = new EnumMap<>(Part.class);
            for (Map.Entry<String, JsonElement> part : piece.getValue().getAsJsonObject().entrySet()) {
                JsonArray faces = part.getValue().getAsJsonArray();
                float[] all = new float[faces.size() * FACE];
                for (int f = 0; f < faces.size(); f++) {
                    JsonArray face = faces.get(f).getAsJsonArray();
                    for (int i = 0; i < FACE; i++) {
                        float v = face.get(i).getAsFloat();
                        all[f * FACE + i] = i >= 20 ? v : i % 5 == 3 ? v / w : i % 5 == 4 ? v / h : v;
                    }
                }
                parts.put(Part.valueOf(part.getKey().toUpperCase(Locale.ROOT)), all);
            }
            pieces.put(EquipmentSlot.byName(piece.getKey()), parts);
        }
        return new Shape(ElysiumArmor.id(name), pieces);
    }

    /** The texture of a set as designed. */
    public static Identifier plain(Shape shape) { return shape.id.withPath(p -> "textures/armor/" + p + ".png"); }

    /** The same with its cloth in a dye and a trim's pattern laid over it; null for none. */
    public static Identifier look(Shape shape, DyedItemColor dye, ArmorTrim trim, ResourceKey<EquipmentAsset> asset) {
        if (dye == null && trim == null) return plain(shape);
        Dyed key = new Dyed(shape.id, dye == null ? -1 : dye.rgb() & 0xFFFFFF,
                trim == null ? "" : trim.material().value().assets().assetId(asset).suffix(),
                trim == null ? "" : trim.pattern().value().assetId().toString());
        Identifier have = DYED.get(key);
        if (have != null) return have;
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        Identifier id;
        try (InputStream a = manager.open(plain(shape)); InputStream b = manager.open(shape.id.withPath(p -> "textures/armor/" + p + "_cloth.png"));
             NativeImage mask = NativeImage.read(b)) {
            NativeImage image = NativeImage.read(a);
            if (key.color >= 0) {
                int[] shades = Dye.shades(key.color);
                for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                    int c = mask.getPixel(x, y);
                    if ((c & 255) != 0) image.setPixel(x, y, shades[(c >> 16 & 255) / 32]);
                }
            }
            if (trim != null) trim(manager, shape, trim.pattern().value().assetId(), palette(manager, key.trim), mask, image);
            id = shape.id.withPath(p -> "worn/" + p + "_" + Integer.toHexString(key.color) + "_" + key.trim + "_" + key.pattern.replace(':', '.'));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
        } catch (IOException e) {
            ElysiumArmor.LOG.error("no dye or trim for {}", shape.id, e);
            id = plain(shape);
        }
        DYED.put(key, id);
        return id;
    }

    /** Lays the game's own drawing of a pattern over the metal of a shape: every pixel knows its place on the game's armor. */
    private static void trim(ResourceManager manager, Shape shape, Identifier pattern, int[] metal, NativeImage mask, NativeImage image) throws IOException {
        int[] key = palette(manager, "trim_palette");
        if (metal == null || key == null) return;
        int[] painted = new int[5];
        try (InputStream a = manager.open(shape.id.withPath(p -> "textures/armor/" + p + "_trim.png")); NativeImage place = NativeImage.read(a);
             NativeImage upper = drawing(manager, pattern, "humanoid"); NativeImage legs = drawing(manager, pattern, "humanoid_leggings")) {
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int at = place.getPixel(x, y), piece = at & 7;
                NativeImage from = piece == 3 ? legs : upper;
                if ((at & 8) == 0 || from == null) continue;
                int c = from.getPixel(at >> 16 & 255, at >> 8 & 255);
                if (c >>> 24 == 0) continue;
                image.setPixel(x, y, metal[nearest(key, c)]);
                painted[piece]++;
            }
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int at = place.getPixel(x, y), piece = at & 7;
                if ((at & 8) != 0 && painted[piece] < ENOUGH && (mask.getPixel(x, y) >> 8 & 255) != 0) image.setPixel(x, y, metal[(x + y) % 3]);
            }
        }
    }

    private static NativeImage drawing(ResourceManager manager, Identifier pattern, String layer) throws IOException {
        Resource r = manager.getResource(pattern.withPath(p -> "textures/trims/entity/" + layer + "/" + p + ".png")).orElse(null);
        if (r == null) return null;
        try (InputStream in = r.open()) { return NativeImage.read(in); }
    }

    private static int nearest(int[] key, int c) {
        int best = 0;
        for (int i = 1; i < key.length; i++) if (Math.abs((key[i] & 255) - (c & 255)) < Math.abs((key[best] & 255) - (c & 255))) best = i;
        return best;
    }

    /** A trim material's colours, light to dark, from whichever pack brings it. */
    private static int[] palette(ResourceManager manager, String suffix) throws IOException {
        for (Resource r : manager.listResources("textures/trims/color_palettes", i -> i.getPath().endsWith("/" + suffix + ".png")).values()) {
            try (InputStream in = r.open(); NativeImage p = NativeImage.read(in)) {
                int[] all = new int[p.getWidth()];
                for (int i = 0; i < all.length; i++) all[i] = p.getPixel(i, 0) | 0xFF000000;
                return all;
            }
        }
        return null;
    }
}
