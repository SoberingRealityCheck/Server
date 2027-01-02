package dev.elysium.guide;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobCategory;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Each region's own animals, from elysium_fauna's forms.json: every one has a page of its own in every region it lives in.
 * An animal no region's writer listed, such as a chicken or a bird only drawn on the player's screen, gets a page made of its
 * general one and a line about the region: its id is elysium_fauna:stray/(namespace)/(path)/(ecoregion).
 */
public final class Locals {
    /** One animal of a region. like is the id of the skin it goes with, whose study it shares, or "".
     *  seasons: how much of it is about in spring, summer, autumn and winter, or in each term, for one without turns; empty if not known.
     *  turns: the days of the year on which its numbers change, and how much of it is there from then on; none if it stays. */
    record Local(Guide.Species page, List<String> entities, String like, int weight, List<double[]> turns, List<Double> seasons, int home) {}

    private record Region(String place, String stray, String drawn, List<Local> animals) {}

    private static final Map<Integer, Region> REGIONS = new HashMap<>();
    private static final Map<String, Local> BY_ID = new HashMap<>();
    private static final String STRAY = "elysium_fauna:stray/";
    private static final Set<String> KINDS = Set.of("creature", "ambient", "water_ambient", "water_creature", "axolotls",
            "wilderwild:butterfly", "wilderwild:firefly", "wilderwild:crab");
    /** Creatures of no country: spirits, people and the dead. */
    private static final Set<String> NOBODYS = Set.of("minecraft:allay", "minecraft:happy_ghast", "minecraft:strider", "minecraft:wandering_trader",
            "minecraft:skeleton_horse", "minecraft:zombie_horse", "minecraft:sniffer", "friendsandfoes:moobloom", "wilderwild:moobloom", "friendsandfoes:mauler");

    static void load() {
        shapes();
        Path file = FabricLoader.getInstance().getModContainer("elysium_fauna").flatMap(m -> m.findPath("data/elysium_fauna/forms.json")).orElse(null);
        if (file == null) return;
        try (Reader in = Files.newBufferedReader(file)) {
            JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
            if (all.has("shore")) all.getAsJsonArray("shore").forEach(x -> SHORE.add(x.getAsString()));
            if (all.has("scene")) all.getAsJsonArray("scene").forEach(x -> SCENE.add(x.getAsString()));
            for (Map.Entry<String, JsonElement> e : all.getAsJsonObject("regions").entrySet()) {
                JsonObject r = e.getValue().getAsJsonObject();
                List<Local> animals = new ArrayList<>();
                for (JsonElement el : r.getAsJsonArray("forms")) {
                    JsonObject f = el.getAsJsonObject();
                    List<String> entities = new ArrayList<>();
                    f.getAsJsonArray("entities").forEach(x -> entities.add(x.getAsString()));
                    List<double[]> turns = new ArrayList<>();
                    List<Double> seasons = new ArrayList<>();
                    if (f.has("seasons")) f.getAsJsonArray("seasons").forEach(x -> seasons.add(x.getAsDouble()));
                    if (f.has("turns")) f.getAsJsonArray("turns").forEach(x -> turns.add(new double[]{x.getAsJsonArray().get(0).getAsDouble(), x.getAsJsonArray().get(1).getAsDouble()}));
                    Local l = new Local(new Guide.Species(f.get("id").getAsString(), f.get("name").getAsString(), f.get("latin").getAsString(),
                            f.get("text").getAsString(), entities.getFirst(), Set.of(), Set.of(), Set.of(), 0), List.copyOf(entities),
                            f.has("like") ? "elysium_fauna:" + f.get("like").getAsString() : "", f.get("weight").getAsInt(), turns, seasons,
                            f.has("home") ? f.get("home").getAsInt() : 0);
                    animals.add(l);
                    BY_ID.put(l.page().id(), l);
                }
                REGIONS.put(Integer.parseInt(e.getKey()), new Region(r.get("place").getAsString(), r.get("stray").getAsString(), r.get("drawn").getAsString(), animals));
            }
        } catch (Exception e) {
            throw new IllegalStateException("elysium_guide: cannot read elysium_fauna's forms.json", e);
        }
    }

    /** A written region's animals are its own list and nothing else, since only those spawn there. */
    static void overlay(int eco, List<Guide.Species> list) {
        Region r = REGIONS.get(eco);
        if (r == null) return;
        list.removeIf(Guide.Species::animal);
        for (Local l : r.animals) list.add(l.page());
    }

