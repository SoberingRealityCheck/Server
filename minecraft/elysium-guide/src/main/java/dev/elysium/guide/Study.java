package dev.elysium.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What there is to learn about one animal after the first sighting: found where it belongs, at its own hour or season, and,
 * for some, seen doing the thing that teaches the player something. From studies.json, by species id or else by entity id.
 * "also" holds other plants it feeds on: a bonus sentence each, which no page counts as missing, since the plant may not grow there.
 */
public record Study(List<String> where, List<String> hours, List<String> seasons, String doing, List<String> also, Map<Integer, String> bio, String hint) {
    /** The parts beyond the sighting itself, as bits of {@link Progress#parts}. */
    public static final int WHERE = 1, WHEN = 2, DOING = 4;
    /** The bit of the first plant in {@link #also}; the next ones follow. */
    public static final int ALSO = 8;
    /** Margin drawings in the order of textures/gui/hints.png (tools/draw_hints.py). */
    public static final List<String> ICONS = List.of("woods", "edge", "open", "water", "rock", "ridge", "dry", "snow",
            "dawn", "day", "dusk", "night", "spring", "summer", "autumn", "winter",
            "acorn", "cone", "pear", "cattail", "bark", "coin", "tea", "berry", "sage", "root", "agave", "spores", "track",
            "cave", "herd", "tree", "bird", "duck", "bat", "hoof", "fish", "snake", "lizard", "frog", "butterfly", "beetle", "shell");
    private static final Study NONE = new Study(List.of(), List.of(), List.of(), "", List.of(), Map.of(), "");

    private static final Map<String, Study> BOOK = new HashMap<>(), PAGES = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<EntityType<?>, Predicate<Entity>> ACTS = new HashMap<>();
    /** How the guide should read an entity that stands for a species under another name. */
    record Alias(String species, String entity) {}
    private static final Map<EntityType<?>, Alias> ALIASES = new HashMap<>();

    /** Told on the server when a player learns a part of an animal's page. */
    public interface Lesson { void learned(ServerPlayer player, Study study, int part); }
    private static final List<Lesson> LESSONS = new ArrayList<>();

    /** For other mods: hear of every part a player learns. */
    public static void onLearned(Lesson lesson) { LESSONS.add(lesson); }

    static void learned(ServerPlayer player, Study study, int part) { for (Lesson l : LESSONS) l.learned(player, study, part); }

    /** For other mods: tells the guide when an animal is in the middle of what its "doing" is about. */
    public static void witness(EntityType<?> type, Predicate<Entity> doing) { ACTS.put(type, doing); }

    /** For other mods: this entity is to be recorded as a species, and failing a page for it, as an entity of another type. */
    public static void alias(EntityType<?> type, String species, String entity) { ALIASES.put(type, new Alias(species, entity)); }

    private static final Map<EntityType<?>, Function<Entity, String>> MEALS = new HashMap<>();

    /** For other mods: names the plant (a word of "doing" or "also") that an animal of this type is feeding on, or null. */
    public static void feeds(EntityType<?> type, Function<Entity, String> meal) { MEALS.put(type, meal); }

    static Alias alias(EntityType<?> type) { return ALIASES.get(type); }

    static void load() {
        try (var in = new InputStreamReader(Study.class.getResourceAsStream("/elysium_guide/studies.json"), StandardCharsets.UTF_8)) {
            read(JsonParser.parseReader(in).getAsJsonObject());
            read(Guide.creatures);
        } catch (Exception e) {
            throw new IllegalStateException("elysium_guide: cannot read the animals' studies", e);
        }
    }

    private static void read(JsonObject all) {
        for (Map.Entry<String, JsonElement> e : all.entrySet()) {
            if (BOOK.containsKey(e.getKey())) continue;          // studies.json comes first
            JsonObject o = e.getValue().getAsJsonObject();
            Map<Integer, String> bio = new HashMap<>();
            JsonObject words = o.getAsJsonObject("bio");
            for (var part : Map.of("where", WHERE, "when", WHEN, "doing", DOING).entrySet())
                if (words != null && words.has(part.getKey())) bio.put(part.getValue(), words.get(part.getKey()).getAsString());
            List<String> also = new ArrayList<>();
            if (o.has("also")) for (var plant : o.getAsJsonObject("also").entrySet()) {
                bio.put(ALSO << also.size(), plant.getValue().getAsString());
                also.add(plant.getKey());
            }
            Study s = new Study(list(o, "where"), list(o, "hours"), list(o, "seasons"),
                    o.has("doing") ? o.get("doing").getAsString() : "", List.copyOf(also), Map.copyOf(bio), "");
            for (List<String> icons : List.of(s.also, s.where, s.hours, s.seasons, s.doing.isEmpty() ? List.<String>of() : List.of(s.doing)))
                if (!ICONS.containsAll(icons)) throw new IllegalStateException(e.getKey() + ": unknown word in " + icons);
            BOOK.put(e.getKey(), s);
        }
    }

