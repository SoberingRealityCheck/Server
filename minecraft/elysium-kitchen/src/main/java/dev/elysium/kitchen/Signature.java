package dev.elysium.kitchen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A combination that is a dish of its own: a name, a heart more and half as long again. From signatures.json. earned is how much
 * of which region's chapter gives its recipe away, by ecoregion; empty for a dish that is learned from what is in it.
 */
record Signature(String id, String name, Method method, Set<String> words, List<Integer> colors, Map<Integer, Integer> earned) {
    static final List<Signature> ALL = new ArrayList<>();

    static void load() {
        try (var in = new InputStreamReader(Signature.class.getResourceAsStream("/elysium_kitchen/signatures.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                Map<Integer, Integer> earned = new HashMap<>();
                if (o.has("earned")) for (var at : o.getAsJsonObject("earned").entrySet()) earned.put(Integer.parseInt(at.getKey()), at.getValue().getAsInt());
                ALL.add(new Signature(e.getKey(), o.get("name").getAsString(), Method.valueOf(o.get("method").getAsString().toUpperCase(java.util.Locale.ROOT)),
                        o.getAsJsonArray("words").asList().stream().map(w -> w.getAsString()).collect(Collectors.toSet()),
                        o.getAsJsonArray("colors").asList().stream().map(c -> 0xff000000 | c.getAsInt()).toList(), earned));
            }
        } catch (Exception e) {
            throw new IllegalStateException("elysium_kitchen: cannot read signatures.json", e);
        }
    }

    /** Its picture and name, without what is in it. */
    ItemStack picture() {
        ItemStack out = new ItemStack(ElysiumKitchen.DISHES.get(method));
        out.set(DataComponents.ITEM_NAME, Component.literal(name));
        out.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(), colors));
        return out;
    }

    /** The layers of its picture, without their colors. */
    List<Identifier> sketch() {
        return IntStream.range(0, 4).mapToObj(i -> ElysiumKitchen.id("textures/item/" + method.id() + "_" + i + ".png")).toList();
    }

    /** By the words of the larder, so that any trout will do for a trout dish. Nothing else may be in it but a sweetener. */
    static Signature of(Method method, List<Larder.Food> in) {
        Set<String> words = in.stream().filter(f -> !f.kind().equals("sweet")).map(Larder.Food::word).collect(Collectors.toSet());
        for (Signature s : ALL) if (s.method == method && s.words.equals(words)) return s;
        return null;
    }
}
