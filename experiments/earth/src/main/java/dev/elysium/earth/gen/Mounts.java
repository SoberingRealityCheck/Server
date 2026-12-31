package dev.elysium.earth.gen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;

/**
 * Riding animals for the guards of ruins: those that live wild where the ruin stands (data/mounts.json says which can carry
 * a rider). The rider steers; when it dies the animal stays, saddled and still wild.
 */
final class Mounts {
    private static final Map<String, Integer> WEIGHTS = read();

    private static Map<String, Integer> read() {
        try (var in = new InputStreamReader(Mounts.class.getResourceAsStream("/elysium_earth/mounts.json"), StandardCharsets.UTF_8)) {
            Map<String, Integer> all = new TreeMap<>();
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) if (e.getValue() instanceof JsonObject o) all.put(e.getKey(), o.get("weight").getAsInt());
            return all;
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    /** Those of a biome with their weights, in a fixed order. */
    static Map<String, Integer> of(Biome biome) {
        Map<String, Integer> here = new TreeMap<>();
        for (var wild : biome.getMobSettings().getMobs(MobCategory.CREATURE).unwrap()) {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(wild.value().type()).toString();
            if (WEIGHTS.containsKey(id)) here.put(id, WEIGHTS.get(id));
        }
        return here;
    }

    /** An animal with a saddle on, and a rider. */
    static CompoundTag under(String animal, CompoundTag rider) {
        CompoundTag mount = new CompoundTag(), saddle = new CompoundTag(), worn = new CompoundTag();
        mount.putString("id", animal);
        saddle.putString("id", "minecraft:saddle"); saddle.putInt("count", 1);
        worn.put("saddle", saddle);
        mount.put("equipment", worn);
        ListTag riders = new ListTag();
        riders.add(rider);
        mount.put("Passengers", riders);
        return mount;
    }
}
