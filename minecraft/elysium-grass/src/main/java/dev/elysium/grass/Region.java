package dev.elysium.grass;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;

/**
 * One biome's own grass: a seed, and what regions.json says about the ecoregion
 * it belongs to, each value picked by that seed from the region's range.
 * Height is in blocks. The file is made from the region yaml by tools/regions.py.
 */
record Region(int seed, float cover, float height, float lean, float straw, float seedHeads, float patchy, Change[] year, Look look) {
    /** What the time of year does: straw from -1 (no dead grass) over 0 (as in summer) to 1 (all dead), the others multiply. */
    record Change(float straw, float height, float seedHeads) {
        static final Change NONE = new Change(0F, 1F, 1F);

        float straw(float summer) {
            return straw < 0F ? summer * (1F + straw) : summer + (1F - summer) * straw;
        }
    }

    /** The curves have 12 steps from early spring, or in the tropics 6 from early wet, which begins `wetFrom` months after early spring does. */
    private record Look(Map<String, float[]> ranges, Map<String, float[]> seasons, Map<String, float[][]> bloom, float[][] others,
                        Map<String, Map<String, Tree>> blossom, int wetFrom) {
        Change at(float months) {
            return seasons.isEmpty() ? Change.NONE : new Change(at("straw", months), at("height", months), at("seed_heads", months));
        }

        private float at(String curve, float months) {
            float[] steps = seasons.get(curve);
            // a step holds in its middle, and the grass turns gradually from one to the next
            float at = (steps.length == 12 ? months : (months + 12F - wetFrom) / 2F) - 0.5F;
            int i = (int) Math.floor(at);
            return Meadow.lerp(steps[Math.floorMod(i, steps.length)], steps[Math.floorMod(i + 1, steps.length)], at - i);
        }
    }

    /** When a tree's blossom is out, and the block and colour it is drawn with then, or null for its own. */
    record Tree(float[] months, String show, int tint) {}

    private static final String[] KEYS = {"cover", "height", "lean", "straw", "seed_heads", "patchy"};
    private static final String[] CURVES = {"straw", "height", "seed_heads"};
    /** Months by which a biome may be ahead of or behind the rest of its region. */
    private static final float EARLY = 0.35F;
    /** For biomes outside our regions: light, short, green grass. */
    private static final Look OTHER = new Look(Map.of("cover", new float[] {0.1F, 0.3F}, "height", new float[] {0.40F, 0.60F}, "lean", new float[] {0.12F, 0.30F},
            "straw", new float[] {0F, 0.15F}, "seed_heads", new float[] {0F, 0.2F}, "patchy", new float[] {0.3F, 0.6F}), Map.of(), Map.of(), null, Map.of(), 0);
    /** Every block that some region's wildflowers are drawn with. */
    static final Set<String> FLOWERS = new HashSet<>();
    /** Every block that some region's trees carry as blossom. */
    static final Set<String> BLOSSOMS = new HashSet<>();
    private static final Map<String, Look> LOOKS = load();
    static final Region PLAIN = pick(0, OTHER);
    private static final Map<Identifier, Region> CACHE = new ConcurrentHashMap<>();

    static Region of(Identifier biome) {
        return CACHE.computeIfAbsent(biome, Region::make);
    }

    Change now() {
        return year[Seasons.term()];
    }

    /** When a flower block blooms here, as from and to in months, or null where we don't know. */
    float[][] bloom(String block) {
        return look.bloom.getOrDefault(block, look.others);
    }

    /** For a tree's blossom block, when it is out by the leaf block that grows beside it. Empty where none of our trees has it. */
    Map<String, Tree> blossom(String block) {
        return look.blossom.getOrDefault(block, Map.of());
    }

    private static Region make(Identifier biome) {
        String[] path = biome.getPath().split("/"); // elysium:eco/392/plains
        String number = !ElysiumGrass.settings.region.isEmpty() ? ElysiumGrass.settings.region : path.length > 2 && path[0].equals("eco") ? path[1] : "";
        return pick(biome.hashCode(), LOOKS.getOrDefault(number, OTHER));
    }

    private static Region pick(int seed, Look look) {
        float[] v = new float[KEYS.length];
        for (int i = 0; i < v.length; i++) {
            float[] range = look.ranges.get(KEYS[i]);
            v[i] = Meadow.range(range[0], range[1], seed, 7 + i);
        }
        Change[] year = new Change[Seasons.TERMS];
        float shift = Meadow.range(-EARLY, EARLY, seed, 7 + v.length);
        for (int term = 0; term < year.length; term++) year[term] = look.at((term + 0.5F) / 2F + shift);
        return new Region(seed, v[0], v[1], v[2], v[3], v[4], v[5], year, look);
    }

    private static Map<String, Look> load() {
        Map<String, Look> looks = new HashMap<>();
        try (Reader in = new InputStreamReader(Region.class.getResourceAsStream("/regions.json"), StandardCharsets.UTF_8)) {
            for (var e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                if (!(e.getValue() instanceof JsonObject o) || !o.has("cover")) continue;
                Map<String, float[]> ranges = new HashMap<>();
                for (String key : KEYS) {
                    ranges.put(key, pair(o.getAsJsonArray(key)));
                }
                Map<String, float[]> seasons = new HashMap<>();
                for (String curve : CURVES) {
                    var steps = o.getAsJsonObject("seasons").getAsJsonArray(curve);
                    float[] values = new float[steps.size()];
                    for (int i = 0; i < values.length; i++) values[i] = steps.get(i).getAsFloat();
                    seasons.put(curve, values);
                }
                Map<String, float[][]> bloom = new HashMap<>();
                for (var flower : o.getAsJsonObject("bloom").entrySet()) {
                    var times = flower.getValue().getAsJsonArray();
                    float[][] months = new float[times.size()][];
                    for (int i = 0; i < months.length; i++) months[i] = pair(times.get(i).getAsJsonArray());
                    bloom.put(flower.getKey(), months);
                }
                FLOWERS.addAll(bloom.keySet());
                Map<String, Map<String, Tree>> blossom = new HashMap<>();
                for (var block : o.getAsJsonObject("blossom").entrySet()) {
                    Map<String, Tree> trees = new HashMap<>();
                    for (var leaf : block.getValue().getAsJsonObject().entrySet()) {
                        JsonObject tree = leaf.getValue().getAsJsonObject();
                        trees.put(leaf.getKey(), new Tree(pair(tree.getAsJsonArray("months")), tree.has("show") ? tree.get("show").getAsString() : null,
                                tree.has("tint") ? tree.get("tint").getAsInt() : 0xFFFFFF));
                    }
                    blossom.put(block.getKey(), trees);
                }
                BLOSSOMS.addAll(blossom.keySet());
                looks.put(e.getKey(), new Look(ranges, seasons, bloom, new float[][] {pair(o.getAsJsonArray("bloom_others"))}, blossom,
                        o.has("wet_from") ? o.get("wet_from").getAsInt() : 0));
            }
        } catch (IOException | RuntimeException e) {
            ElysiumGrass.LOG.warn("regions.json could not be read, every region gets the same grass", e);
        }
        return looks;
    }

    private static float[] pair(JsonArray of) {
        return new float[] {of.get(0).getAsFloat(), of.get(1).getAsFloat()};
    }
}
