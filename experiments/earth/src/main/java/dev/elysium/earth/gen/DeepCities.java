package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.elysium.earth.WorldFrame;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/**
 * The deep dark lies under the great cities and nowhere else, with one ancient city in each. The metro areas come from
 * data/metros.json (bake/bake_metros.py); where under the city it lies and how far it spreads are the seed's.
 */
public final class DeepCities {
    /** Always deep dark this near the middle: the ancient city starts within one cell of its placement grid, 24 chunks. */
    private static final int HEART = 700;
    /** How far the middle strays from the city's own, and how far beyond the heart the last pockets lie, in blocks. */
    private static final int STRAY = 900, LEAST = 300, MOST = 1300;
    /** Noise levels: all of it, none of it, and what is left at the edge. */
    private static final double ALL = -2, NONE = 2, EDGE = 0.6;

    /** One metro area's deep dark: its middle and how far it reaches. */
    public record Deep(String name, int x, int z, int reach) {}

    private final List<Deep> all = new ArrayList<>();

    DeepCities(Noise noise, double from) {
        JsonArray metros;
        try (var in = new InputStreamReader(DeepCities.class.getResourceAsStream("/elysium_earth/metros.json"), StandardCharsets.UTF_8)) {
            metros = JsonParser.parseReader(in).getAsJsonArray();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
        for (JsonElement e : metros) {
            JsonArray m = e.getAsJsonArray();
            if (m.get(3).getAsDouble() < from) break;
            double[] at = WorldFrame.toBlock(m.get(1).getAsDouble(), m.get(2).getAsDouble());
            long i = (long) Math.floor(at[0]), j = (long) Math.floor(at[1]);
            double turn = 2 * Math.PI * noise.hash(i, j, 171), off = STRAY * Math.sqrt(noise.hash(i, j, 172));
            all.add(new Deep(m.get(0).getAsString(), (int) (i + off * Math.cos(turn)), (int) (j + off * Math.sin(turn)),
                    HEART + LEAST + (int) ((MOST - LEAST) * noise.hash(i, j, 173))));
        }
    }

    public List<Deep> all() { return all; }

    /** The level the deep dark's noise must pass at a column. */
    double level(int x, int z) {
        for (Deep d : all) {
            double dx = x - d.x, dz = z - d.z;
            if (Math.abs(dx) > d.reach || Math.abs(dz) > d.reach) continue;
            double far = Math.sqrt(dx * dx + dz * dz);
            if (far <= HEART) return ALL;
            if (far < d.reach) return -EDGE + 2 * EDGE * (far - HEART) / (d.reach - HEART);
        }
        return NONE;
    }

    /** Whether an ancient city may start in a chunk its grid chose: the one chunk of the cell under a city's middle. */
    boolean here(StructurePlacement placement, int chunkX, int chunkZ) {
        if (!(placement instanceof RandomSpreadStructurePlacement grid)) return level(chunkX << 4, chunkZ << 4) == ALL;
        int s = grid.spacing();
        for (Deep d : all)
            if (Math.floorDiv(d.x >> 4, s) == Math.floorDiv(chunkX, s) && Math.floorDiv(d.z >> 4, s) == Math.floorDiv(chunkZ, s)) return true;
        return false;
    }
}
