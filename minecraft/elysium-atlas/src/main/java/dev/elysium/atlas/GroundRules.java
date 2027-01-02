package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.Reader;
import java.util.IdentityHashMap;
import java.util.Map;

/** What lies on real ground in one ecoregion, for the 1:1 world. Format and units: ground/README.md. */
public final class GroundRules {
    /** Blocks are null where the ecoregion's own soil applies; trees and shrubs multiply its usual cover. */
    public record Ground(String top, String under, double trees, double shrubs, Kind kind) {}

    public enum Kind { SOIL, WET, OPEN, PLAYA, ALPINE, SCREE, ROCK, SNOW }

    private final JsonObject rules;
    private final JsonObject rocks;
    private final String[] rockBlocks;
    private final String[] screeBlocks;
    private final long seed;
    /** The lists of names in the rules, read once; only filled while this is made. */
    private final Map<JsonArray, String[]> lists = new IdentityHashMap<>();

    public GroundRules(Reader json, long seed) {
        rules = readied(JsonParser.parseReader(json)).getAsJsonObject();
        rocks = rules.getAsJsonObject("rocks");
        rockBlocks = strings(rocks, "blocks");
        screeBlocks = strings(rules, "scree_blocks");
        this.seed = seed;
    }

    /**
     * @param slope degrees, over about 8 m
     * @param facing degrees clockwise from true north, downhill
     * @param waterDistance metres to the nearest water, or a large number
     * @param aboveWater metres above that water
     * @param playa inside a dry lake bed (National Hydrography Dataset waterbody type 361)
     */
    public Ground at(double x, double z, double latitude, double height, double slope, double facing,
                     double waterDistance, double aboveWater, boolean playa) {
        if (playa && rules.has("playa")) {
            // Salt and earth meet in tongues and crumbs, never along a smooth line.
            double east = 9 * noise(x, z, 16, 14) + 5 * noise(x, z, 4, 15), south = 9 * noise(x, z, 16, 16) + 5 * noise(x, z, 4, 17);
            return new Ground(pick(strings(rules, "playa"), x + east, z + south, 200, 11), null, 0, 0, Kind.PLAYA);
        }
        double steep = smooth(slope / 15);
        double north = Math.cos(Math.toRadians(facing)) * steep;
        double[] cover = facingCover(slope, north);
        double rough = noise(x, z, 60, 1) + 0.6 * noise(x, z, 14, 2);

        double treeLine = Double.MAX_VALUE;
        if (rules.has("tree_line")) {
            JsonObject t = rules.getAsJsonObject("tree_line");
            treeLine = interpolate(t.getAsJsonArray("at"), latitude) + shift(t, north)
                    + 0.5 * num(t, "blend") * noise(x, z, 350, 3);
            cover[0] *= 1 - smooth((height - treeLine) / num(t, "blend") + 0.5);
            cover[1] *= 1 - 0.7 * smooth((height - treeLine) / num(t, "blend"));
        }
        boolean alpine = height > treeLine;

        if (rules.has("snow")) {
            JsonObject s = rules.getAsJsonObject("snow");
            double from = num(s, "from") + num(s, "north") * Math.max(0, north) - num(s, "north") * Math.max(0, -north);
            double share = (height - from) / (num(s, "full") - num(s, "from"));
            // Snow lies in hollows, so the patches are broad and their edges follow the ground.
            if (share > 0 && slope < num(s, "max_slope") - 6 * rough && share > unit(x, z, 45, 4)) {
                return new Ground("minecraft:snow_block", rockAt(x, height, z), 0, 0, Kind.SNOW);
            }
        }
        double bare = ramp(rules.getAsJsonArray("rock"), slope + 5 * rough);
        if (bare > unit(x, z, 9, 5)) {
            return new Ground(rockAt(x, height, z), rockAt(x, height - 1, z), 0.05 * cover[0], 0.1 * cover[1], Kind.ROCK);
        }
        if (ramp(rules.getAsJsonArray("scree"), slope + 4 * rough) > unit(x, z, 18, 6)) {
            return new Ground(pick(screeBlocks, x, z, 5, 7), rockAt(x, height - 1, z), 0.25 * cover[0], 0.5 * cover[1], Kind.SCREE);
        }
        if (rules.has("wet")) {
            JsonObject w = rules.getAsJsonObject("wet");
            double reach = num(w, "distance") * (0.7 + 0.6 * unit(x, z, 80, 8));
            if (waterDistance < reach && aboveWater < num(w, "rise")) {
                double trees = w.has("trees") ? num(w, "trees") : 0.5;
                double shrubs = w.has("shrubs") ? num(w, "shrubs") : 1;
                return new Ground(pick(strings(w, "blocks"), x, z, 12, 9), null, trees * cover[0], shrubs * cover[1], Kind.WET);
            }
        }
        if (alpine) {
            JsonObject a = rules.getAsJsonObject("alpine");
            if (unit(x, z, 30, 12) < num(a, "rock_share")) {
                return new Ground(rockAt(x, height, z), rockAt(x, height - 1, z), 0, 0.1 * cover[1], Kind.ROCK);
            }
            return new Ground(pick(strings(a, "blocks"), x, z, 14, 13), null, cover[0], cover[1], Kind.ALPINE);
        }
        if (rules.has("slabs")) {
            JsonObject s = rules.getAsJsonObject("slabs");
            double share = num(s, "share") * smooth((height - num(s, "above")) / 400) * smooth((slope - num(s, "min_slope")) / 18);
            if (unit(x, z, num(s, "size"), 15) < share) {
                return new Ground(rockAt(x, height, z), rockAt(x, height - 1, z), 0.15 * cover[0], 0.3 * cover[1], Kind.ROCK);
            }
        }
        for (String open : new String[] {"meadow", "bald"}) {
            if (!rules.has(open)) {
                continue;
            }
            JsonObject o = rules.getAsJsonObject(open);
            double size = o.has("size") ? num(o, "size") : 300;
            if (height > num(o, "above") && slope < num(o, "max_slope") + 2 * rough && unit(x, z, size, 14) < num(o, "share")) {
                String top = o.has("blocks") ? pick(strings(o, "blocks"), x, z, 25, 16) : null;
                return new Ground(top, null, num(o, "trees") * cover[0], num(o, "shrubs") * cover[1], Kind.OPEN);
            }
        }
        return new Ground(null, null, cover[0], cover[1], Kind.SOIL);
    }

