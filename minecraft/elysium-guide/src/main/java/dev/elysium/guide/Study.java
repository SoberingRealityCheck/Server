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
import java.util.function.Predicate;

/**
 * What there is to learn about one animal after the first sighting: found where it belongs, at its own hour or season, and,
 * for some, seen doing the thing that teaches the player something. From studies.json, by species id or else by entity id.
 */
public record Study(List<String> where, List<String> hours, List<String> seasons, String doing, Map<Integer, String> bio, String hint) {
    /** The parts beyond the sighting itself, as bits of {@link Progress#parts}. */
    public static final int WHERE = 1, WHEN = 2, DOING = 4;
    /** Far above the other bits, which {@code also} plants may use. What the animal can do for a player, told outright only after a long watch; until then the page has a hint. */
    public static final int TRICK = 1 << 20;
    /** Margin drawings in the order of textures/gui/hints.png (tools/draw_hints.py). */
    public static final List<String> ICONS = List.of("woods", "edge", "open", "water", "rock", "ridge", "dry", "snow",
            "dawn", "day", "dusk", "night", "spring", "summer", "autumn", "winter",
            "acorn", "cone", "pear", "cattail", "bark", "coin");
    private static final Study NONE = new Study(List.of(), List.of(), List.of(), "", Map.of(), "");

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
            Study s = new Study(list(o, "where"), list(o, "hours"), list(o, "seasons"),
                    o.has("doing") ? o.get("doing").getAsString() : "", Map.copyOf(bio), "");
            for (List<String> icons : List.of(s.where, s.hours, s.seasons, s.doing.isEmpty() ? List.<String>of() : List.of(s.doing)))
                if (!ICONS.containsAll(icons)) throw new IllegalStateException(e.getKey() + ": unknown word in " + icons);
            BOOK.put(e.getKey(), s);
        }
    }

    private Study with(Guide.Secret secret) {
        if (secret == null) return this;
        Map<Integer, String> words = new HashMap<>(bio);
        words.put(TRICK, secret.trick());
        return new Study(where, hours, seasons, doing, Map.copyOf(words), secret.hint());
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
            if (own == null) own = BOOK.getOrDefault(s.entity(), NONE);
            Guide.Secret secret = Guide.SECRETS.get(id);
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
        return (where.isEmpty() ? 0 : WHERE) | (hours.isEmpty() && seasons.isEmpty() ? 0 : WHEN) | (doing.isEmpty() ? 0 : DOING) | (bio.containsKey(TRICK) ? TRICK : 0);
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

    /** What the page says with these parts learned: each adds a sentence or two to the opening line. */
    public String bio(String opening, int have) {
        StringBuilder out = new StringBuilder(opening);
        for (int part : new int[]{WHERE, WHEN, DOING, TRICK})
            if ((have & part) != 0 && bio.containsKey(part)) out.append(out.isEmpty() ? "" : " ").append(bio.get(part));
        return out.toString();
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
