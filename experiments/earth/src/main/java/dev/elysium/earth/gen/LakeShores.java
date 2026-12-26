package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The shores of very large lakes, from data/areas/great_lakes_shores.json: cobble, rock shelves, sand and dunes. The
 * elevation gives the cliffs and dune ridges; this only says what they are made of. Everything is drawn from the seed, in
 * stretches along the shore.
 */
public final class LakeShores implements AreaRule {
    private record Lake(double level, double[] box, String[] kinds, double[] shares) {}

    private final Lake[] lakes;
    private final double[][] dunes, sandstone;
    private final double[] stretch, beach, shelf, dune;
    private final BlockState sand = LayeredRock.block("sand"), gravel = LayeredRock.block("gravel"), cobble = LayeredRock.block("cobblestone"),
            mossy = LayeredRock.block("mossy_cobblestone"), stone = LayeredRock.block("stone"), andesite = LayeredRock.block("andesite"),
            granite = LayeredRock.block("granite"), sandstoneRock = LayeredRock.block("sandstone"), smooth = LayeredRock.block("smooth_sandstone"),
            coarse = LayeredRock.block("coarse_dirt");

    public static LakeShores load(String name) {
        try (Reader in = new InputStreamReader(LakeShores.class.getResourceAsStream("/elysium_earth/areas/" + name + ".json"), StandardCharsets.UTF_8)) {
            return new LakeShores(JsonParser.parseReader(in).getAsJsonObject());
        } catch (IOException broken) {
            throw new java.io.UncheckedIOException(broken);
        }
    }

    LakeShores(JsonObject o) {
        List<Lake> all = new ArrayList<>();
        for (var e : o.getAsJsonArray("lakes")) {
            JsonObject l = e.getAsJsonObject(), kinds = l.getAsJsonObject("kinds");
            String[] names = kinds.keySet().toArray(String[]::new);
            double[] shares = new double[names.length];
            double sum = 0;
            for (String k : names) sum += kinds.get(k).getAsDouble();
            for (int i = 0; i < names.length; i++) shares[i] = kinds.get(names[i]).getAsDouble() / sum + (i > 0 ? shares[i - 1] : 0);
            all.add(new Lake(l.get("level").getAsDouble(), LayeredRock.numbers(l.getAsJsonArray("box")), names, shares));
        }
        lakes = all.toArray(Lake[]::new);
        dunes = boxes(o.getAsJsonArray("dunes"));
        sandstone = boxes(o.getAsJsonArray("sandstone"));
        stretch = LayeredRock.numbers(o.getAsJsonArray("stretch"));
        beach = LayeredRock.numbers(o.getAsJsonArray("beach"));
        shelf = LayeredRock.numbers(o.getAsJsonArray("shelf"));
        dune = LayeredRock.numbers(o.getAsJsonArray("dune"));
    }

    private static double[][] boxes(JsonArray a) {
        double[][] out = new double[a.size()][];
        for (int i = 0; i < out.length; i++) out[i] = LayeredRock.numbers(a.get(i).getAsJsonArray());
        return out;
    }

    private static boolean in(double[] box, double lon, double lat) { return lat >= box[0] && lon >= box[1] && lat <= box[2] && lon <= box[3]; }

    private static boolean in(double[][] boxes, double lon, double lat) {
        for (double[] box : boxes) if (in(box, lon, lat)) return true;
        return false;
    }

    @Override public boolean covers(double lon, double lat, int ecoregion) {
        for (Lake lake : lakes) if (in(lake.box, lon, lat)) return true;
        return false;
    }

    @Override public Cover at(Site s) {
        // Cheap tests first: dunes reach furthest from the water.
        if (s.waterDistance() > dune[1] || s.aboveWater() > 130 || s.waterDistance() <= 0) return null;
        double level = s.height() - s.aboveWater();
        Lake lake = null;
        for (Lake l : lakes) if (in(l.box, s.lon(), s.lat()) && Math.abs(level - l.level) < 2.5) { lake = l; break; }
        if (lake == null) return null;
        Noise noise = new Noise(s.seed() ^ 0x53484F52L);
        int x = s.x(), z = s.z();
        // Fine grain only up close, where it does not flicker.
        double grain = s.voxel() > 2 ? 0.5 : noise.hash(x, z, 1);
        double patch = noise.even(x, z, 14, 2);
        if (in(dunes, s.lon(), s.lat())) return dune(s, noise, grain, patch);
        String kind = lake.kinds[lake.kinds.length - 1];
        double pick = noise.even(x, z, stretch[0] + (stretch[1] - stretch[0]) * noise.hash(0, 0, 3), 4);
        for (int i = 0; i < lake.kinds.length; i++) if (pick <= lake.shares[i]) { kind = lake.kinds[i]; break; }
        boolean banded = in(sandstone, s.lon(), s.lat());
        if (banded) kind = s.slope() > 30 || patch < 0.55 ? "ledge" : "sand";
        double wide = noise.even(x, z, 60, 5);
        if (s.slope() > 38 && s.waterDistance() < 40) {   // a cliff at the water is bare rock
            BlockState rock = banded ? (grain < 0.7 ? sandstoneRock : smooth) : grain < 0.6 ? stone : andesite;
            return new Cover(rock, rock, 0);
        }
        return switch (kind) {
            case "sand" -> s.waterDistance() < beach[0] + (beach[1] - beach[0]) * wide && s.aboveWater() < 3
                    ? new Cover(s.waterDistance() < 1.5 && grain < 0.4 ? gravel : sand, sand, 0) : null;
            case "cobble" -> s.waterDistance() < beach[0] + (beach[1] - beach[0]) * wide * 0.8 && s.aboveWater() < 3.5
                    ? new Cover(patch < 0.3 ? gravel : grain < 0.4 ? cobble : grain < 0.6 ? andesite : grain < 0.72 ? granite : grain < 0.82 ? stone : gravel, gravel, 0) : null;
            default -> s.waterDistance() < shelf[0] + (shelf[1] - shelf[0]) * wide && s.aboveWater() < 4
                    ? new Cover(banded ? (grain < 0.65 ? sandstoneRock : smooth) : patch < 0.25 ? mossy : grain < 0.6 ? stone : grain < 0.85 ? andesite : cobble, banded ? sandstoneRock : stone, 0) : null;
        };
    }

    /** A wide beach, then sand that the grass takes back with distance from the water; steep faces stay bare. */
    private Cover dune(Site s, Noise noise, double grain, double patch) {
        double reach = dune[0] + (dune[1] - dune[0]) * noise.even(s.x(), s.z(), 700, 6);
        double front = beach[1] + 1.5 * beach[1] * noise.even(s.x(), s.z(), 90, 7);
        if (s.waterDistance() < front && s.aboveWater() < 6) return new Cover(sand, sand, 0);
        if (s.waterDistance() > reach) return null;
        double bare = 0.9 * (1 - s.waterDistance() / reach) + Math.max(0, (s.slope() - 14) / 25);
        if (noise.even(s.x(), s.z(), 45, 8) < bare) return new Cover(sand, sand, 0);
        if (patch < 0.25 * (1 - s.waterDistance() / reach)) return new Cover(grain < 0.6 ? coarse : sand, sand, 0.1);
        return null;
    }
}
