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
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;

/**
 * Riding animals for the guards of ruins: those that live wild where the ruin stands (data/mounts.json says which can carry
 * a rider). The rider steers; when it dies the animal stays, saddled: an elk still wild, a horse or donkey broken in and nobody's.
 */
final class Mounts {
    private static final Map<String, Integer> WEIGHTS = read();

    private static final Identifier SHOES = Identifier.fromNamespaceAndPath("elysium_mounts", "iron_horseshoes");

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
    static CompoundTag under(String animal, CompoundTag rider, RandomSource r) {
        CompoundTag mount = new CompoundTag(), saddle = new CompoundTag(), worn = new CompoundTag();
        mount.putString("id", animal);
        // One of the horse kind that is still wild throws off whoever sits on it within seconds. An elk does not.
        if (animal.startsWith("minecraft:")) mount.putBoolean("Tame", true);
        saddle.putString("id", "minecraft:saddle"); saddle.putInt("count", 1);
        worn.put("saddle", saddle);
        // Only the horse kind can be shod. One in four has the shoes that cross water, and may leave them behind.
        if (r.nextInt(4) == 0 && !animal.equals("elysium_mounts:elk") && BuiltInRegistries.ITEM.containsKey(SHOES)) {
            CompoundTag shoes = new CompoundTag(), more = new CompoundTag(), prayer = new CompoundTag(), chances = new CompoundTag();
            shoes.putString("id", SHOES.toString()); shoes.putInt("count", 1);
            prayer.putInt("elysium_mounts:wave_rider", 1);
            more.put("minecraft:enchantments", prayer);
            shoes.put("components", more);
            worn.put("feet", shoes);
            chances.putFloat("feet", 0.3f);
            mount.put("drop_chances", chances);
        }
        mount.put("equipment", worn);
        ListTag riders = new ListTag();
        riders.add(rider);
        mount.put("Passengers", riders);
        return mount;
    }
}
