package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.flora.NicheSelectorFeature;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The ecoregion of any place on Earth, and each one's {@link Region}. */
final class Regions {
    static final Logger LOGGER = LoggerFactory.getLogger("elysium_earth");
    private static final int CELLS = 1200, PER_DEGREE = 120, ICE = 65535;
    /** Stands in where the database has no region: temperate, plain soil. */
    private static final int OTHERWISE = 332;

    /** A biome with its trees feature, if the region's flora gives it one. */
    record Pick(Holder<Biome> biome, Holder<PlacedFeature> trees, boolean good) {
        private static final Map<Holder<Biome>, Pick> KNOWN = new ConcurrentHashMap<>();
        static Pick of(Holder<Biome> biome) {
            return KNOWN.computeIfAbsent(biome, b -> {
                Holder<PlacedFeature> trees = null;
                var steps = b.value().getGenerationSettings().features();
                int step = GenerationStep.Decoration.VEGETAL_DECORATION.ordinal();
                if (steps.size() > step) for (Holder<PlacedFeature> f : steps.get(step)) if (isTrees(f)) { trees = f; break; }
                boolean regional = b.unwrapKey().filter(k -> k.identifier().getNamespace().equals("elysium")).isPresent();
                return new Pick(b, trees, regional && b.value().getBaseTemperature() >= 0.15f);
            });
        }
        /** A region's trees layer: the generator places those itself, so that the far view shows the same trees. */
        static boolean isTrees(Holder<PlacedFeature> feature) {
            return feature.value().feature().value().config() instanceof NicheSelectorFeature.Config
                    && feature.unwrapKey().filter(k -> k.identifier().getPath().contains("/trees")).isPresent();
        }
    }

    /** Below a height, between two latitudes, a region gives way to another: the dry foot of a forested range. */
    private record Belt(double below, double south, double north, double west, double east, int use) {}

    private final Map<Integer, Region> regions = new HashMap<>();
    private final Map<Integer, List<Belt>> belts = new HashMap<>();
    /** The same by id, for they are asked for with every column. */
    private final Region[] region;
    @SuppressWarnings("unchecked") private final List<Belt>[] beltsOf = new List[1 << 16];
    private final AtomicReferenceArray<short[]> rasters = new AtomicReferenceArray<>(36 * 18);
    private static final short[] SEA = new short[0];
    /** The biome of lakes and rivers by the "water" of a region's ground rules; "" is the usual green. */
    private final Map<String, Pick> waters = new HashMap<>();
    static final List<String> WATERS = List.of("glacial", "clear", "muddy", "black");
    final Pick ice;

