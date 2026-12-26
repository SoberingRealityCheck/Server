package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bare lava flows on a high shield volcano. Above a height the ground is one flow or another: tongues of a few dark
 * blocks each, seeded, with their widths from a range. Below it the rule fades out in patches. An area is a file in
 * data/areas with a box, the two heights and the flows.
 */
final class BareLava implements AreaRule {
    private final double west, south, east, north, from, full, narrow, wide;
    private final BlockState[][] flows;
    private final int[] picks;
    private volatile Noise noise;
    private volatile long seeded;

    static BareLava load(String name) {
        try (Reader in = new InputStreamReader(BareLava.class.getResourceAsStream("/elysium_earth/areas/" + name + ".json"), StandardCharsets.UTF_8)) {
            return new BareLava(JsonParser.parseReader(in).getAsJsonObject());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private BareLava(JsonObject o) {
        double[] box = LayeredRock.numbers(o.getAsJsonArray("box")), width = LayeredRock.numbers(o.getAsJsonArray("flow_width"));
        west = box[0]; south = box[1]; east = box[2]; north = box[3];
        from = o.get("from").getAsDouble(); full = o.get("full").getAsDouble();
        narrow = width[0]; wide = width[1];
        JsonArray list = o.getAsJsonArray("flows"), shares = o.getAsJsonArray("shares");
        flows = new BlockState[list.size()][];
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < flows.length; i++) {
            flows[i] = LayeredRock.blocks(list.get(i).getAsJsonArray());
            for (int n = shares.get(i).getAsInt(); n > 0; n--) all.add(i);
        }
        picks = all.stream().mapToInt(Integer::intValue).toArray();
    }

    @Override public boolean covers(double lon, double lat, int ecoregion) {
        return lat > south && lat < north && lon > west && lon < east;
    }

    private Noise noise(long seed) {
        Noise n = noise;
        if (n == null || seeded != seed) { n = new Noise(seed); noise = n; seeded = seed; }
        return n;
    }

    /** Which flow lies at a place: strips of the widest width, each cut into flows of its own width, pushed about so that
     *  their edges wander like flow fronts. The width must not drift inside a strip: these coordinates are millions of
     *  blocks, and dividing them by a drifting width gives a new flow at every block. */
    private BlockState[] flow(double x, double z, Noise n) {
        double u = x + wide * n.at(x, z, 2.5 * wide, 501), v = z + wide * n.at(x, z, 2.5 * wide, 502);
        long i = (long) Math.floor(u / wide);
        double width = narrow + (wide - narrow) * n.hash(i, 0, 503);
        long j = (long) Math.floor((v + 0.3 * wide * n.at(x, z, width, 504)) / width);
        return flows[picks[(int) (n.hash(i, j, 505) * picks.length)]];
    }

    @Override public Cover at(Site s) {
        Noise n = noise(s.seed());
        double x = s.x(), z = s.z(), share = Math.clamp((s.height() - from) / (full - from), 0, 1);
        if (share <= 0 || n.even(x, z, 90, 506) >= share) return null;
        BlockState[] blocks = flow(x, z, n);
        double mixed = s.voxel() <= 4 ? n.even(x, z, 7, 507) : 0.5;
        BlockState top = blocks[(int) Math.min(blocks.length - 1, mixed * blocks.length)];
        return new Cover(top, blocks[0], 0);
    }
}
