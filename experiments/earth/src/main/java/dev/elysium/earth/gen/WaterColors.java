package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.GroundRules;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Sets the water colours in data/water_colors.json. Done in code because datapacks, Matcha's among them, load after a mod's own data.
 * A region's land has the colour of its rivers too: the game blends colours over some blocks, so other land would draw a
 * strip of its own water along every bank.
 */
public final class WaterColors implements ModInitializer {
    @Override public void onInitialize() {
        Map<String, Integer> colors = new HashMap<>();
        for (var e : JsonParser.parseString(Regions.text("water_colors.json")).getAsJsonObject().entrySet())
            if (!e.getKey().startsWith("_")) colors.put(e.getKey(), color(e.getValue()));
        colors.putAll(shores(colors.get("minecraft:river")));
        // One change for each colour, not for each of some thousand biomes.
        Map<Integer, Set<ResourceKey<Biome>>> biomes = new HashMap<>();
        colors.forEach((biome, color) -> biomes.computeIfAbsent(color, k -> new HashSet<>()).add(ResourceKey.create(Registries.BIOME, Identifier.parse(biome))));
        biomes.forEach((color, keys) -> BiomeModifications.create(Identifier.fromNamespaceAndPath("elysium_earthgen", "water_" + Integer.toHexString(color)))
                .add(ModificationPhase.POST_PROCESSING, context -> keys.contains(context.getBiomeKey()), context -> context.getEffects().setWaterColor(color)));
    }

    private static int color(JsonElement hex) { return Integer.parseInt(hex.getAsString().substring(1), 16); }

    /** The water colour of our own land biomes by region, but for those that regions with different water share. */
    private static Map<String, Integer> shores(int usual) {
        Map<String, Integer> kinds = new HashMap<>(Map.of("", usual));
        for (String kind : Regions.WATERS) {
            String file = "/data/elysium_earthgen/worldgen/biome/" + kind + "_river.json";
            try (var in = new InputStreamReader(WaterColors.class.getResourceAsStream(file), StandardCharsets.UTF_8)) {
                kinds.put(kind, color(JsonParser.parseReader(in).getAsJsonObject().getAsJsonObject("effects").get("water_color")));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        JsonObject all = JsonParser.parseString(Regions.text("regions.json")).getAsJsonObject();
        JsonArray names = all.getAsJsonArray("biomes");
        Map<String, Integer> colors = new HashMap<>();
        Set<String> mixed = new HashSet<>();
        for (var unit : all.getAsJsonObject("units").entrySet()) {
            String own = Regions.optional("ground/" + unit.getKey() + ".json");
            int water = kinds.get(own == null ? "" : new GroundRules(new StringReader(own), 0).water());
            for (int i : indices(unit.getValue().getAsJsonObject().getAsJsonObject("biomes").get("table"), new HashSet<>())) {
                String name = names.get(i).getAsString();
                Integer other = name.startsWith("elysium:") ? colors.putIfAbsent(name, water) : null;
                if (other != null && other != water) mixed.add(name);
            }
        }
        colors.keySet().removeAll(mixed);
        Regions.LOGGER.info("Earth: {} land biomes have their rivers' colour, {} are shared by regions with different water", colors.size(), mixed.size());
        return colors;
    }

    private static Set<Integer> indices(JsonElement table, Set<Integer> found) {
        if (table.isJsonArray()) for (JsonElement e : table.getAsJsonArray()) indices(e, found);
        else if (table.isJsonPrimitive()) found.add(table.getAsInt());
        return found;
    }
}
