package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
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

    @SuppressWarnings("unchecked")
    public static MobSpawnSettings override(Identifier variant, MobSpawnSettings parent, JsonArray fauna) {
        List<Weighted<MobSpawnSettings.SpawnerData>> list = new ArrayList<>();
        for (JsonElement el : fauna) {
            JsonObject o = el.getAsJsonObject();
            Identifier id = Identifier.parse(o.get("type").getAsString());
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            if (type == null) { Atlas.LOG.warn("biome variant {}: unknown animal {}", variant, id); continue; }
            int min = o.has("min") ? o.get("min").getAsInt() : 1, max = o.has("max") ? o.get("max").getAsInt() : Math.max(min, 3);
            list.add(new Weighted<>(new MobSpawnSettings.SpawnerData(type, min, max), o.has("weight") ? o.get("weight").getAsInt() : 10));
        }
        if (list.isEmpty()) return parent;
        try {
            Map<MobCategory, WeightedList<MobSpawnSettings.SpawnerData>> spawners = new EnumMap<>(MobCategory.class);
            spawners.putAll((Map<MobCategory, WeightedList<MobSpawnSettings.SpawnerData>>) SPAWNERS.get(parent));
            spawners.put(MobCategory.CREATURE, WeightedList.of(list));
            return CTOR.newInstance(PROBABILITY.getFloat(parent), spawners, COSTS.get(parent));
        } catch (ReflectiveOperationException e) {
            Atlas.LOG.warn("biome variant {}: cannot set fauna, keeping parent spawns", variant, e);
            return parent;
        }
    }
}
