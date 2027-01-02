package dev.elysium.forage;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.flora.Ground;
import dev.elysium.guide.Guide;
import dev.elysium.guide.Regions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A wild plant that some animal eats, from plants.json. The Field Guide's studies name it by the same word. Several trees
 * share one kind of leaves, so a plant can be narrowed to its ecoregions and to the heights it grows at. One with "species"
 * (the start of a Latin name) grows wherever the Field Guide's chapter says that block is one of them. One with a "use"
 * is instead whatever gives that item under the shears ({@link Harvest}), of the genera listed, if any are.
 */
record Plant(Set<Block> blocks, String season, Set<Integer> regions, int low, int high, Identifier drop, float chance, List<Identifier> recipes, Item use, List<String> genera, List<String> species) {
    static final Map<String, Plant> ALL = new HashMap<>();
    static final Set<Identifier> EATERS = new HashSet<>();

    static void load() {
        try (var in = new InputStreamReader(Plant.class.getResourceAsStream("/elysium_forage/plants.json"), StandardCharsets.UTF_8)) {
            JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
            for (String id : list(all, "eaters")) EATERS.add(Identifier.parse(id));
            for (var e : all.getAsJsonObject("plants").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                Set<Block> blocks = new HashSet<>();
                for (String id : list(o, "blocks")) BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).ifPresent(blocks::add);
                Item use = o.has("use") ? BuiltInRegistries.ITEM.getValue(Identifier.parse(o.get("use").getAsString())) : null;
                if (use != null) blocks.addAll(Harvest.blocks(use));
                Set<Integer> regions = new HashSet<>();
                for (String r : list(o, "regions")) regions.add(Integer.parseInt(r));
                List<String> height = list(o, "height");
                ALL.put(e.getKey(), new Plant(blocks, o.get("season").getAsString(), regions,
                        height.isEmpty() ? Integer.MIN_VALUE : Integer.parseInt(height.get(0)), height.isEmpty() ? Integer.MAX_VALUE : Integer.parseInt(height.get(1)),
                        o.has("drop") ? Identifier.parse(o.get("drop").getAsString()) : null, o.has("chance") ? o.get("chance").getAsFloat() : 0,
                        list(o, "recipes").stream().map(Identifier::parse).toList(), use, list(o, "genera"), list(o, "species")));
            }
        } catch (Exception e) {
            throw new IllegalStateException("elysium_forage: cannot read plants.json", e);
        }
    }

    private static List<String> list(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        if (o.has(key)) for (JsonElement e : o.getAsJsonArray(key)) out.add(e.getAsString());
        return out;
    }

    boolean is(Level level, BlockPos pos, BlockState state) {
        if (!blocks.contains(state.getBlock())) return false;
        if (use == null) return grows(level, pos, state.getBlock());
        Harvest.Part part = Harvest.at(level, pos, state);
        return part != null && part.item() == use && (genera.isEmpty() || genera.contains(part.latin().split(" ")[0]));
    }

    /** Whether it grows in some places only. */
    boolean local() { return !regions.isEmpty() || !species.isEmpty(); }

    /** Whether this plant is the one that the block, or any of its blocks, stands for here. Heights are metres, so they only count at 1:1. */
    boolean grows(Level level, BlockPos pos, Block block) {
        if (!local()) return true;
        try {
            int region = Regions.at(level, pos.getX(), pos.getZ());
            if (!regions.isEmpty() && !regions.contains(region) || !species.isEmpty() && !listed(region, block)) return false;
            return Ground.of(level) == null || pos.getY() >= low && pos.getY() <= high;
        } catch (RuntimeException e) {                             // the map of this place is still loading
            return false;
        }
    }

    private boolean listed(int region, Block block) {
        Guide.Chapter chapter = Guide.CHAPTERS.get(region);
        if (chapter == null) return false;
        String id = block == null ? null : BuiltInRegistries.BLOCK.getKey(block).toString();
        return chapter.species().stream().anyMatch(s -> !s.animal() && species.stream().anyMatch(s.latin()::startsWith)
                && (id == null || s.leaves().contains(id) || s.blocks().contains(id)));
    }

    Item dropped() { return drop == null ? null : BuiltInRegistries.ITEM.getOptional(drop).orElse(null); }
}
