package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.GroundRules;
import dev.elysium.earth.gen.Regions.Pick;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** One ecoregion's part of data/regions.json, ready to ask: which biome, soil and rock a place has. */
final class Region {
    private record Soil(BlockState block, double share) {}

    final int id;
    final String name;
    final GroundRules rules;
    /** Share of the ground under crowns where the region has its trees. */
    final double treeCover;
    private final double lat0, latStep;
    private final Pick[][][] biomes;
    private final Double[] treeline;
    private final BlockState top, under;
    private final List<Soil> soils = new ArrayList<>();
    private final BlockState[] strata;
    private final double stratum;

    /** @param table the biome of each index in "biomes"; {@code own} rules go before the ones made from the soil */
    Region(int id, JsonObject json, Function<Integer, Holder<Biome>> table, String own, long seed) {
        this.id = id;
        name = json.get("name").getAsString();
        treeCover = json.has("tree_cover") && !json.get("tree_cover").isJsonNull() ? json.get("tree_cover").getAsDouble() : 0;
        JsonObject b = json.getAsJsonObject("biomes");
        lat0 = b.get("lat0").getAsDouble();
        latStep = b.get("lat_step").getAsDouble();
        treeline = new Double[json.getAsJsonArray("treeline_m").size()];
        for (int i = 0; i < treeline.length; i++) {
            JsonElement t = json.getAsJsonArray("treeline_m").get(i);
            treeline[i] = t.isJsonNull() ? null : t.getAsDouble();
        }
        JsonArray lats = b.getAsJsonArray("table");
        biomes = new Pick[lats.size()][][];
        for (int i = 0; i < biomes.length; i++) biomes[i] = settle(lats.get(i).getAsJsonArray(), table);

        JsonObject soil = json.getAsJsonObject("soil");
        top = block(soil.get("top"), Blocks.GRASS_BLOCK.defaultBlockState());
        under = block(soil.get("subsoil"), Blocks.DIRT.defaultBlockState());
        for (JsonElement e : soil.getAsJsonArray("soil"))
            soils.add(new Soil(Regions.block(e.getAsJsonObject().get("block").getAsString()), e.getAsJsonObject().get("share").getAsDouble()));
        if (soil.get("strata").isJsonNull()) { strata = null; stratum = 0; }
        else {
            JsonArray layers = soil.getAsJsonArray("strata");
            strata = new BlockState[layers.size()];
            for (int i = 0; i < strata.length; i++) strata[i] = Regions.block(layers.get(i).getAsString());
            stratum = Math.max(3, soil.get("strata_depth").getAsDouble());
        }
        rules = new GroundRules(new StringReader(rules(own, soil)), seed);
    }

    private static BlockState block(JsonElement id, BlockState otherwise) {
        return id == null || id.isJsonNull() ? otherwise : Regions.block(id.getAsString());
    }

    /**
     * The table of one latitude, with every cell on a regional biome that is not under permanent snow: placement also
     * picks plain biomes in very rugged country, which carry none of the region's plants, and snow plains above the
     * treeline, where summer has tundra (lasting snow comes from the ground rules).
     */
    private static Pick[][] settle(JsonArray reliefs, Function<Integer, Holder<Biome>> table) {
        int n = reliefs.size(), m = reliefs.get(0).getAsJsonArray().size();
        Pick[][] all = new Pick[n][m], made = new Pick[n][m];
        for (int r = 0; r < n; r++) for (int e = 0; e < m; e++) all[r][e] = Pick.of(table.apply(reliefs.get(r).getAsJsonArray().get(e).getAsInt()));
        for (int r = 0; r < n; r++) for (int e = 0; e < m; e++) {
            Pick best = all[r][e];
            if (!best.good()) {
                int cost = Integer.MAX_VALUE;
                // Another relief at this height first, then lower down, then higher up.
                for (int q = 0; q < n; q++) for (int f = 0; f < m; f++) {
                    if (!all[q][f].good()) continue;
                    int c = Math.abs(q - r) * 3 + (f <= e ? e - f : 2 * (f - e) + 20);
                    if (c < cost) { cost = c; best = all[q][f]; }
                }
            }
            made[r][e] = best;
        }
        return made;
    }

    private int bin(double lat) { return Math.clamp((int) Math.floor((lat - lat0) / latStep), 0, biomes.length - 1); }

    Pick biome(double lat, int relief, double elevation) {
        Pick[] row = biomes[bin(lat)][relief];
        return row[Math.clamp((int) (elevation / 100), 0, row.length - 1)];
    }

    /** Metres, or NaN where trees grow to every height the region has. */
    double treeline(double lat) {
        double at = (lat - lat0) / latStep - 0.5;
        int i = Math.clamp((int) Math.floor(at), 0, treeline.length - 1), j = Math.min(i + 1, treeline.length - 1);
        if (treeline[i] == null || treeline[j] == null) return Double.NaN;
        double t = Math.clamp(at - i, 0, 1);
        return treeline[i] * (1 - t) + treeline[j] * t;
    }