    /** Rock at a point, also for cliff faces and below ground. */
    public String rockAt(double x, double y, double z) {
        if (rocks.get("layout").getAsString().equals("beds")) {
            return bed(rocks, rockBlocks, x, y, z);
        }
        double joint = num(rocks, "joint");
        // Cracks: thin, nearly vertical lines in two directions, broken up along their length.
        double a = noise(x + 0.4 * z, z, joint, 23);
        if (Math.abs(a) < 0.03 && noise(x, y, joint, 24) > 0) {
            return rockBlocks[rockBlocks.length - 1];
        }
        if (rocks.has("stains")) {
            // Keyed on x and z only, so on a wall each stain runs down the face; how many there are changes over the wall.
            JsonObject s = rocks.getAsJsonObject("stains");
            double width = num(s, "width");
            if (unit(x, z, width, 30) < num(s, "share") * (0.4 + 1.2 * unit(x + 0.4 * y, z - 0.4 * y, 18 * width, 31))) {
                return pick(strings(s, "blocks"), x, z, 2.5 * width, 32);
            }
        }
        double size = num(rocks, "size");
        // Two rocks meet in a band where they mix, not along a line.
        double mixed = 1.5 * noise(x + 0.5 * y, z - 0.3 * y, size, 25) + 0.16 * noise(x + y, z - y, size / 14, 26)
                + 0.14 * noise(x + 0.7 * y, z + 0.7 * y, 6, 27);
        double body = 0.5 + 0.5 * Math.max(-0.999, Math.min(0.998, mixed));
        return rockBlocks[(int) (body * rockBlocks.length)];
    }

    /** Tilted, warped layers of the blocks, in seeded order and thickness. */
    private String bed(JsonObject layers, String[] blocks, double x, double y, double z) {
        JsonArray t = layers.getAsJsonArray("thickness");
        double low = t.get(0).getAsDouble();
        double high = t.get(1).getAsDouble();
        double depth = y + x * Math.tan(Math.toRadians(num(layers, "dip"))) + 40 * noise(x, z, 900, 20);
        // Thickness varies from bed to bed: each period holds two beds split at a seeded height.
        double period = low + high;
        long index = (long) Math.floor(depth / period);
        double split = low + (high - low) * hash(index, 0, 21);
        long bed = 2 * index + (depth - index * period > split ? 1 : 0);
        return blocks[(int) (hash(bed, 1, 22) * blocks.length)];
    }

    /**
     * The slope to judge ground by where satellites see plants, in degrees. Soft hills stay covered on slopes that would
     * be bare elsewhere, up to {@code soil_holds}. Hard rock has no such key: maps call many granite walls grass.
     */
    public double plantedSlope(double slope) {
        if (!rules.has("soil_holds")) return slope;
        double holds = num(rules, "soil_holds");
        double gentle = Math.min(slope, rules.getAsJsonArray("scree").get(0).getAsDouble() - 6);
        return gentle + (slope - gentle) * smooth((slope - holds) / 6);
    }

    /** Trees tried per 16 x 16 blocks in a full wood, {@code height} metres up. */
    public double treesPerChunk(double usual, double height) {
        if (!rules.has("trees_per_chunk")) return usual;
        return woodsVary() ? interpolate(rules.getAsJsonArray("trees_per_chunk"), height) : num(rules, "trees_per_chunk");
    }

    /** Whether {@link #treesPerChunk} depends on the height. */
    public boolean woodsVary() { return rules.has("trees_per_chunk") && rules.get("trees_per_chunk").isJsonArray(); }

    public boolean hasPlaya() { return rules.has("playa"); }
    public boolean hasBadlands() { return rules.has("badlands"); }

