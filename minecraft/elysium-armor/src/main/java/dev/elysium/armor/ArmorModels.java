package dev.elysium.armor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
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

/** The armor shapes, by the id of the equipment asset they replace, and their cloth in any dye. */
public final class ArmorModels {
    /** What a shape hangs from. The two tails hang from the belt and follow the legs. */
    public enum Part { HEAD, BODY, RARM, LARM, RLEG, LLEG, TAILF, TAILB }

    /** Each face: four corners of x, y, z (pixels from the part's joint), u, v (0..1), then the normal. */
    public static final int FACE = 23;

    public record Shape(Identifier id, Map<EquipmentSlot, Map<Part, float[]>> pieces) {}

    private record Dyed(Identifier shape, int color) {}

    private static final int KEPT = 96;
    private static final Map<Identifier, Shape> SHAPES = new HashMap<>();
    private static final Map<Dyed, Identifier> DYED = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Dyed, Identifier> eldest) {
            if (size() <= KEPT) return false;
            Minecraft.getInstance().getTextureManager().release(eldest.getValue());
            return true;
        }
    };

    private ArmorModels() {}

    public static Shape of(Identifier asset) { return SHAPES.get(asset); }

    static void load(ResourceManager manager) {
        DYED.values().forEach(Minecraft.getInstance().getTextureManager()::release);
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

    /** The same with its cloth in a dye. */
    public static Identifier dyed(Shape shape, int color) {
        Dyed key = new Dyed(shape.id, color & 0xFFFFFF);
        Identifier have = DYED.get(key);
        if (have != null) return have;
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        Identifier id;
        try (InputStream a = manager.open(plain(shape)); InputStream b = manager.open(shape.id.withPath(p -> "textures/armor/" + p + "_cloth.png"));
             NativeImage cloth = NativeImage.read(b)) {
            NativeImage image = NativeImage.read(a);
            int[] shades = Dye.shades(key.color);
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int c = cloth.getPixel(x, y);
                if (c >>> 24 != 0) image.setPixel(x, y, shades[(c >> 16 & 255) / 32]);
            }
            id = shape.id.withPath(p -> "dyed/" + p + "_" + Integer.toHexString(key.color));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
        } catch (IOException e) {
            ElysiumArmor.LOG.error("no cloth for {}", shape.id, e);
            return plain(shape);
        }
        DYED.put(key, id);
        return id;
    }
}
