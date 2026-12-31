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
    /** What a shape hangs from. The two tails hang from the belt and follow the legs; a hem hangs from its tail.
     * The sides of a long skirt go part of the way with them. */
    public enum Part { HEAD, BODY, RARM, LARM, RLEG, LLEG, TAILF, TAILB, HEMF, HEMB, SIDEF2, SIDEF1, SIDEB1, SIDEB2 }

    /** Each face: four corners of x, y, z (pixels from the part's joint), u, v (0..1), then the normal. */
    public static final int FACE = 23;

    /** Stride: how far the legs swing in it, 1 as usual. */
    public record Shape(Identifier id, float stride, Map<EquipmentSlot, Map<Part, float[]>> pieces) {}

    /** A worn look: dye -1 is the designed cloth, trim "" is none. */
    private record Dyed(Identifier shape, int color, String trim, int stitch) {}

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

    /** How a trim runs along an edge; a trim's pattern picks one. */
    private static final boolean[][] STITCH = {{true}, {true, true, false}, {true, false}, {true, true, true, false, true, false}};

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
        return new Shape(ElysiumArmor.id(name), root.get("stride").getAsFloat(), pieces);
    }

    /** The texture of a set as designed. */
    public static Identifier plain(Shape shape) { return shape.id.withPath(p -> "textures/armor/" + p + ".png"); }

    /** The same with its cloth in a dye and its edges in a trim's material; null for none. */
    public static Identifier look(Shape shape, DyedItemColor dye, ArmorTrim trim, ResourceKey<EquipmentAsset> asset) {
        if (dye == null && trim == null) return plain(shape);
        Dyed key = new Dyed(shape.id, dye == null ? -1 : dye.rgb() & 0xFFFFFF,
                trim == null ? "" : trim.material().value().assets().assetId(asset).suffix(),
                trim == null ? 0 : Math.floorMod(trim.pattern().value().assetId().hashCode(), STITCH.length));
        Identifier have = DYED.get(key);
        if (have != null) return have;
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        Identifier id;
        try (InputStream a = manager.open(plain(shape)); InputStream b = manager.open(shape.id.withPath(p -> "textures/armor/" + p + "_cloth.png"));
             NativeImage mask = NativeImage.read(b)) {
            NativeImage image = NativeImage.read(a);
            int[] shades = key.color < 0 ? null : Dye.shades(key.color), metal = trim == null ? null : palette(manager, key.trim);
            boolean[] stitch = STITCH[key.stitch];
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int c = mask.getPixel(x, y);
                if (metal != null && (c >> 8 & 255) != 0 && stitch[(x + y) % stitch.length]) image.setPixel(x, y, metal[(x + y) % 3]);
                else if (shades != null && (c & 255) != 0) image.setPixel(x, y, shades[(c >> 16 & 255) / 32]);
            }
            id = shape.id.withPath(p -> "worn/" + p + "_" + Integer.toHexString(key.color) + "_" + key.trim + "_" + key.stitch);
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
        } catch (IOException e) {
            ElysiumArmor.LOG.error("no dye or trim for {}", shape.id, e);
            id = plain(shape);
        }
        DYED.put(key, id);
        return id;
    }

    /** The three brightest colours of a trim material, from whichever pack brings it. */
    private static int[] palette(ResourceManager manager, String suffix) throws IOException {
        for (Resource r : manager.listResources("textures/trims/color_palettes", i -> i.getPath().endsWith("/" + suffix + ".png")).values()) {
            try (InputStream in = r.open(); NativeImage p = NativeImage.read(in)) {
                return new int[]{p.getPixel(1, 0) | 0xFF000000, p.getPixel(0, 0) | 0xFF000000, p.getPixel(2, 0) | 0xFF000000};
            }
        }
        return null;
    }
}
