package dev.elysium.earth.gen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.earth.gen.Regions.Pick;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Which sea lies where, from data/seas.json: green off temperate coasts, turquoise over reefs, deep blue far out. The
 * shader takes the water's colour from the biome, and fish, kelp and coral follow the biome too.
 */
final class Seas {
    private static final double DEGREE = 111_000;     // metres of latitude

    private final double[] lat, lon;
    private final Pick[] kind;
    private final Noise noise;

    Seas(Registry<Biome> biomes, Noise noise) {
        this.noise = noise;
        List<double[]> places = new ArrayList<>();
        List<Pick> kinds = new ArrayList<>();
        for (var e : JsonParser.parseString(Regions.text("seas.json")).getAsJsonObject().entrySet()) {
            if (e.getKey().startsWith("_")) continue;
            JsonObject sea = e.getValue().getAsJsonObject();
            Pick pick = Pick.of(biomes.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(sea.get("biome").getAsString()))));
            for (JsonElement p : sea.getAsJsonArray("points")) {
                places.add(new double[] {p.getAsJsonArray().get(0).getAsDouble(), p.getAsJsonArray().get(1).getAsDouble()});
                kinds.add(pick);
            }
        }
        lat = places.stream().mapToDouble(p -> p[0]).toArray();
        lon = places.stream().mapToDouble(p -> p[1]).toArray();
        kind = kinds.toArray(Pick[]::new);
    }

    /** The sea at a column. The place wanders by up to some ten kilometres, so that borders are ragged at every scale. */
    Pick at(int x, int z, double longitude, double latitude) {
        double shrink = Math.max(0.1, Math.cos(Math.toRadians(latitude)));
        double a = latitude + wander(x, z, 71) / DEGREE, o = longitude + wander(x, z, 81) / (DEGREE * shrink);
        int best = 0;
        double least = Double.MAX_VALUE;
        for (int n = 0; n < kind.length; n++) {
            double north = lat[n] - a, east = (lon[n] - o) * shrink, d = north * north + east * east;
            if (d < least) { least = d; best = n; }
        }
        return kind[best];
    }

    private double wander(int x, int z, int salt) {
        return 9000 * noise.at(x, z, 31_000, salt) + 2200 * noise.at(x, z, 5300, salt + 1) + 350 * noise.at(x, z, 640, salt + 2) + 40 * noise.at(x, z, 45, salt + 3);
    }
}
