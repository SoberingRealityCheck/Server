package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Country inside an ecoregion whose soil and cliffs have the colour of its bedrock: red around Moab, grey on the Mancos
 * shale, pink at Bryce. data/soils/{ecoregion}.json names provinces, each with anchor points and how far they reach. A place belongs
 * to the anchor it is nearest to for its reach, along a border that the world seed bends; out of every reach the
 * ecoregion's own soil stays. A province changes only what it names, and an ecoregion without a file is left alone.
 */
final class SoilProvinces {
    /**
     * @param shares of the patches in {@code soils}; what they leave is {@code top}
     * @param trees multiplies the lone trees of open ground; woods that satellites see stay
     * @param boulders multiplies the region's loose boulders, which are of one rock
     * @param shrubs multiplies the bushes
     * @param turf multiplies the share of grass a desert keeps
     */
    record Province(String name, BlockState top, BlockState under, BlockState[] soils, double[] shares, BlockState[] wash, BlockState[] scree, BlockState[] strata, double bed, Column column, double trees, double boulders, double shrubs, double turf) {
        /** The soil here, or null for the ecoregion's own. Without noise (the far view) only the main soil. */
        BlockState top(double x, double z, Noise noise) {
            if (top == null || noise == null) return top;
            double u = x + 5 * noise.at(x, z, 6, 32), v = z + 5 * noise.at(x, z, 6, 33);
            for (int i = 0; i < soils.length; i++) if (noise.even(u, v, 11 + 6 * i, 60 + i) < shares[i]) return soils[i];
            return top;
        }
    }

    /**
     * Rock layers at their real heights, from the top down, for canyons whose bands people know by sight.
     *
     * @param datum height of the top layer's top as {latitude, metres}, straight between the points
     * @param west metres it falls per degree going west of {@code from}
     */
    record Column(double[][] datum, double from, double west, double[] thick, BlockState[][] blocks) {
        BlockState at(double lon, double lat, double x, double y, double z, Noise noise) {
            double top = datum[0][1];
            for (int i = 1; i < datum.length && lat > datum[i - 1][0]; i++)
                top = datum[i - 1][1] + (datum[i][1] - datum[i - 1][1]) * Math.min(1, (lat - datum[i - 1][0]) / (datum[i][0] - datum[i - 1][0]));
            double depth = top - west * Math.max(0, from - lon) - y + 9 * noise.at(x, z, 1500, 64) + 2 * noise.at(x, z, 120, 65);
            int layer = 0;
            while (layer < thick.length - 1 && depth > thick[layer]) depth -= thick[layer++];
            // Within a layer, thin beds of its own few blocks, which run on for a hundred metres or so.
            long bed = 1000L * layer + (long) Math.floor(depth / 3 + 0.4 * noise.at(x, z, 40, 66));
            BlockState[] of = blocks[layer];
            return of[(int) (noise.hash(bed, (long) Math.floor(2 * noise.at(x, z, 300, 67)), 68) * of.length)];
        }
    }

    private record Anchor(double lon, double lat, double reach, Province province) {}

    private final Map<Integer, List<Anchor>> anchors = new ConcurrentHashMap<>();

    private static List<Anchor> load(int ecoregion) {
        JsonObject file = read(ecoregion + "");
        if (file == null) return List.of();
        List<Anchor> all = new ArrayList<>();
        for (JsonElement e : file.getAsJsonArray("provinces")) {
            Province province = province(e.getAsJsonObject());
            for (JsonElement at : e.getAsJsonObject().getAsJsonArray("anchors")) {
                double[] p = LayeredRock.numbers(at.getAsJsonArray());
                all.add(new Anchor(p[0], p[1], p[2], province));
            }
        }
        return all;
    }