    /**
     * Soft banded sediment where low hills are cut into close gullies, else null.
     *
     * @param gullied how much steeper the ground is close up than over about 250 m, in degrees
     * @param broad   fall from here to 125 m away, in degrees, on the steeper sides: large on a mountain and its crest, small in badlands
     */
    public String badlands(double x, double y, double z, double gullied, double broad) {
        JsonObject b = rules.getAsJsonObject("badlands");
        double share = ramp(b.getAsJsonArray("gullied"), gullied + 1.5 * noise(x, z, 90, 28)) * (1 - smooth((broad - num(b, "max_slope")) / 5));
        if (b.has("below")) share *= 1 - smooth((y - num(b, "below")) / 100);
        return share > unit(x, z, 25, 29) ? bed(b, strings(b, "blocks"), x, y, z) : null;
    }

    private double[] facingCover(double slope, double north) {
        JsonObject f = rules.getAsJsonObject("facing");
        if (slope < num(f, "min_slope")) {
            return new double[] {1, 1};
        }
        JsonObject side = f.getAsJsonObject(north > 0 ? "north" : "south");
        double strength = Math.min(1, 1.4 * Math.abs(north));
        return new double[] {1 + (num(side, "trees") - 1) * strength, 1 + (num(side, "shrubs") - 1) * strength};
    }

    /**
     * What this region's lakes and rivers look like: "glacial" (pale turquoise from rock flour), "clear" (blue), "muddy" (brown with
     * silt), "black" (dark tea, from peat and fallen leaves), or "" for the usual green of silt and algae.
     */
    public String water() {
        if (rules.has("water")) return rules.get("water").getAsString();
        return flag("glacial_water") ? "glacial" : flag("clear_water") ? "clear" : "";  // the older spelling
    }

    private boolean flag(String name) { return rules.has(name) && rules.get(name).getAsBoolean(); }

    private static double shift(JsonObject o, double north) {
        return north > 0 ? num(o, "north") * north : num(o, "south") * -north;
    }

    private static double interpolate(JsonArray at, double where) {
        double[] before = null;
        for (var e : at) {
            double[] here = {e.getAsJsonArray().get(0).getAsDouble(), e.getAsJsonArray().get(1).getAsDouble()};
            if (where <= here[0]) {
                return before == null ? here[1]
                        : before[1] + (here[1] - before[1]) * (where - before[0]) / (here[0] - before[0]);
            }
            before = here;
        }
        return before[1];
    }

    private static double ramp(JsonArray range, double value) {
        double from = range.get(0).getAsDouble();
        return smooth((value - from) / (range.get(1).getAsDouble() - from));
    }

    private String pick(String[] blocks, double x, double z, double size, int salt) {
        return blocks[Math.min(blocks.length - 1, (int) (unit(x, z, size, salt) * blocks.length))];
    }

    /** Noise spread evenly over 0..1, so that a share of 0.3 covers about 30% of the ground. */
    private double unit(double x, double z, double size, int salt) {
        double n = 0.8 * noise(x, z, size, salt) + 0.2 * noise(x, z, size / 4, salt + 100);
        return 1 / (1 + Math.exp(-6.5 * n));
    }

    /** Value noise, -1..1. */
    private double noise(double x, double z, double size, int salt) {
        double u = x / size;
        double v = z / size;
        long i = (long) Math.floor(u);
        long j = (long) Math.floor(v);
        double fx = smooth(u - i);
        double fz = smooth(v - j);
        double top = hash(i, j, salt) + fx * (hash(i + 1, j, salt) - hash(i, j, salt));
        double bottom = hash(i, j + 1, salt) + fx * (hash(i + 1, j + 1, salt) - hash(i, j + 1, salt));
        return 2 * (top + fz * (bottom - top)) - 1;
    }

    private double hash(long i, long j, int salt) {
        long h = seed + i * 0x9E3779B97F4A7C15L + j * 0xC2B2AE3D27D4EB4FL + salt * 0x165667B19E3779F9L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return ((h ^ (h >>> 31)) >>> 11) * 0x1.0p-53;
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private static double num(JsonObject o, String key) {
        return o.get(key).getAsDouble();
    }

    private String[] strings(JsonObject o, String key) { return lists.get(o.getAsJsonArray(key)); }

    /** The same with its numbers as doubles: as Gson reads them they are text, parsed anew each time one is asked for. */
    private JsonElement readied(JsonElement e) {
        if (e instanceof JsonPrimitive p) return p.isNumber() ? new JsonPrimitive(p.getAsDouble()) : p;
        if (e instanceof JsonObject o) o.entrySet().forEach(entry -> entry.setValue(readied(entry.getValue())));
        if (e instanceof JsonArray a) {
            for (int i = 0; i < a.size(); i++) a.set(i, readied(a.get(i)));
            if (a.asList().stream().allMatch(x -> x instanceof JsonPrimitive p && p.isString())) lists.put(a, a.asList().stream().map(JsonElement::getAsString).toArray(String[]::new));
        }
        return e;
    }
}
