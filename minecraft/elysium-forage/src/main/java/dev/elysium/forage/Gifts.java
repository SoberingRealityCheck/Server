package dev.elysium.forage;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.guide.Guide;
import dev.elysium.guide.Regions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a raven brings: a plant that grows in this ecoregion, or a pick from one of the raven loot tables. Every raven has
 * its own taste, drawn from its id, so one keeps bringing bones and another bits of the old world. Numbers in ravens.json.
 */
final class Gifts {
    private static final String PLANT = "plant", KEEPSAKE = "keepsake", TREASURE = "treasure";
    private static final Map<String, Double> LIKES = new LinkedHashMap<>();
    private static final Set<String> DULL = new HashSet<>();
    /** Tree genus to sapling: the blocks a tree is drawn with here often belong to another tree. */
    private static final Map<String, String> SAPLINGS = new HashMap<>();
    /** So many kinds of plants make a region varied. */
    private static final int VARIED = 5;
    private static double treasure;

    static void load() {
        try (var in = new InputStreamReader(Gifts.class.getResourceAsStream("/elysium_forage/ravens.json"), StandardCharsets.UTF_8)) {
            JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
            for (var e : all.getAsJsonObject("likes").entrySet()) LIKES.put(e.getKey(), e.getValue().getAsDouble());
            for (JsonElement e : all.getAsJsonArray("dull")) DULL.add(e.getAsString());
            for (var e : all.getAsJsonObject("saplings").entrySet()) SAPLINGS.put(e.getKey(), e.getValue().getAsString());
            treasure = all.get("treasure").getAsDouble();
        } catch (Exception e) {
            throw new IllegalStateException("elysium_forage: cannot read ravens.json", e);
        }
    }

    static ItemStack pick(ServerLevel level, Entity raven) {
        RandomSource random = raven.getRandom();
        String kind = random.nextDouble() < treasure ? TREASURE : liked(raven, random);
        ItemStack gift = kind.equals(PLANT) ? plant(level, raven.blockPosition(), random) : roll(level, raven, kind);
        if (gift.isEmpty()) gift = roll(level, raven, KEEPSAKE);
        return gift.isEmpty() ? new ItemStack(Items.FEATHER) : gift;
    }

    private static String liked(Entity raven, RandomSource random) {
        RandomSource taste = RandomSource.create(raven.getUUID().getLeastSignificantBits());
        Map<String, Double> weights = new LinkedHashMap<>();
        double sum = 0;
        for (var e : LIKES.entrySet()) {
            double whim = taste.nextDouble(), weight = e.getValue() * (0.3 + 2.7 * whim * whim);
            weights.put(e.getKey(), weight);
            sum += weight;
        }
        double at = random.nextDouble() * sum;
        for (var e : weights.entrySet()) if ((at -= e.getValue()) < 0) return e.getKey();
        return KEEPSAKE;
    }

    private static ItemStack roll(ServerLevel level, Entity raven, String table) {
        ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(ElysiumForage.ID, "gameplay/raven/" + table));
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, raven.position())
                .withParameter(LootContextParams.THIS_ENTITY, raven).create(LootContextParamSets.GIFT);
        List<ItemStack> found = level.getServer().reloadableRegistries().getLootTable(key).getRandomItems(params);
        return found.isEmpty() ? ItemStack.EMPTY : found.getFirst();
    }

    /** A flower, a cutting, a sapling or a nut of something that really grows in this ecoregion. */
    private static ItemStack plant(ServerLevel level, BlockPos pos, RandomSource random) {
        Set<Item> found = new LinkedHashSet<>();
        for (Plant p : Plant.ALL.values()) if (p.dropped() != null && !p.regions().isEmpty() && p.grows(level, pos)) found.add(p.dropped());
        Guide.Chapter here = null;
        try {
            here = Guide.CHAPTERS.get(Regions.at(level, pos.getX(), pos.getZ()));
        } catch (RuntimeException e) {                             // the map of this place is still loading
            ElysiumForage.LOG.debug("no ecoregion yet at {}", pos);
        }
        if (here != null) for (Guide.Species s : here.species()) {
            if (s.animal()) continue;
            String sapling = SAPLINGS.get(s.latin().split(" ")[0]);
            if (sapling != null && !s.leaves().isEmpty()) BuiltInRegistries.ITEM.getOptional(Identifier.parse(sapling)).ifPresent(found::add);
            for (String id : s.blocks()) {
                if (DULL.contains(id)) continue;
                Item item = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).map(Block::asItem).orElse(Items.AIR);
                if (item != Items.AIR) found.add(item);
            }
        }
        // Where little grows, or little is known of what does, it brings other things more often.
        int pick = random.nextInt(Math.max(VARIED, found.size()));
        return pick >= found.size() ? ItemStack.EMPTY : new ItemStack(List.copyOf(found).get(pick), 1 + random.nextInt(3));
    }

    private Gifts() {}
}
