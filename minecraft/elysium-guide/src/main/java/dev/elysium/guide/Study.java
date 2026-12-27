package dev.elysium.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What there is to learn about one animal after the first sighting: found where it belongs, at its own hour or season, and,
 * for a few, caught at the one thing it is known for. From studies.json, by species id or else by entity id.
 */
public record Study(List<String> where, List<String> hours, List<String> seasons, String doing, String plate) {
    /** The parts beyond the sighting itself, as bits of {@link Progress#parts}. */
    public static final int WHERE = 1, WHEN = 2, DOING = 4;
    /** Margin drawings in the order of textures/gui/hints.png (tools/draw_hints.py). */
    public static final List<String> ICONS = List.of("woods", "edge", "open", "water", "rock", "ridge", "dry", "snow",
            "dawn", "day", "dusk", "night", "spring", "summer", "autumn", "winter", "call", "run", "lift");
    private static final Study NONE = new Study(List.of(), List.of(), List.of(), "", "");

    private static final Map<String, Study> BOOK = new HashMap<>();
    private static final Map<EntityType<?>, Predicate<Entity>> ACTS = new HashMap<>();
    /** How the guide should read an entity that stands for a species under another name. */
    record Alias(String species, String entity) {}
    private static final Map<EntityType<?>, Alias> ALIASES = new HashMap<>();

    /** For other mods: tells the guide when an animal is in the middle of its signature moment. */
    public static void witness(EntityType<?> type, Predicate<Entity> doing) { ACTS.put(type, doing); }

    /** For other mods: this entity is to be recorded as a species, and failing a page for it, as an entity of another type. */
    public static void alias(EntityType<?> type, String species, String entity) { ALIASES.put(type, new Alias(species, entity)); }

    static Alias alias(EntityType<?> type) { return ALIASES.get(type); }

    static void load() {
        try (var in = new InputStreamReader(Study.class.getResourceAsStream("/elysium_guide/studies.json"), StandardCharsets.UTF_8)) {
            for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                Study s = new Study(list(o, "where"), list(o, "hours"), list(o, "seasons"),
                        o.has("doing") ? o.get("doing").getAsString() : "", o.has("plate") ? o.get("plate").getAsString() : "");
                for (List<String> icons : List.of(s.where, s.hours, s.seasons, s.doing.isEmpty() ? List.<String>of() : List.of(s.doing)))
                    if (!ICONS.containsAll(icons)) throw new IllegalStateException(e.getKey() + ": unknown word in " + icons);
                BOOK.put(e.getKey(), s);
            }
        } catch (Exception e) {
            throw new IllegalStateException("elysium_guide: cannot read studies.json", e);
        }
    }

    private static List<String> list(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        if (o.has(key)) for (JsonElement e : (JsonArray) o.get(key)) out.add(e.getAsString());
        return List.copyOf(out);
    }

    public static Study of(Guide.Species s) {
        Study own = BOOK.get(s.id());
        return own != null ? own : s.entity() == null ? NONE : BOOK.getOrDefault(s.entity(), NONE);
    }

    /** The parts this animal has at all. A moment only counts where the mod that stages it is installed. */
    public int parts() {
        boolean staged = !doing.isEmpty() && (plate.isEmpty() || BuiltInRegistries.ENTITY_TYPE.containsKey(net.minecraft.resources.Identifier.parse(plate)));
        return (where.isEmpty() ? 0 : WHERE) | (hours.isEmpty() && seasons.isEmpty() ? 0 : WHEN) | (staged ? DOING : 0);
    }

    /** The margin drawings of one part, the most telling first. */
    public List<String> icons(int part) {
        List<String> out = new ArrayList<>();
        if (part == WHERE && !where.isEmpty()) out.add(where.getFirst());
        if (part == WHEN && !hours.isEmpty()) out.add(hours.getFirst());
        if (part == WHEN && !seasons.isEmpty()) out.add(seasons.getFirst());
        if (part == DOING) out.add(doing);
        return out;
    }

    /** How finished the drawing is, 1 (pencil) to 4 (colour plate), with these parts learned. */
    public int stage(int have) {
        int all = Integer.bitCount(parts()), got = Integer.bitCount(have & parts());
        if (got == all) return 4;
        return got == 0 ? 1 : all == 3 ? got + 1 : 3;
    }

    /** Whether this animal shows one part right now. */
    boolean shows(int part, Entity e) {
        return switch (part) {
            case WHERE -> Habitat.any(e, where);
            case WHEN -> (hours.isEmpty() || hours.contains(Almanac.hour(e.level(), e.blockPosition())))
                    && (seasons.isEmpty() || Almanac.term(e.level()) < 0 || seasons.contains(Almanac.season(e.level())));
            case DOING -> ACTS.containsKey(e.getType()) && ACTS.get(e.getType()).test(e);
            default -> false;
        };
    }
}
