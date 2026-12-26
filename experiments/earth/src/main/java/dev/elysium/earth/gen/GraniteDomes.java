package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bare granite domes, such as Enchanted Rock: whole hills of one rock, stripped of soil, with dark stains and a few
 * pockets of soil on the gentler ground. The real elevation gives the shape. An area is a file in data/areas that lists
 * the domes; their outlines, stains and pockets come from the world seed.
 */
public final class GraniteDomes implements AreaRule {
    private final double[][] domes;
    private final BlockState[] blocks, stains, pockets;
    private final double stainShare, pocketShare;
    private volatile Noise noise;
    private volatile long seeded;

    /** The rule of data/areas/{name}.json. */
    public static GraniteDomes load(String name) {
        try (Reader in = new InputStreamReader(GraniteDomes.class.getResourceAsStream("/elysium_earth/areas/" + name + ".json"), StandardCharsets.UTF_8)) {
            return new GraniteDomes(JsonParser.parseReader(in).getAsJsonObject());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    GraniteDomes(JsonObject o) {
        JsonArray list = o.getAsJsonArray("domes");
        domes = new double[list.size()][];
        for (int i = 0; i < domes.length; i++) domes[i] = LayeredRock.numbers(list.get(i).getAsJsonArray());
        List<BlockState> all = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("blocks").entrySet())
            for (int n = e.getValue().getAsInt(); n > 0; n--) all.add(LayeredRock.block(e.getKey()));
        blocks = all.toArray(BlockState[]::new);
        JsonObject s = o.getAsJsonObject("stain"), p = o.getAsJsonObject("pocket");
        stainShare = s.get("share").getAsDouble(); stains = LayeredRock.blocks(s.getAsJsonArray("blocks"));
        pocketShare = p.get("share").getAsDouble(); pockets = LayeredRock.blocks(p.getAsJsonArray("blocks"));
    }

    /** Metres from a dome's centre, or a negative number if the place is near none. */
    private int near(double lon, double lat) {
        for (int i = 0; i < domes.length; i++) {
            double north = (lat - domes[i][0]) * 111_000, east = (lon - domes[i][1]) * 111_000 * Math.cos(Math.toRadians(lat));
            double reach = domes[i][2] * 1.3;
            if (north * north + east * east < reach * reach) return i;
        }
        return -1;
    }

    @Override public boolean covers(double lon, double lat, int ecoregion) {
        return near(lon, lat) >= 0;
    }

    private Noise noise(long seed) {
        Noise n = noise;
        if (n == null || seeded != seed) { n = new Noise(seed); noise = n; seeded = seed; }
        return n;
    }

    /** Whether a height at a place is on a dome's bare rock. The edge is ragged, in the plan and in height. */
    private boolean bare(double lon, double lat, double x, double z, double height, Noise n) {
        for (double[] d : domes) {
            double north = (lat - d[0]) * 111_000, east = (lon - d[1]) * 111_000 * Math.cos(Math.toRadians(lat));
            double radius = d[2] * (0.8 + 0.4 * n.even(x, z, 90, 520));
            if (north * north + east * east < radius * radius && height > d[3] + 14 * (n.even(x, z, 40, 521) - 0.5)) return true;
        }
        return false;
    }

    private BlockState stone(int x, int y, int z, Noise n) {
        // Stains run down the rock: narrow across, long in height.
        if (n.even(x + 0.3 * y, z, 7, 522) < stainShare) return stains[(int) (n.hash(x, z, 523) * stains.length)];
        return blocks[(int) (n.hash(x * 31L + y, z, 524) * blocks.length)];
    }

    @Override public Cover at(Site site) {
        Noise n = noise(site.seed());
        if (!bare(site.lon(), site.lat(), site.x(), site.z(), site.height(), n)) return null;
        int x = site.x(), z = site.z(), y = (int) Math.floor(site.height());
        BlockState under = stone(x, y - 1, z, n);
        if (site.slope() < 0.35 && n.even(x, z, 11, 525) < pocketShare) {
            BlockState soil = pockets[(int) (n.hash(x, z, 526) * pockets.length)];
            return new Cover(soil, under, 0);
        }
        return new Cover(stone(x, y, z, n), under, 0);
    }

    @Override public BlockState rock(double lon, double lat, int x, int y, int z, long seed) {
        Noise n = noise(seed);
        return bare(lon, lat, x, z, y + 3, n) ? stone(x, y, z, n) : null;
    }
}
