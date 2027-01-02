package dev.elysium.fauna;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.guide.Locals;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;

import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Every animal of every region, from forms.json (build.py, out of species/ and regions/). A form is one real species as it is in
 * one ecoregion: its id is elysium_fauna:(animal)/(species)/(ecoregion).
 */
public final class Forms {
    /**
     * How a coat is painted over the animal's own texture. paint: a color for each part of the body, or "ramp" for the whole,
     * from dark to light. swaps: {from, to, how near}. texture: another texture to start from, or null.
     */
    public record Coat(Map<String, int[]> paint, List<int[]> swaps, String texture, String winter) {}

    /** What a region's light, dust and damp do to every coat there: a color, how strongly, and how much darker and duller. */
    public record Cast(int dust, float strength, float dark, float saturation) {}

    /** skin is the Naturalist or vanilla look it goes with ("deer/mule"), or null for animals that have none. */
    public record Form(String id, int region, String skin, int weight, Coat coat, Cast cast, float dusty) {}

    private static final Map<String, Form> BY_ID = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<Integer, Map<String, List<Form>>> BY_REGION = new HashMap<>();
    private static final Map<String, Coat> COATS = new HashMap<>();
    /** Old looks by the variant an animal carries: elysium_fauna:mule/429 is "deer/mule". */
    private static final Map<String, String> SKINS = new HashMap<>();
    private static final Map<Integer, Cast> CASTS = new HashMap<>();
    private static final Coat OWN = new Coat(Map.of(), List.of(), null, null);

    static void load() {
        JsonObject all = read("/data/elysium_fauna/forms.json");
        for (Map.Entry<String, JsonElement> e : read("/data/elysium_fauna/species.json").entrySet())
            for (JsonElement v : e.getValue().getAsJsonObject().getAsJsonArray("variants"))
                SKINS.put(v.getAsString(), e.getKey().substring("elysium_fauna:".length()));
        for (Map.Entry<String, JsonElement> e : all.getAsJsonObject("species").entrySet()) COATS.put(e.getKey(), coat(e.getValue().getAsJsonObject()));
        for (Map.Entry<String, JsonElement> e : all.getAsJsonObject("regions").entrySet()) {
            int region = Integer.parseInt(e.getKey());
            JsonObject r = e.getValue().getAsJsonObject(), c = r.getAsJsonObject("cast");
            Cast cast = new Cast(c.get("dust").getAsInt(), c.get("strength").getAsFloat(), c.get("dark").getAsFloat(), c.get("saturation").getAsFloat());
            Map<String, List<Form>> here = new HashMap<>();
            for (JsonElement el : r.getAsJsonArray("forms")) {
                JsonObject f = el.getAsJsonObject();
                String species = f.get("species").getAsString();
                Form form = new Form(f.get("id").getAsString(), region, f.has("skin") ? f.get("skin").getAsString() : null,
                        f.get("weight").getAsInt(), COATS.get(species), cast, f.has("dusty") ? f.get("dusty").getAsFloat() : 1);
                for (JsonElement entity : f.getAsJsonArray("entities")) here.computeIfAbsent(entity.getAsString(), k -> new ArrayList<>()).add(form);
                BY_ID.put(form.id(), form);
            }
            BY_REGION.put(region, here);
            CASTS.put(region, cast);
        }
    }

    private static JsonObject read(String path) {
        try (var in = new InputStreamReader(Forms.class.getResourceAsStream(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (Exception e) {
            throw new IllegalStateException("elysium_fauna: cannot read " + path, e);
        }
    }

    private static Coat coat(JsonObject o) {
        Map<String, int[]> paint = new HashMap<>();
        if (o.has("paint")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("paint").entrySet()) paint.put(e.getKey(), ints(e.getValue().getAsJsonArray()));
        List<int[]> swaps = new ArrayList<>();
        if (o.has("swaps")) for (JsonElement s : o.getAsJsonArray("swaps")) swaps.add(ints(s.getAsJsonArray()));
        return new Coat(paint, swaps, o.has("texture") ? o.get("texture").getAsString() : null, o.has("winter") ? o.get("winter").getAsString() : null);
    }

    private static int[] ints(JsonArray a) {
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsInt();
        return out;
    }

    /** A form by its id. An animal that no region's writer listed keeps its own coat, under the region's dust. */
    public static Form get(String id) {
        if (id == null) return null;
        Form form = BY_ID.get(id);
        if (form != null) return form;
        int region = Locals.region(id);
        if (!CASTS.containsKey(region) || Locals.plain(id).equals(id)) return null;
        form = new Form(id, region, null, 1, OWN, CASTS.get(region), 1);
        BY_ID.put(id, form);
        return form;
    }

    public static int count() { return BY_ID.size(); }

    /** Whether a region's list is written, and if so whether this kind of animal is on it. */
    static boolean lives(int region, String entity) {
        Map<String, List<Form>> here = BY_REGION.get(region);
        return here == null || here.containsKey(entity);
    }

    static boolean written(int region) { return BY_REGION.containsKey(region); }

    static String type(Entity e) { return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(); }

    /** The form for an animal that belongs to a region: by the look it wears if it has one, else drawn by weight from its own number. */
    static Form choose(Entity e, int region) {
        Map<String, List<Form>> here = BY_REGION.get(region);
        List<Form> all = here == null ? null : here.get(type(e));
        if (all == null) return get(Locals.stray(type(e), region));
        String skin = SKINS.get(variant(e));
        if (skin != null) for (Form f : all) if (skin.equals(f.skin())) return f;
        List<Form> free = all.stream().filter(f -> f.skin() == null).toList();
        if (free.isEmpty()) return skin == null ? all.getFirst() : null;       // a stray with a look of somewhere else keeps it
        int left = Math.floorMod(e.getUUID().getLeastSignificantBits() >>> 8, free.stream().mapToInt(Form::weight).sum());
        for (Form f : free) if ((left -= f.weight()) < 0) return f;
        return free.getLast();
    }

    /** The name of the look an animal wears, or null. */
    private static String variant(Entity e) {
        for (var type : List.of(net.minecraft.core.component.DataComponents.COW_VARIANT, net.minecraft.core.component.DataComponents.PIG_VARIANT,
                net.minecraft.core.component.DataComponents.WOLF_VARIANT)) {
            var holder = e.get(type);
            if (holder != null) return holder.unwrapKey().map(k -> k.identifier().toString()).orElse(null);
        }
        try {
            Method m = e.getClass().getMethod("getVariantString");             // by name: the mod runs without Naturalist
            return (String) m.invoke(e);
        } catch (ReflectiveOperationException none) {
            return null;
        }
    }

    private Forms() {}
}
