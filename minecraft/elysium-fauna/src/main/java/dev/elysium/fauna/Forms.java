package dev.elysium.fauna;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.guide.Locals;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;

import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    public record Form(String id, int region, String skin, int weight, Coat coat, Cast cast, float dusty, int home) {}

    private static final Map<String, Form> BY_ID = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<Integer, Map<String, List<Form>>> BY_REGION = new HashMap<>();
    private static final Map<String, Coat> COATS = new HashMap<>();
    /** Old looks by the variant an animal carries: elysium_fauna:mule/429 is "deer/mule". */
    private static final Map<String, String> SKINS = new HashMap<>();
    /** The other way about: the variant that gives an animal a skin in a region, by "deer/mule/429". */
    private static final Map<String, String> VARIANTS = new HashMap<>();
    /** Creatures of the water's edge, and those that only scenes bring: homes.yaml. */
    static final Set<String> SHORE = new HashSet<>(), SCENE = new HashSet<>();
    private static final Map<Integer, Cast> CASTS = new HashMap<>();
    private static final Coat OWN = new Coat(Map.of(), List.of(), null, null);

    static void load() {
        JsonObject all = read("/data/elysium_fauna/forms.json");
        for (Map.Entry<String, JsonElement> e : read("/data/elysium_fauna/species.json").entrySet())
            for (JsonElement v : e.getValue().getAsJsonObject().getAsJsonArray("variants")) {
                String variant = v.getAsString(), skin = e.getKey().substring("elysium_fauna:".length());
                SKINS.put(variant, skin);
                // elysium_fauna:mule/429, or elysium_fauna.prairie.429:rattlesnake
                String eco = variant.endsWith(":rattlesnake") ? variant.substring(variant.lastIndexOf('.') + 1, variant.indexOf(':')) : variant.substring(variant.lastIndexOf('/') + 1);
                VARIANTS.put(skin + "/" + eco, variant);
            }
        for (JsonElement e : all.getAsJsonArray("shore")) SHORE.add(e.getAsString());
        for (JsonElement e : all.getAsJsonArray("scene")) SCENE.add(e.getAsString());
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
                        f.get("weight").getAsInt(), COATS.get(species), cast, f.has("dusty") ? f.get("dusty").getAsFloat() : 1, f.has("home") ? f.get("home").getAsInt() : 0);
                for (JsonElement entity : f.getAsJsonArray("entities")) here.computeIfAbsent(entity.getAsString(), k -> new ArrayList<>()).add(form);
                BY_ID.put(form.id(), form);
                Calendar.read(form.id(), f);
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
        form = new Form(id, region, null, 1, OWN, CASTS.get(region), 1, 0);
        BY_ID.put(id, form);
        return form;
    }

    public static int count() { return BY_ID.size(); }

    /** Whether a region's list is written, and if so whether this kind of animal is on it. */
    static boolean lives(int region, String entity) {
        Map<String, List<Form>> here = BY_REGION.get(region);
        return here == null || here.containsKey(entity);
    }

    /** A region's animals by creature, or null where nobody wrote them. */
    static Map<String, List<Form>> of(int region) { return BY_REGION.get(region); }

    static Set<Integer> regions() { return BY_REGION.keySet(); }

    static boolean written(int region) { return BY_REGION.containsKey(region); }

    static String type(Entity e) { return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(); }

    /** No species is drawn less often than this share of an even draw, so that each can be found. */
    static final double LEAST = 0.6;

    /**
     * The form for an animal that belongs to a region. A Naturalist animal is drawn among all the region's species of its kind and
     * then wears the look that goes with it; others keep the look the game gave them, and it says which species they are.
     */
    static Form choose(Entity e, int region, int place) {
        Map<String, List<Form>> here = BY_REGION.get(region);
        List<Form> all = here == null ? null : here.get(type(e));
        if (all == null) return get(Locals.stray(type(e), region));
        if (!e.hasCustomName() && !(e instanceof TamableAnimal t && t.isTame()) && dress(e, null, region)) {
            Form form = draw(e.getUUID(), all, place);
            dress(e, form, region);
            return form;
        }
        String skin = SKINS.get(variant(e));
        List<Form> alike = all.stream().filter(f -> skin != null && skin.equals(f.skin())).toList();
        if (!alike.isEmpty()) return draw(e.getUUID(), alike, place);
        List<Form> free = all.stream().filter(f -> f.skin() == null).toList();
        if (free.isEmpty()) return skin == null ? all.getFirst() : null;       // a stray with a look of somewhere else keeps it
        return draw(e.getUUID(), free, place);
    }

    /** One of these species, by weight and by the ground it lives on, from the animal's own number. */
    private static Form draw(java.util.UUID animal, List<Form> from, int place) {
        double[] weights = weights(from, place);
        double all = java.util.Arrays.stream(weights).sum();
        if (all <= 0) return from.getFirst();      // none is here now: one that was brought
        double left = (animal.getLeastSignificantBits() & 0xfffffffffffffL) * 0x1p-52 * all;
        for (int i = 0; i < weights.length; i++) if ((left -= weights[i]) < 0) return from.get(i);
        return from.getLast();
    }

    private static double[] weights(List<Form> from, int place) {
        double[] parts = from.stream().mapToDouble(f -> Home.present(List.of(f), place, Calendar.now)).toArray(), weights = new double[parts.length];
        for (int i = 0; i < parts.length; i++) weights[i] = from.get(i).weight() * parts[i];
        return floor(weights, parts);
    }

    /** What part of a creature's animals is of each species, by form id. */
    static Map<String, Double> odds(List<Form> from, int place) {
        double[] weights = weights(from, place);
        double all = java.util.Arrays.stream(weights).sum();
        Map<String, Double> out = new HashMap<>();
        for (int i = 0; i < weights.length; i++) out.put(from.get(i).id(), all <= 0 ? 0 : weights[i] / all);
        return out;
    }

    /** Forms of any region that no animal of theirs turns out to be, in so many draws of each. For tests. */
    public static List<String> undrawn(int draws) {
        List<String> out = new java.util.ArrayList<>();
        var random = new java.util.SplittableRandom(5);
        for (var here : BY_REGION.values()) for (List<Form> all : here.values()) {
            Set<String> left = new java.util.HashSet<>();
            for (Form f : all) if (Calendar.here(f, Calendar.now) > 0) left.add(f.id());
            for (int i = 0; i < draws && !left.isEmpty(); i++)
                left.remove(draw(new java.util.UUID(random.nextLong(), random.nextLong() >>> 2 | Long.MIN_VALUE), all, 0).id());
            out.addAll(left);
        }
        return out;
    }

    /** Raises the smallest weights until each holds LEAST of its part of the whole; the others keep their proportions. */
    static double[] floor(double[] weights, double[] parts) {
        double all = java.util.Arrays.stream(parts).sum();
        double[] out = weights.clone();
        if (java.util.Arrays.stream(out).sum() <= 0) return parts.clone();
        for (int round = 0; round < 30; round++) {
            double total = java.util.Arrays.stream(out).sum();
            for (int i = 0; i < out.length; i++) out[i] = Math.max(weights[i], LEAST * parts[i] / all * total);
        }
        return out;
    }

    /** Puts a Naturalist animal in its species' look, or its plain one. With no form, only says whether that can be done. */
    static boolean dress(Entity e, Form form, int region) {
        try {
            Method set = e.getClass().getMethod("setVariantString", String.class);
            if (form == null) return true;
            String skin = form.skin() == null ? null : VARIANTS.get(form.skin() + "/" + region);
            if (skin != null) set.invoke(e, skin);
            else if (form.skin() == null) set.invoke(e, plain(e));
            return true;
        } catch (ReflectiveOperationException none) {
            return false;
        }
    }

    private static String plain(Entity e) throws ReflectiveOperationException {
        return ((net.minecraft.resources.ResourceKey<?>) e.getClass().getMethod("getDefaultVariant").invoke(e)).identifier().toString();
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