    /** The everyday soil: patches of bare earth in the region's own shares, on its usual top; without noise, the top alone. */
    /** @param amount multiplies the share of ground that soil patches take */
    BlockState top(double x, double z, Noise noise, double amount) {
        if (soils.isEmpty() || noise == null) return top;
        // Each soil has patches of its own size and place, with frayed edges; one noise for all would ring each with the next.
        double u = x + 5 * noise.at(x, z, 6, 32), v = z + 5 * noise.at(x, z, 6, 33);
        for (int i = 0; i < soils.size(); i++) if (noise.even(u, v, 11 + 6 * i, 34 + i) < soils.get(i).share * amount) return soils.get(i).block;
        return top;
    }

    BlockState under() { return under; }

    /** Whether its everyday ground is bare earth rather than turf. */
    boolean desert() { return !top.is(Blocks.GRASS_BLOCK); }

    /** What lies on its barest ground: its own dry earth, or gravel where it has none. */
    BlockState bare() {
        if (desert()) return top;
        for (Soil soil : soils) if (soil.block.is(Blocks.COARSE_DIRT) || soil.block.is(BlockTags.SAND) || soil.block.is(BlockTags.TERRACOTTA)) return soil.block;
        return Blocks.GRAVEL.defaultBlockState();
    }

    /** Beds where the region's rock is layered, else null: each a few metres thick, gently warped. */
    BlockState bed(double x, double y, double z, Noise noise) {
        return strata == null ? null : bed(strata, Math.max(4, stratum / strata.length), x, y, z, noise);
    }

    /** @param thick metres of one bed */
    static BlockState bed(BlockState[] strata, double thick, double x, double y, double z, Noise noise) {
        double depth = (y + 14 * noise.at(x, z, 1300, 41)) / thick;
        long bed = (long) Math.floor(depth + 0.35 * noise.at(x, z, 190, 42));
        // The order repeats with a seeded skip now and then, so that no two cliffs read alike.
        return strata[(int) Math.floorMod(bed + (noise.hash(bed, 0, 43) < 0.25 ? 1 : 0), strata.length)];
    }

    /** The region's own ground rules; a file without "rocks" only changes some of the ones made from the soil. */
    private String rules(String own, JsonObject soil) {
        if (own == null) return defaults(soil);
        JsonObject given = JsonParser.parseString(own).getAsJsonObject();
        if (given.has("rocks")) return own;
        JsonObject all = JsonParser.parseString(defaults(soil)).getAsJsonObject();
        given.entrySet().forEach(e -> all.add(e.getKey(), e.getValue()));
        return all.toString();
    }

    /** Ground rules for a region that has none of its own, from its rock and treeline. */
    private String defaults(JsonObject soil) {
        JsonArray rock = soil.getAsJsonArray("rock");
        if (rock.isEmpty()) rock = strings("minecraft:stone");
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.add("scree", numbers(33, 41));
        o.add("rock", numbers(41, 52));
        JsonObject rocks = new JsonObject();
        rocks.addProperty("layout", "patches");
        rocks.addProperty("size", 260);
        rocks.addProperty("joint", 60);
        rocks.add("blocks", rock);
        o.add("rocks", rocks);
        o.add("scree_blocks", strings("minecraft:gravel", rock.get(rock.size() - 1).getAsString(), "minecraft:gravel", rock.get(0).getAsString()));
        JsonArray at = new JsonArray();
        for (int i = 0; i < treeline.length; i++) if (treeline[i] != null) at.add(numbers(lat0 + latStep * (i + 0.5), treeline[i]));
        if (!at.isEmpty()) {
            JsonObject line = new JsonObject();
            line.add("at", at);
            line.addProperty("blend", 260);
            line.addProperty("north", -70);
            line.addProperty("south", 70);
            o.add("tree_line", line);
            JsonObject alpine = new JsonObject();
            alpine.addProperty("rock_share", 0.25);
            alpine.add("blocks", strings("minecraft:grass_block", "minecraft:grass_block", "minecraft:coarse_dirt", "minecraft:gravel"));
            o.add("alpine", alpine);
            double low = at.get(0).getAsJsonArray().get(1).getAsDouble();
            JsonObject snow = new JsonObject();
            snow.addProperty("from", low + 450);
            snow.addProperty("full", low + 1500);
            snow.addProperty("north", -300);
            snow.addProperty("max_slope", 46);
            o.add("snow", snow);
        }
        JsonObject facing = new JsonObject(), north = new JsonObject(), south = new JsonObject();
        facing.addProperty("min_slope", 9);
        north.addProperty("trees", 1.15); north.addProperty("shrubs", 0.8);
        south.addProperty("trees", 0.75); south.addProperty("shrubs", 1.3);
        facing.add("north", north); facing.add("south", south);
        o.add("facing", facing);
        return o.toString();
    }

    private static JsonArray numbers(double... values) { JsonArray a = new JsonArray(); for (double v : values) a.add(v); return a; }
    private static JsonArray strings(String... values) { JsonArray a = new JsonArray(); for (String v : values) a.add(v); return a; }

    /** For checks: parses rules without a region. */
    static void check(String rules) { new GroundRules(new StringReader(JsonParser.parseString(rules).toString()), 0); }
}