    Regions(Registry<Biome> biomes, long seed) {
        JsonObject all = JsonParser.parseString(text("regions.json")).getAsJsonObject();
        JsonArray names = all.getAsJsonArray("biomes");
        Holder<Biome> plains = biomes.getOrThrow(Biomes.PLAINS);
        int[] missing = new int[1];
        java.util.function.Function<Integer, Holder<Biome>> table = i -> biomes.get(ResourceKey.create(Registries.BIOME, Identifier.parse(names.get(i).getAsString())))
                .map(h -> (Holder<Biome>) h).orElseGet(() -> { if (missing[0]++ < 5) LOGGER.warn("No biome {}", names.get(i).getAsString()); return plains; });
        for (String id : all.getAsJsonObject("units").keySet()) {
            String own = optional("ground/" + id + ".json");
            regions.put(Integer.parseInt(id), new Region(Integer.parseInt(id), all.getAsJsonObject("units").getAsJsonObject(id), table, own, seed));
        }
        for (var e : JsonParser.parseString(text("standins.json")).getAsJsonObject().entrySet())
            if (!e.getKey().startsWith("_")) for (JsonElement id : e.getValue().getAsJsonArray()) regions.putIfAbsent(id.getAsInt(), regions.get(Integer.parseInt(e.getKey())));
        for (JsonElement e : JsonParser.parseString(text("belts.json")).getAsJsonArray()) {
            JsonObject b = e.getAsJsonObject();
            JsonArray lat = b.getAsJsonArray("latitude"), lon = b.getAsJsonArray("longitude");
            int use = b.get("use").getAsInt();
            if (!regions.containsKey(use)) throw new IllegalStateException("belts.json: no region " + use);
            belts.computeIfAbsent(b.get("region").getAsInt(), k -> new ArrayList<>())
                    .add(new Belt(b.get("below").getAsDouble(), lat.get(0).getAsDouble(), lat.get(1).getAsDouble(),
                            lon == null ? -180 : lon.get(0).getAsDouble(), lon == null ? 180 : lon.get(1).getAsDouble(), use));
        }
        waters.put("", Pick.of(biomes.getOrThrow(Biomes.RIVER)));
        for (String kind : WATERS)
            waters.put(kind, Pick.of(biomes.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("elysium_earthgen", kind + "_river")))));
        for (Region region : regions.values())
            if (!waters.containsKey(region.rules.water())) throw new IllegalStateException("ground rules: no water \"" + region.rules.water() + "\", only " + waters.keySet());
        region = new Region[1 << 16];
        for (int id = 0; id < region.length; id++) region[id] = regions.getOrDefault(id, regions.get(OTHERWISE));
        belts.forEach((id, list) -> beltsOf[id] = list);
        ice = Pick.of(biomes.getOrThrow(Biomes.SNOWY_PLAINS));
        LOGGER.info("Earth: {} ecoregions, {} table cells name a biome that is not loaded", regions.size(), missing[0]);
    }

    /** The region of an id from {@link #id}. */
    Region of(int id) { return region[id >>> 16 == 0 ? id : OTHERWISE]; }

    /** The biome of a region's lakes and rivers. */
    Pick fresh(int id) {
        return waters.get(of(id).rules.water());
    }

    boolean belted(int id) { return beltsOf[id] != null; }

    /** The region that rules at a height: {@code id}, or the one data/belts.json puts at its foot. */
    int belt(int id, double lon, double lat, double height) {
        List<Belt> all = beltsOf[id];
        if (all != null) for (Belt b : all) if (height < b.below && lat >= b.south && lat < b.north && lon >= b.west && lon < b.east) return b.use;
        return id;
    }

    boolean ice(int id) { return id == ICE; }

    /** The ecoregion at a place, 0 at sea. */
    int id(double lon, double lat) {
        double u = (lon + 180) * PER_DEGREE, v = (90 - lat) * PER_DEGREE;
        int col = Math.floorMod((int) Math.floor(u), 360 * PER_DEGREE), row = Math.clamp((int) Math.floor(v), 0, 180 * PER_DEGREE - 1);
        int ix = col / CELLS, iy = row / CELLS;
        short[] raster = rasters.get(iy * 36 + ix);
        if (raster == null) synchronized (rasters) {
            raster = rasters.get(iy * 36 + ix);
            if (raster == null) rasters.set(iy * 36 + ix, raster = raster(ix, iy));
        }
        return raster == SEA ? 0 : raster[row % CELLS * CELLS + col % CELLS] & 0xFFFF;
    }

    private static short[] raster(int ix, int iy) {
        try (InputStream in = Regions.class.getResourceAsStream("/elysium_earth/ecoregions/" + ix + "_" + iy + ".gz")) {
            if (in == null) return SEA;
            byte[] raw = new GZIPInputStream(in).readAllBytes();
            short[] out = new short[CELLS * CELLS];
            for (int i = 0; i < out.length; i++) out[i] = (short) (raw[2 * i] & 255 | raw[2 * i + 1] << 8);
            return out;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    static String optional(String name) {
        try (InputStream in = Regions.class.getResourceAsStream("/elysium_earth/" + name)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    static String text(String name) {
        String text = optional(name);
        if (text == null) throw new IllegalStateException("missing /elysium_earth/" + name);
        return text;
    }

    private static final Map<String, BlockState> BLOCKS = new ConcurrentHashMap<>();
    static BlockState block(String id) {
        return BLOCKS.computeIfAbsent(id, k -> BuiltInRegistries.BLOCK.getOptional(Identifier.parse(k))
                .orElseThrow(() -> new IllegalStateException("unknown block " + k)).defaultBlockState());
    }

    static List<Integer> reliefs() { return List.of(60, 400, 1500); }
}
