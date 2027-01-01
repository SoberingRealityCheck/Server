package dev.elysium.guide;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import net.minecraft.world.item.ItemStack;

/**
 * The book's contents, the same on server and client: chapters and plant species from guide.json
 * (tools/gen_guide.py), with animals overlaid by the regional skins of elysium_fauna when that mod is present.
 */
public final class Guide {
    /** One entry of a chapter. Plants have blocks; animals have an entity type id. */
    public record Species(String id, String name, String latin, String text, String entity,
                          Set<String> wood, Set<String> leaves, Set<String> blocks, double abundance) {
        public boolean animal() { return entity != null; }
    }

    public record Chapter(int eco, String title, String text, List<Species> species) {
        /** Every block some plant of this chapter is recognised by. */
        public Set<String> plantBlocks() {
            return PLANT_BLOCKS.computeIfAbsent(eco, k -> {
                Set<String> out = new HashSet<>();
                for (Species s : species) {
                    out.addAll(s.blocks());
                    out.addAll(s.wood());
                    out.addAll(s.leaves());
                }
                return out;
            });
        }

        /**
         * How far the player has come with it, to 100. Whatever is small, swims or only passes through is extra: it isn't asked
         * for, but each one recorded stands in for something that is, so no single plant or animal is ever in the way.
         */
        public int percent(Progress p) {
            long asked = species.stream().filter(s -> !s.animal() || !EXTRA.matcher(s.entity()).matches()).count();
            long found = species.stream().filter(s -> p.species().containsKey(s.id())).count();
            return asked == 0 ? 0 : (int) Math.min(100, 100 * found / asked);
        }
    }

    private static final Pattern EXTRA = Pattern.compile("(sealife|elysium_moments):.*|minecraft:salmon|wilderwild:(butterfly|firefly)"
            + "|naturalist:(bass|catfish|butterfly|firefly|snail|desert_scorpion)"
            + "|crittersandcompanions:(dragonfly|ladybug|roly_poly|snail|stag_beetle|stick_bug|weevil)");

    /** What a chapter gives once it is so far along, and what it looks like in the book. Whoever adds one hands it out. */
    public record Reward(int percent, Supplier<ItemStack> item) {}

    private static final Map<Integer, List<Reward>> REWARDS = new HashMap<>();

    public static void reward(int eco, Reward reward) {
        List<Reward> all = REWARDS.computeIfAbsent(eco, k -> new ArrayList<>());
        all.add(reward);
        all.sort(java.util.Comparator.comparingInt(Reward::percent));
    }

    public static List<Reward> rewards(int eco) { return REWARDS.getOrDefault(eco, List.of()); }

    /**
     * Pages that belong to no region: one for each creature, by entity id, for wherever a chapter doesn't describe it, and one
     * for a plant block that is no region's species, such as a crop, by block id.
     */
    private static final Map<String, Species> GENERAL = new HashMap<>();
    /** By entity id, a line that points at an item the creature takes an interest in, and says no more than that. */
    static final Map<String, String> SECRETS = new HashMap<>();
    /** The creatures' entries as they were read, for {@link Study}. */
    static JsonObject creatures = new JsonObject();
    private static final Set<String> UNSEEN = new HashSet<>();

    /** The chapter for whatever was seen where no other chapter reaches: at sea, or in another dimension. */
    public static final int ELSEWHERE = -2;

    /** A creature's or plant block's own page, or null. A page's id can have a "*" for a whole kind, such as every sapling. */
    static Species general(String id) {
        Species s = GENERAL.get(id);
        if (s != null || !id.contains(":")) return s;
        for (Species kind : KINDS)
            if (like(id, kind.id())) return new Species(id, kind.name(), kind.latin(), kind.text(), null, Set.of(), Set.of(), Set.of(id), 0);
        return null;
    }

    private static final List<Species> KINDS = new ArrayList<>();
    private static final Map<String, Boolean> PASSED_OVER = new java.util.concurrent.ConcurrentHashMap<>();

    /** Whether an entity or block is not worth a page: a part of another creature, plain grass. */
    static boolean unseen(String id) {
        return PASSED_OVER.computeIfAbsent(id, k -> UNSEEN.stream().anyMatch(u -> like(k, u)));
    }