    /** The page of a region's animal, or null if the id is not one. */
    static Guide.Species page(String id) {
        Local l = BY_ID.get(id);
        if (l != null) return l.page();
        String entity = strayed(id);
        if (entity == null) return null;
        Region r = REGIONS.get(region(id));
        Guide.Species plain = Guide.general(entity);
        if (r == null || plain == null) return null;
        String name = plain.name().substring(0, 1).toLowerCase(java.util.Locale.ROOT) + plain.name().substring(1);
        return new Guide.Species(id, r.place + " " + name, plain.latin(), (plain.text() + " " + (drawn(entity) ? r.drawn : r.stray)).strip(),
                entity, Set.of(), Set.of(), Set.of(), 0);
    }

    /**
     * How much of a species is in its region in each solar term, 0 to 1, from the start of spring on (4 February, as {@link Almanac#term}),
     * or null if that is not known.
     */
    public static double[] year(String id) {
        Local l = BY_ID.get(id);
        if (l == null) return null;
        double[] year = new double[24];
        if (l.turns().isEmpty()) {
            if (l.seasons().size() == 24) return l.seasons().stream().mapToDouble(d -> d).toArray();
            if (l.seasons().size() != 4) return null;
            // The last and first terms of two seasons run into each other.
            for (int term = 0; term < 24; term++)
                for (int off = -1; off <= 1; off++) year[term] += l.seasons().get((term + off + 24) % 24 / 6) / 3;
            return year;
        }
        for (int term = 0; term < 24; term++) {
            // The middle of the term and some days about it, since the change takes about three weeks.
            for (int off = -10; off <= 10; off += 5) {
                double day = (35 + (term + 0.5) * 365 / 24 + off + 365) % 365, here = l.turns().getLast()[1];
                for (double[] t : l.turns()) if (t[0] <= day) here = t[1];
                year[term] += here / 5;
            }
        }
        return year;
    }

    /** Whether an animal has left its region for the season. Always false without a calendar (term -1). */
    public static boolean away(String id, int term) {
        double[] year = term < 0 ? null : year(id);
        return year != null && year[term] <= 0;
    }

    /** What an id was before it had a region: the skin or creature whose study and habits it shares. */
    public static String plain(String id) {
        Local l = BY_ID.get(id);
        if (l != null) return l.like().isEmpty() ? l.page().entity() : l.like();
        String entity = strayed(id);
        return entity == null ? id : entity;
    }

    /** Animals of the water's edge, and those of a rare scene, as elysium_fauna has them. */
    private static final Set<String> SHORE = new HashSet<>(), SCENE = new HashSet<>();
    private static final Set<String> DARK = Set.of("naturalist:firefly", "wilderwild:firefly");

    /** The drawing of each creature's kind (kinds.json); one not in it gets a paw print. */
    private static final Map<String, String> SHAPES = new HashMap<>();

    private static void shapes() {
        try (var in = new java.io.InputStreamReader(Locals.class.getResourceAsStream("/elysium_guide/kinds.json"), java.nio.charset.StandardCharsets.UTF_8)) {
            JsonParser.parseReader(in).getAsJsonObject().asMap().forEach((kind, all) -> {
                if (!Study.ICONS.contains(kind)) throw new IllegalStateException("no drawing of " + kind);
                all.getAsJsonArray().forEach(e -> SHAPES.put(e.getAsString(), kind));
            });
        } catch (Exception e) {
            throw new IllegalStateException("elysium_guide: cannot read kinds.json", e);
        }
    }

    /** What sort of thing a species is, as one of {@link Study#ICONS}. */
    public static String shape(Guide.Species s) {
        if (!s.animal()) return s.wood().isEmpty() ? "spring" : "tree";
        return SHAPES.getOrDefault(s.entity(), "track");
    }