    private static JsonObject read(String name) {
        try (InputStream in = SoilProvinces.class.getResourceAsStream("/elysium_earth/soils/" + name + ".json")) {
            return in == null ? null : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static Province province(JsonObject o) {
        JsonObject soil = o.has("soil") ? o.getAsJsonObject("soil") : new JsonObject();
        BlockState[] soils = new BlockState[soil.size()];
        double[] shares = new double[soils.length];
        int i = 0;
        for (Map.Entry<String, JsonElement> e : soil.entrySet()) { soils[i] = LayeredRock.block(e.getKey()); shares[i++] = e.getValue().getAsDouble(); }
        return new Province(o.get("name").getAsString(), o.has("top") ? LayeredRock.block(o.get("top").getAsString()) : null,
                o.has("under") ? LayeredRock.block(o.get("under").getAsString()) : null, soils, shares,
                o.has("wash") ? LayeredRock.blocks(o.getAsJsonArray("wash")) : null,
                o.has("scree") ? LayeredRock.blocks(o.getAsJsonArray("scree")) : null,
                o.has("strata") ? LayeredRock.blocks(o.getAsJsonArray("strata")) : null, o.has("bed") ? o.get("bed").getAsDouble() : 4,
                o.has("column") ? column(read(o.get("column").getAsString())) : null, o.has("trees") ? o.get("trees").getAsDouble() : 1,
                o.has("boulders") ? o.get("boulders").getAsDouble() : 1,
                o.has("shrubs") ? o.get("shrubs").getAsDouble() : 1, o.has("turf") ? o.get("turf").getAsDouble() : 1);
    }

    private static Column column(JsonObject o) {
        JsonArray points = o.getAsJsonArray("top"), layers = o.getAsJsonArray("layers");
        double[][] datum = new double[points.size()][];
        for (int i = 0; i < datum.length; i++) datum[i] = LayeredRock.numbers(points.get(i).getAsJsonArray());
        double[] thick = new double[layers.size()];
        BlockState[][] blocks = new BlockState[thick.length][];
        for (int i = 0; i < thick.length; i++) {
            JsonObject layer = layers.get(i).getAsJsonObject();
            thick[i] = layer.get("metres").getAsDouble();
            blocks[i] = LayeredRock.blocks(layer.getAsJsonArray("blocks"));
        }
        double[] west = LayeredRock.numbers(o.getAsJsonArray("falls_west"));
        return new Column(datum, west[0], west[1], thick, blocks);
    }

    /** Places asked about lately, by a hash of the place: rock is asked for layer by layer, over the same columns each time. */
    private static final class Recent {
        static final int SIZE = 4096;
        final int[] ecoregion = new int[SIZE];
        final double[] x = new double[SIZE], z = new double[SIZE];
        final Province[] found = new Province[SIZE];
        Recent() { Arrays.fill(x, Double.NaN); }
    }

    private final ThreadLocal<Recent> recent = ThreadLocal.withInitial(Recent::new);

    /** The province of a place, or null. */
    Province at(int ecoregion, double lon, double lat, double x, double z, Noise noise) {
        List<Anchor> all = anchors.computeIfAbsent(ecoregion, SoilProvinces::load);
        if (all.isEmpty()) return null;
        Recent r = recent.get();
        long hash = ((long) x * 0x9E3779B97F4A7C15L ^ (long) z) * 0xC2B2AE3D27D4EB4FL;
        int slot = (int) (hash >>> 52);
        if (r.x[slot] == x && r.z[slot] == z && r.ecoregion[slot] == ecoregion) return r.found[slot];
        Province found = find(all, lon, lat, x, z, noise);
        r.x[slot] = x; r.z[slot] = z; r.ecoregion[slot] = ecoregion; r.found[slot] = found;
        return found;
    }

    private static Province find(List<Anchor> all, double lon, double lat, double x, double z, Noise noise) {
        // Kilometres: long bends, short ones, and a fringe of patches a few tens of metres wide.
        double u = 5 * noise.at(x, z, 21000, 70), v = 5 * noise.at(x, z, 21000, 73), narrow = 111.3 * Math.cos(Math.toRadians(lat));
        // Most places lie too far inside a province, or outside all, for the short bends to matter.
        double low = 1, high = 1;
        Province sure = null;
        for (Anchor a : all) {
            double far = far(a, lon, lat, narrow, u, v), slack = SHORT / a.reach;
            if (far + slack < high) { high = far + slack; sure = a.province; }
        }
        for (Anchor a : all) if (a.province != sure) low = Math.min(low, far(a, lon, lat, narrow, u, v) - SHORT / a.reach);
        if (high < low || sure == null && low >= 1) return sure;

        u += 0.7 * noise.at(x, z, 2300, 71) + 0.05 * noise.at(x, z, 45, 72);
        v += 0.7 * noise.at(x, z, 2300, 74) + 0.05 * noise.at(x, z, 45, 75);
        double best = 1;
        Province found = null;
        for (Anchor a : all) {
            double far = far(a, lon, lat, narrow, u, v);
            if (far < best) { best = far; found = a.province; }
        }
        return found;
    }

    /** The farthest the short bends and the fringe can move a border, in km. */
    private static final double SHORT = 0.75 * Math.sqrt(2) + 1e-9;

    /** How far away an anchor is, as a share of its reach. */
    private static double far(Anchor a, double lon, double lat, double narrow, double u, double v) {
        double e = (lon - a.lon) * narrow + u, n = (lat - a.lat) * 111.1 + v;
        return Math.sqrt(e * e + n * n) / a.reach;
    }
}