    private static boolean like(String id, String kind) {
        return kind.contains("*") ? id.matches(kind.replace("*", ".*")) : id.equals(kind);
    }

    /** What a recorded species' page says in a region: the region's own words first, then the general ones. Null if nobody wrote any. */
    public static Species page(String id, int eco) {
        Species s = byId(CHAPTERS.get(eco), id);
        if (s == null) s = Locals.page(id);
        if (s == null) s = general(id);
        if (s == null) for (Chapter c : CHAPTERS.values()) if ((s = byId(c, id)) != null) break;
        return s != null ? s : skin(id);
    }

    private static Species byId(Chapter chapter, String id) {
        if (chapter != null) for (Species s : chapter.species()) if (s.id().equals(id)) return s;
        return null;
    }

    private static final Map<String, Species> SKIN_PAGES = new HashMap<>();

    /** A regional skin's page in general, for where no chapter has it, or null. */
    static Species skin(String id) { return SKIN_PAGES.get(id); }

    private static final Map<Integer, Set<String>> PLANT_BLOCKS = new java.util.concurrent.ConcurrentHashMap<>();

    /** A chapter's entry for an animal: the exact skin if it has it, else its animal of that type. Either may be null. */
    static Species find(Chapter chapter, String skin, String entity) {
        if (chapter == null) return null;
        if (skin != null)
            for (Species s : chapter.species()) if (s.id().equals(skin)) return s;
        if (entity != null)
            for (Species s : chapter.species()) if (entity.equals(s.entity())) return s;
        return null;
    }

    static boolean listsEntity(String entity) {
        return CHAPTERS.values().stream().anyMatch(c -> find(c, null, entity) != null);
    }

    /** An animal nobody has written about. It is recorded under its entity id, and the client names it. */
    static Species unlisted(String entity) {
        return new Species(entity, "", "", "", entity, Set.of(), Set.of(), Set.of(), 0);
    }

    /** The page of something recorded that nobody has written about. */
    public static Species blank(String id, String name) { return new Species(id, name, "", "", id.contains(":") && !BuiltInRegistries.BLOCK.containsKey(Identifier.parse(id)) ? id : null, Set.of(), Set.of(), Set.of(), 0); }

    /** The page of a plant block that is none of the region's species, blank if nobody wrote one. */
    static Species plant(String block) {
        Species s = general(block);
        return s != null ? s : new Species(block, "", "", "", null, Set.of(), Set.of(), Set.of(block), 0);
    }

    public static final Map<Integer, Chapter> CHAPTERS = new LinkedHashMap<>();
    /** Naturalist variant string (elysium_fauna:...) to the skin's species id. */
    public static final Map<String, String> SKINS = new LinkedHashMap<>();

    public static void load() {
        try (InputStream in = Guide.class.getResourceAsStream("/elysium_guide/guide.json")) {
            JsonObject book = parse(new InputStreamReader(in, StandardCharsets.UTF_8));
            JsonObject regions = book.getAsJsonObject("regions"), skinText = book.getAsJsonObject("skins");
            JsonObject skins = skins();
            creatures = book.getAsJsonObject("creatures");
            for (Map.Entry<String, JsonElement> e : skins.entrySet()) {
                JsonObject s = e.getValue().getAsJsonObject();
                SKIN_PAGES.put(e.getKey(), new Species(e.getKey(), str(s, "name"), str(s, "latin"), str(skinText, e.getKey()), str(s, "entity"), Set.of(), Set.of(), Set.of(), 0));
            }
            Locals.load();
            for (Map.Entry<String, JsonElement> e : creatures.entrySet()) {
                JsonObject s = e.getValue().getAsJsonObject();
                GENERAL.put(e.getKey(), new Species(e.getKey(), str(s, "name"), str(s, "latin"), str(s, "text"), e.getKey(), Set.of(), Set.of(), Set.of(), 0));
                if (s.has("hint")) SECRETS.put(e.getKey(), str(s, "hint"));
            }
            for (Map.Entry<String, JsonElement> e : book.getAsJsonObject("plants").entrySet()) {
                JsonObject s = e.getValue().getAsJsonObject();
                GENERAL.put(e.getKey(), new Species(e.getKey(), str(s, "name"), str(s, "latin"), str(s, "text"), null, Set.of(), Set.of(), Set.of(e.getKey()), 0));
                if (e.getKey().contains("*")) KINDS.add(GENERAL.remove(e.getKey()));
            }
            UNSEEN.addAll(set(book, "unseen"));
            for (Map.Entry<String, JsonElement> e : regions.entrySet()) {
                int eco = Integer.parseInt(e.getKey());
                JsonObject r = e.getValue().getAsJsonObject();
                List<Species> list = new ArrayList<>();
                for (JsonElement el : r.getAsJsonArray("species")) {
                    JsonObject s = el.getAsJsonObject();
                    list.add(new Species(str(s, "id"), str(s, "name"), str(s, "latin"), str(s, "text"),
                            s.has("entity") ? str(s, "entity") : null, set(s, "wood"), set(s, "leaves"), set(s, "blocks"),
                            s.has("abundance") ? s.get("abundance").getAsDouble() : 0));
                }
                overlaySkins(eco, list, skins, skinText);
                Locals.overlay(eco, list);
                CHAPTERS.put(eco, new Chapter(eco, str(r, "title"), str(r, "text"), List.copyOf(list)));
            }
        } catch (Exception e) {
            throw new IllegalStateException("elysium_guide: cannot read guide.json", e);
        }
    }

