package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A region's land animals: the variant's "fauna" list replaces the parent's CREATURE spawns. Monsters, ambient,
 * water and other categories, the spawn costs and the creature probability stay the parent's. Seasonal Spawns
 * still applies, because it vetoes picks by biome tags, which variants inherit from their parents.
 *
 * Table entry: {"type": "minecraft:fox", "weight": 8, "min": 2, "max": 4}. Unknown entity ids are skipped with a
 * warning; if none resolve, the parent's list is kept.
 *
 * Birds and Flocks picks its flocks from the same list by the parent's biome tags, which would put penguins in Canada and
 * nothing in regions with a list of their own. So birds.json (variants/birds.py) decides them for every variant.
 */
public final class Fauna {
    private Fauna() {}

    private static final Field SPAWNERS, COSTS, PROBABILITY;
    private static final Constructor<MobSpawnSettings> CTOR;
    static {
        try {
            SPAWNERS = MobSpawnSettings.class.getDeclaredField("spawners"); SPAWNERS.setAccessible(true);
            COSTS = MobSpawnSettings.class.getDeclaredField("mobSpawnCosts"); COSTS.setAccessible(true);
            PROBABILITY = MobSpawnSettings.class.getDeclaredField("creatureGenerationProbability"); PROBABILITY.setAccessible(true);
            CTOR = MobSpawnSettings.class.getDeclaredConstructor(float.class, Map.class, Map.class); CTOR.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("MobSpawnSettings layout changed", e);
        }
    }

    private static final String BIRDS = "birdsandflocks";
    private static final JsonObject FLOCKS = flocks();

    private static JsonObject flocks() {
        try (InputStream in = Fauna.class.getResourceAsStream("/elysium_atlas/birds.json")) {
            return in == null ? null : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("cannot read birds.json", e);
        }
    }

    /** The region's birds for this kind of land, or null where the table does not know the region. */
    private static JsonArray birds(Variants.Def variant) {
        if (FLOCKS == null || variant.regions().isEmpty() || !FabricLoader.getInstance().isModLoaded(BIRDS)) return null;
        String region = variant.regions().getFirst().split(":")[1];
        JsonObject homes = FLOCKS.getAsJsonObject("regions").getAsJsonObject(region);
        JsonElement kind = FLOCKS.getAsJsonObject("habitats").get(variant.parent().toString());
        if (homes == null || kind == null) return null;
        return homes.has(kind.getAsString()) ? homes.getAsJsonArray(kind.getAsString()) : new JsonArray();
    }

    /** The spawns of a variant: its own animals or else its parent's, and its region's birds. */
    @SuppressWarnings("unchecked")
    public static MobSpawnSettings of(Variants.Def variant, MobSpawnSettings parent) {
        List<Weighted<MobSpawnSettings.SpawnerData>> list = variant.fauna() == null ? new ArrayList<>() : animals(variant.id(), variant.fauna());
        JsonArray birds = birds(variant);
        if (list.isEmpty()) {
            if (birds == null) return parent;
            list.addAll(parent.getMobs(MobCategory.CREATURE).unwrap());
        }
        if (birds != null) {
            list.removeIf(w -> BuiltInRegistries.ENTITY_TYPE.getKey(w.value().type()).getNamespace().equals(BIRDS));
            int others = list.stream().mapToInt(Weighted::weight).sum();
            double share = 0;
            for (JsonElement el : birds) share += el.getAsJsonObject().get("share").getAsDouble();
            for (JsonElement el : birds) {
                JsonObject o = el.getAsJsonObject();
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(o.get("type").getAsString())).orElse(null);
                if (type == null) { Atlas.LOG.warn("biome variant {}: unknown bird {}", variant.id(), o.get("type")); continue; }
                // Land without other animals still gets a few birds.
                int weight = (int) Math.max(1, Math.round(Math.max(others, 10) * o.get("share").getAsDouble() / (1 - share)));
                list.add(new Weighted<>(new MobSpawnSettings.SpawnerData(type, o.get("min").getAsInt(), o.get("max").getAsInt()), weight));
            }
        }
        try {
            Map<MobCategory, WeightedList<MobSpawnSettings.SpawnerData>> spawners = new EnumMap<>(MobCategory.class);
            spawners.putAll((Map<MobCategory, WeightedList<MobSpawnSettings.SpawnerData>>) SPAWNERS.get(parent));
            spawners.put(MobCategory.CREATURE, WeightedList.of(list));
            return CTOR.newInstance(PROBABILITY.getFloat(parent), spawners, COSTS.get(parent));
        } catch (ReflectiveOperationException e) {
            Atlas.LOG.warn("biome variant {}: cannot set fauna, keeping parent spawns", variant.id(), e);
            return parent;
        }
    }

    private static List<Weighted<MobSpawnSettings.SpawnerData>> animals(Identifier variant, JsonArray fauna) {
        List<Weighted<MobSpawnSettings.SpawnerData>> list = new ArrayList<>();
        for (JsonElement el : fauna) {
            JsonObject o = el.getAsJsonObject();
            Identifier id = Identifier.parse(o.get("type").getAsString());
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            if (type == null) { Atlas.LOG.warn("biome variant {}: unknown animal {}", variant, id); continue; }
            int min = o.has("min") ? o.get("min").getAsInt() : 1, max = o.has("max") ? o.get("max").getAsInt() : Math.max(min, 3);
            list.add(new Weighted<>(new MobSpawnSettings.SpawnerData(type, min, max), o.has("weight") ? o.get("weight").getAsInt() : 10));
        }
        return list;
    }
}
