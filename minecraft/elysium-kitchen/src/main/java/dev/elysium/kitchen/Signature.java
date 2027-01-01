package dev.elysium.kitchen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** A combination that is a dish of its own: a name, a heart more and half as long again. From signatures.json. */
record Signature(String id, String name, Method method, Set<String> words) {
    private static final List<Signature> ALL = new ArrayList<>();

    static void load() {
        try (var in = new InputStreamReader(Signature.class.getResourceAsStream("/elysium_kitchen/signatures.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                ALL.add(new Signature(e.getKey(), o.get("name").getAsString(), Method.valueOf(o.get("method").getAsString().toUpperCase(java.util.Locale.ROOT)),
                        o.getAsJsonArray("words").asList().stream().map(w -> w.getAsString()).collect(Collectors.toSet())));
            }
        } catch (Exception e) {
            throw new IllegalStateException("elysium_kitchen: cannot read signatures.json", e);
        }
    }

    /** By the words of the larder, so that any trout will do for a trout dish. Nothing else may be in it but a sweetener. */
    static Signature of(Method method, List<Larder.Food> in) {
        Set<String> words = in.stream().filter(f -> !f.kind().equals("sweet")).map(Larder.Food::word).collect(Collectors.toSet());
        for (Signature s : ALL) if (s.method == method && s.words.equals(words)) return s;
        return null;
    }
}
