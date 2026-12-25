package dev.elysium.atlas.site;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.TagValueInput;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The warp station's trial spawners. The bake lists where one may go and, per floor and machine, how many to use
 * and how big a wave is (sites/warp_spawners.json, written by bake/warp/spawners.py). The draw comes from the world
 * seed and the site, so every station in every world is laid out differently and every chunk agrees on it.
 */
final class StationSpawners {
    private static JsonArray groups;

    private StationSpawners() {}

    static void place(WorldGenLevel level, Sites.Site s, BoundingBox chunk) {
        Random r = new Random(level.getSeed() ^ s.id().hashCode() * 0x9E3779B97F4A7C15L);
        for (JsonElement e : groups()) {
            JsonObject g = e.getAsJsonObject();
            List<JsonElement> spots = new ArrayList<>(g.getAsJsonArray("spots").asList());
            Collections.shuffle(spots, r);
            int n = draw(r, g, "pick");
            for (int i = 0; i < n; i++) {
                JsonArray at = spots.get(i).getAsJsonArray();
                BlockPos pos = new BlockPos(s.x0() + at.get(0).getAsInt(), s.y0() + at.get(1).getAsInt(), s.z0() + at.get(2).getAsInt());
                // drawn for every spot, inside this chunk or not, so the sequence never depends on the chunk
                int total = draw(r, g, "total"), atOnce = draw(r, g, "at_once");
                if (chunk.isInside(pos)) set(level, pos, g.get("mob").getAsString(), total, atOnce);
            }
        }
    }

    private static int draw(Random r, JsonObject g, String key) {
        JsonArray range = g.getAsJsonArray(key);
        int lo = range.get(0).getAsInt(), hi = range.get(1).getAsInt();
        return lo + r.nextInt(hi - lo + 1);
    }

    private static String entity(String mob) {
        if (!mob.equals("drone")) return "minecraft:" + mob;
        // without the gunbot mod the drone spawners still hold something that flies and shoots
        return FabricLoader.getInstance().isModLoaded("elysium_sentry") ? "elysium_sentry:drone" : "minecraft:breeze";
    }

    private static void set(WorldGenLevel level, BlockPos pos, String mob, int total, int atOnce) {
        level.setBlock(pos, Blocks.TRIAL_SPAWNER.defaultBlockState(), 2);
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return;
        CompoundTag entity = new CompoundTag();
        entity.putString("id", entity(mob));
        CompoundTag data = new CompoundTag();
        data.put("entity", entity);
        CompoundTag choice = new CompoundTag();
        choice.putInt("weight", 1);
        choice.put("data", data);
        ListTag potentials = new ListTag();
        potentials.add(choice);
        CompoundTag config = new CompoundTag();
        config.put("spawn_potentials", potentials);
        config.putInt("spawn_range", 3);
        config.putFloat("total_mobs", total);
        config.putFloat("simultaneous_mobs", atOnce);
        config.putFloat("total_mobs_added_per_player", 1);
        config.putFloat("simultaneous_mobs_added_per_player", 0.5f);
        config.putInt("ticks_between_spawn", 60);
        // the vanilla default pays out trial keys, and the station has no vault to use them on
        CompoundTag loot = new CompoundTag();
        loot.putString("data", "elysium_atlas:spawners/warp_station");
        loot.putInt("weight", 1);
        ListTag tables = new ListTag();
        tables.add(loot);
        config.put("loot_tables_to_eject", tables);
        CompoundTag tag = new CompoundTag();
        tag.put("normal_config", config);
        tag.put("ominous_config", config.copy());
        tag.putInt("required_player_range", 12);
        be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
    }

    private static JsonArray groups() {
        JsonArray g = groups;
        if (g != null) return g;
        try (InputStream in = StationSpawners.class.getResourceAsStream("/data/elysium_atlas/sites/warp_spawners.json")) {
            if (in == null) throw new IOException("missing warp_spawners.json in the mod jar");
            return groups = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