    /** Where to look for a chapter's species, as one of {@link Study#ICONS}, or "" for dry land in general. */
    public static String where(Guide.Species s) {
        if (!s.animal()) return "";
        String entity = s.entity();
        List<String> all = BY_ID.containsKey(s.id()) ? BY_ID.get(s.id()).entities() : List.of(entity);
        if (SCENE.containsAll(all)) return "herd";
        if (entity.equals("minecraft:bat")) return "cave";
        if (DARK.contains(entity)) return "night";
        if (SHORE.contains(entity)) return "cattail";
        if (shape(s).equals("fish")) return "water";
        return BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(entity))
                .filter(t -> t.getCategory() == MobCategory.WATER_AMBIENT || t.getCategory() == MobCategory.WATER_CREATURE).isPresent() ? "water" : GROUND.getOrDefault(BY_ID.containsKey(s.id()) ? BY_ID.get(s.id()).home() : 0, "");
    }

    /** Drawings for a species of one kind of ground, by elysium_fauna's Home bits. One of several kinds gets none. */
    private static final Map<Integer, String> GROUND = Map.of(1, "woods", 2, "open", 4, "dry", 8, "rock", 16, "cattail");

    /** The ecoregion at the end of a region's animal's id, or 0. */
    public static int region(String id) {
        String end = id.substring(id.lastIndexOf('/') + 1);
        return end.matches("\\d{1,6}") ? Integer.parseInt(end) : 0;
    }

    private static String strayed(String id) {
        if (!id.startsWith(STRAY)) return null;
        String[] part = id.substring(STRAY.length()).split("/");
        return part.length == 3 ? part[0] + ":" + part[1] : null;
    }

    private static boolean drawn(String entity) { return entity.startsWith("worldalive:"); }

    /** What lives in other worlds or the sea: it belongs to "Elsewhere" unless it was met in a region. */
    private static final Set<String> FAR = Set.of("minecraft:blaze", "minecraft:ghast", "minecraft:hoglin", "minecraft:zoglin", "minecraft:piglin",
            "minecraft:piglin_brute", "minecraft:zombified_piglin", "minecraft:magma_cube", "minecraft:wither_skeleton", "minecraft:strider",
            "minecraft:happy_ghast", "minecraft:shulker", "minecraft:endermite", "minecraft:ender_dragon", "friendsandfoes:wildfire", "wilderwild:scorched",
            "elysium_atlas:star_bird", "minecraft:guardian", "minecraft:elder_guardian", "minecraft:zombie_nautilus", "sealife:piranha", "friendsandfoes:barnacle");

    /** Whether a record is of a creature of no country, such as a monster: it goes in a chapter of its own, wherever it was first met. */
    public static boolean everywhere(Guide.Species s, int eco) {
        String entity = s.entity();
        if (!s.id().equals(entity) || drawn(entity) || entity.equals("wilderwild:jellyfish") || Guide.listsEntity(entity)) return false;
        if (FAR.contains(entity) && !Guide.CHAPTERS.containsKey(eco)) return false;
        return NOBODYS.contains(entity) || BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(entity)).filter(t -> !KINDS.contains(t.getCategory().getName())).isPresent();
    }

    /** The id under which an animal no writer listed is recorded in a region, or null if the region isn't written yet or it is no animal. */
    public static String stray(String entity, int eco) {
        if (!REGIONS.containsKey(eco) || NOBODYS.contains(entity) || Guide.general(entity) == null) return null;
        if (!drawn(entity)) {
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(entity));
            if (type.isEmpty() || !KINDS.contains(type.get().getCategory().getName())) return null;
        }
        return STRAY + entity.replace(':', '/') + "/" + eco;
    }

    /** What something recorded before regions had their own animals is called now, or null if it stays as it is. */
    private static String now(String id, int eco) {
        Region r = REGIONS.get(eco);
        if (r == null || BY_ID.containsKey(id) || id.startsWith(STRAY)) return null;
        for (Local l : r.animals) if (l.like().equals(id)) return l.page().id();
        Guide.Species old = Guide.skin(id);
        String entity = old == null ? id : old.entity();
        Local best = null;
        for (Local l : r.animals) if (l.entities().contains(entity) && (best == null || l.weight() > best.weight())) best = l;
        if (best != null) return best.page().id();
        return stray(entity, eco);
    }

    /**
     * Moves a player's records from plain animals to the ones of the region they were recorded in, with what was learned of them.
     * The old id is kept beside the new one, for the photographs on the player's computer.
     */
    static void carry(ServerPlayer player) {
        AttachmentTarget keeper = (AttachmentTarget) player;
        Progress p = keeper.getAttached(ElysiumGuide.PROGRESS);
        if (p == null) return;
        Map<String, Integer> species = new LinkedHashMap<>(), parts = new LinkedHashMap<>(p.parts());
        Map<String, String> carried = new LinkedHashMap<>(p.carried());
        boolean changed = false;
        for (Map.Entry<String, Integer> e : p.species().entrySet()) {
            String now = now(e.getKey(), e.getValue());
            if (now == null) {
                species.putIfAbsent(e.getKey(), e.getValue());
                continue;
            }
            changed = true;
            species.putIfAbsent(now, e.getValue());
            carried.put(e.getKey(), now);
            Integer learned = parts.remove(e.getKey());
            if (learned != null) parts.merge(now, learned, (a, b) -> a | b);
        }
        if (!changed) return;
        keeper.setAttached(ElysiumGuide.PROGRESS, new Progress(p.id(), species, p.regions(), parts, carried));
        ElysiumGuide.LOG.info("{}: {} recorded animals now belong to their regions", player.getScoreboardName(), carried.size() - p.carried().size());
    }

    private Locals() {}
}
