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
 * A canyon cut through a pile of lava flows: dark cliffs in thick beds, each with a broken top, some with a bed of gravel
 * over it, and slopes of fallen blocks below. An area is a file in data/areas that gives the river's path and the height of
 * the rim along it. What stands above the rim, and the plain away from the river, stays with the ecoregion.
 * The flows' thickness, order and patches come from the world seed.
 */
public final class LavaFlows implements AreaRule {
    private final double[][] path;
    private final double west, east, near, far, thin, thick, rubbleShare, gravelShare, stainShare, cliffFrom, cliffFull, talusFrom, stones, rimWithin, rimShare;
    private final BlockState[] blocks, rubble, gravel, stains, talus, soil;
    private volatile Noise noise;
    private volatile long seeded;

    /** The rule of data/areas/{name}.json. */
    public static LavaFlows load(String name) {
        try (Reader in = new InputStreamReader(LavaFlows.class.getResourceAsStream("/elysium_earth/areas/" + name + ".json"), StandardCharsets.UTF_8)) {
            return new LavaFlows(JsonParser.parseReader(in).getAsJsonObject());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    LavaFlows(JsonObject o) {
        JsonArray points = o.getAsJsonArray("path");
        path = new double[points.size()][];
        double low = 180, high = -180;
        for (int i = 0; i < path.length; i++) {
            path[i] = LayeredRock.numbers(points.get(i).getAsJsonArray());
            low = Math.min(low, path[i][1]); high = Math.max(high, path[i][1]);
        }
        double[] reach = LayeredRock.numbers(o.getAsJsonArray("reach")), flow = LayeredRock.numbers(o.getAsJsonArray("flow")), cliff = LayeredRock.numbers(o.getAsJsonArray("cliff"));
        near = reach[0]; far = reach[1];
        west = low - far / 85_000; east = high + far / 85_000;
        thin = flow[0]; thick = flow[1];
        List<BlockState> all = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("blocks").entrySet())
            for (int n = e.getValue().getAsInt(); n > 0; n--) all.add(LayeredRock.block(e.getKey()));
        blocks = all.toArray(BlockState[]::new);
        JsonObject r = o.getAsJsonObject("rubble"), g = o.getAsJsonObject("gravel"), s = o.getAsJsonObject("stain"), t = o.getAsJsonObject("talus"), top = o.getAsJsonObject("rim");
        rubbleShare = r.get("share").getAsDouble(); rubble = LayeredRock.blocks(r.getAsJsonArray("blocks"));
        gravelShare = g.get("share").getAsDouble(); gravel = LayeredRock.blocks(g.getAsJsonArray("blocks"));
        stainShare = s.get("share").getAsDouble(); stains = LayeredRock.blocks(s.getAsJsonArray("blocks"));
        cliffFrom = cliff[0]; cliffFull = cliff[1];
        talusFrom = t.get("from").getAsDouble(); stones = t.get("stones").getAsDouble();
        talus = LayeredRock.blocks(t.getAsJsonArray("blocks")); soil = LayeredRock.blocks(t.getAsJsonArray("soil"));
        rimWithin = top.get("within").getAsDouble(); rimShare = top.get("share").getAsDouble();
    }

    @Override public boolean covers(double lon, double lat, int ecoregion) {
        return lat > path[0][0] && lat < path[path.length - 1][0] && lon > west && lon < east;
    }

    private Noise noise(long seed) {
        Noise n = noise;
        if (n == null || seeded != seed) { n = new Noise(seed); noise = n; seeded = seed; }
        return n;
    }

    /** Height of the rim beside a place, or NaN out of the river's reach, which ends in patches and not in a line. */
    private double rim(double lon, double lat, double x, double z, Noise n) {
        int i = 1;
        while (i < path.length - 1 && lat > path[i][0]) i++;
        double[] a = path[i - 1], b = path[i];
        double t = Math.clamp((lat - a[0]) / (b[0] - a[0]), 0, 1);
        double away = Math.abs(lon - (a[1] + (b[1] - a[1]) * t)) * 111_000 * Math.cos(Math.toRadians(lat));
        double ends = Math.min(lat - path[0][0], path[path.length - 1][0] - lat) * 111_000;
        double inside = Math.min(Math.clamp((far - away) / (far - near), 0, 1), Math.clamp(ends / 1500, 0, 1));
        if (n.even(x, z, 160, 405) > inside * 1.05) return Double.NaN;
        return a[2] + (b[2] - a[2]) * t;
    }

    private double edge(long k, Noise n) { return 0.9 * (thick - thin) / (thick + thin) * (n.hash(k, 0, 410) - 0.5); }

    /** The block of a flow: solid rock, broken stone at its top, and over some flows the gravel a river left. */
    private BlockState flow(double x, double y, double z, Noise n, int voxel) {
        double mean = (thin + thick) / 2;
        // Lava filled valleys, so flows rise and sink a little over some hundred metres.
        double level = (y + 9 * n.at(x, z, 900, 401) + 2.5 * n.at(x, z, 110, 402)) / mean;
        long k = (long) Math.floor(level);
        double high = k + 1 + edge(k + 1, n);
        if (level < k + edge(k, n)) { high = k + edge(k, n); k--; } else if (level >= high) { k++; high = k + 1 + edge(k + 1, n); }
        double down = (high - level) * mean;
        if (n.hash(k, 0, 411) < gravelShare) {
            if (down < 1 + 2.5 * n.hash(k, 1, 412)) return gravel[(int) (n.hash((long) x, (long) z + 31 * (long) y, 413) * gravel.length)];
        } else if (down < 1.6 && n.even(x, z, 12, 414) < rubbleShare) return rubble[(int) (n.hash((long) x + 17 * (long) y, (long) z, 415) * rubble.length)];
        // Columns weather in upright streaks.
        if (voxel <= 4 && 0.75 * n.even(x + 37 * k, z, 4, 416) + 0.25 * n.hash((long) (x + 7919 * y), (long) z, 417) < stainShare) return stains[(int) (n.hash(k, 2, 418) * stains.length)];
        double pick = 0.55 * n.hash(k, (long) Math.floor(n.at(x, z, 500, 419) * 1.5), 420) + 0.45 * n.even(x, z, 26, 421 + (int) Math.floorMod(k, 8L));
        return blocks[(int) Math.min(blocks.length - 1, pick * blocks.length)];
    }

    @Override public Cover at(Site s) {
        Noise n = noise(s.seed());
        double x = s.x(), z = s.z(), rim = rim(s.lon(), s.lat(), x, z, n);
        double edge = rim + 14 * n.at(x, z, 240, 406);
        if (!(s.height() < edge + rimWithin)) return null;
        double rough = s.voxel() <= 4 ? n.even(x, z, 14, 407) : 0.5;
        if (s.slope() > cliffFrom + (cliffFull - cliffFrom) * rough) {
            BlockState rock = flow(x, s.height(), z, n, s.voxel());
            return new Cover(rock, rock, 0);
        }
        if (s.slope() > talusFrom) {
            // Fallen blocks, in chutes that grow thicker as the slope steepens, with soil and brush between.
            double share = stones * Math.clamp((s.slope() - talusFrom) / 16, 0.15, 1);
            double at = s.voxel() <= 4 ? 0.65 * n.even(x, z, 13, 408) + 0.35 * n.hash(s.x(), s.z(), 409) : n.even(x, z, 40, 408);
            if (at < share) return new Cover(talus[(int) (n.hash(s.x(), s.z(), 422) * (s.voxel() <= 4 ? talus.length : 1))], blocks[0], 0.1);
            return new Cover(soil[(int) (n.even(x, z, 7, 423) * 0.999 * soil.length)], blocks[0], 0.5);
        }
        // Along the rim the topmost flow shows through the soil.
        if (Math.abs(s.height() - edge) < rimWithin && s.slope() > 4 && n.even(x, z, 19, 424) < rimShare) {
            BlockState rock = flow(x, s.height(), z, n, s.voxel());
            return new Cover(rock, rock, 0);
        }
        return null;
    }

    @Override public BlockState rock(double lon, double lat, int x, int y, int z, long seed) {
        Noise n = noise(seed);
        return y < rim(lon, lat, x, z, n) + 14 * n.at(x, z, 240, 406) + rimWithin ? flow(x, y, z, n, 1) : null;
    }
}