    private Study with(String hint) {
        return hint == null ? this : new Study(where, hours, seasons, doing, also, bio, hint);
    }

    private static List<String> list(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        if (o.has(key)) for (JsonElement e : (JsonArray) o.get(key)) out.add(e.getAsString());
        return List.copyOf(out);
    }

    public static Study of(Guide.Species s) {
        if (s.entity() == null) return NONE;
        return PAGES.computeIfAbsent(s.id(), id -> {
            Study own = BOOK.get(id);
            if (own == null) own = BOOK.get(Locals.plain(id));
            if (own == null) own = BOOK.getOrDefault(s.entity(), NONE);
            String secret = Guide.SECRETS.get(id);
            return own.with(secret != null ? secret : Guide.SECRETS.get(s.entity()));
        });
    }

    /** What there is to learn from this very animal, by its regional skin first. */
    public static Study of(Entity e) {
        Study own = BOOK.get(Spyglass.skin(e));
        return own != null ? own : BOOK.getOrDefault(Spyglass.type(e), NONE);
    }

    /** The parts this animal has at all. */
    public int parts() {
        return (where.isEmpty() ? 0 : WHERE) | (hours.isEmpty() && seasons.isEmpty() ? 0 : WHEN) | (doing.isEmpty() ? 0 : DOING);
    }

    /** Every plant this animal feeds on, the one its page is about first. */
    public List<String> plants() {
        List<String> out = new ArrayList<>();
        if (!doing.isEmpty()) out.add(doing);
        out.addAll(also);
        return out;
    }

    /** The plant that a part is about, or "". */
    public String plant(int part) {
        if (part == DOING) return doing;
        for (int i = 0; i < also.size(); i++) if (part == ALSO << i) return also.get(i);
        return "";
    }

    /** All parts in the order of the page: the ones every page of this animal has, then its other plants. */
    public static List<Integer> order(Study s) {
        List<Integer> out = new ArrayList<>(List.of(WHERE, WHEN, DOING));
        for (int i = 0; i < s.also.size(); i++) out.add(ALSO << i);
        return out;
    }

    /** The margin drawings of one part, the most telling first. */
    public List<String> icons(int part) {
        List<String> out = new ArrayList<>();
        if (part == WHERE && !where.isEmpty()) out.add(where.getFirst());
        if (part == WHEN && !hours.isEmpty()) out.add(hours.getFirst());
        if (part == WHEN && !seasons.isEmpty()) out.add(seasons.getFirst());
        if (!plant(part).isEmpty()) out.add(plant(part));
        return out;
    }

    /** What the page says with these parts learned: each adds a sentence or two to the opening line. */
    public String bio(String opening, int have) {
        StringBuilder out = new StringBuilder(opening);
        for (int part : order(this))
            if ((have & part) != 0 && bio.containsKey(part)) out.append(out.isEmpty() ? "" : " ").append(bio.get(part));
        return out.toString();
    }

    private static String meal(Entity e) {
        var meal = MEALS.get(e.getType());
        return meal == null ? null : meal.apply(e);
    }

    /** Whether this animal shows one part right now. */
    boolean shows(int part, Entity e) {
        return switch (part) {
            case WHERE -> Habitat.any(e, where);
            case WHEN -> (hours.isEmpty() || hours.contains(Almanac.hour(e.level(), e.blockPosition())))
                    && (seasons.isEmpty() || Almanac.term(e.level()) < 0 || seasons.contains(Almanac.season(e.level())));
            case DOING -> ACTS.containsKey(e.getType()) && ACTS.get(e.getType()).test(e) || doing.equals(meal(e));
            default -> plant(part).equals(meal(e));
        };
    }
}