    /**
     * Regional skins take over the plain animal of their type. A skin the region's writer described keeps that text;
     * another skin of the same type stands in for the undescribed animal, with its own general text.
     */
    private static void overlaySkins(int eco, List<Species> list, JsonObject skins, JsonObject skinText) {
        List<Species> written = new ArrayList<>(list);
        Set<String> taken = new HashSet<>();                  // entity types a skin now covers
        List<Species> add = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : skins.entrySet()) {
            JsonObject s = e.getValue().getAsJsonObject();
            JsonObject regions = s.getAsJsonObject("regions");
            if (regions == null || !regions.has(Integer.toString(eco))) continue;
            String entity = str(s, "entity"), name = str(s, "name"), text = str(skinText, e.getKey());
            for (Species old : written)
                if (entity.equals(old.entity()) && plain(name).contains(plain(old.name()))) text = old.text();
            taken.add(entity);
            add.add(new Species(e.getKey(), name, str(s, "latin"), text, entity, Set.of(), Set.of(), Set.of(), 0));
        }
        list.removeIf(old -> old.entity() != null && taken.contains(old.entity()));
        list.addAll(add);
    }

    /** "Rio Grande wild turkey" is still the "Wild turkey" the chapter's writer described. */
    private static String plain(String name) { return name.toLowerCase(Locale.ROOT).replace("wild ", ""); }

    private static JsonObject skins() {
        var mod = FabricLoader.getInstance().getModContainer("elysium_fauna");
        if (mod.isEmpty()) return new JsonObject();
        Path file = mod.get().findPath("data/elysium_fauna/species.json").orElse(null);
        if (file == null) return new JsonObject();
        try (Reader in = Files.newBufferedReader(file)) {
            JsonObject all = parse(in);
            if (all.has("species")) all = all.getAsJsonObject("species");
            for (Map.Entry<String, JsonElement> e : all.entrySet()) {
                JsonArray variants = e.getValue().getAsJsonObject().getAsJsonArray("variants");
                if (variants != null) for (JsonElement v : variants) SKINS.put(v.getAsString(), e.getKey());   // rabbits have none
            }
            return all;
        } catch (Exception e) {
            ElysiumGuide.LOG.warn("cannot read elysium_fauna's species list; animals keep their plain names", e);
            return new JsonObject();
        }
    }

    private static JsonObject parse(Reader in) { return JsonParser.parseReader(in).getAsJsonObject(); }

    private static String str(JsonObject o, String key) { return o.has(key) ? o.get(key).getAsString() : ""; }

    private static Set<String> set(JsonObject o, String key) {
        Set<String> out = new HashSet<>();
        if (o.has(key)) for (JsonElement e : o.getAsJsonArray(key)) out.add(e.getAsString());
        return out;
    }

    private Guide() {}
}
