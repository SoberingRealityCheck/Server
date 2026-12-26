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
 * Canyon country made of layered rock: cliffs in beds, bare slickrock on the slopes, and soil the colour of the rock
 * it lies on. An area is a file in data/areas. It names two rock groups, "red" below a contact and "buff" above it, and
 * "gravel" west of a river. The contact's height changes along longitude, which is how folded beds are drawn.
 * Bed thickness, order and patches come from the world seed.
 */
public final class LayeredRock implements AreaRule {
    /** Rock of one kind and the ground it weathers to. */
    private record Group(double thin, double thick, BlockState[] blocks, double seamShare, BlockState[] seams, double stainShare, BlockState[] stains,
                         double slickFrom, double slickShare, BlockState[] soils, double[] shares, BlockState[] talus, BlockState under, int salt) {}

    private final double west, south, east, north, sway, cliffFrom, cliffFull;
    private final double[][] contact, river;
    private final Group red, buff, gravel;
    private volatile Noise noise;
    private volatile long seeded;

    /** The rule of data/areas/{name}.json. */
    public static LayeredRock load(String name) {
        try (Reader in = new InputStreamReader(LayeredRock.class.getResourceAsStream("/elysium_earth/areas/" + name + ".json"), StandardCharsets.UTF_8)) {
            return new LayeredRock(JsonParser.parseReader(in).getAsJsonObject());
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    LayeredRock(JsonObject o) {
        double[] box = numbers(o.getAsJsonArray("box"));
        west = box[0]; south = box[1]; east = box[2]; north = box[3];
        sway = o.get("sway").getAsDouble();
        double[] cliff = numbers(o.getAsJsonArray("cliff"));
        cliffFrom = cliff[0]; cliffFull = cliff[1];
        contact = points(o.getAsJsonArray("contact"));
        river = points(o.getAsJsonArray("gravel_west_of"));
        JsonObject groups = o.getAsJsonObject("groups");
        red = group(groups.getAsJsonObject("red"), 300);
        buff = group(groups.getAsJsonObject("buff"), 340);
        gravel = group(groups.getAsJsonObject("gravel"), 380);
    }

    private static Group group(JsonObject o, int salt) {
        List<BlockState> blocks = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("blocks").entrySet())
            for (int n = e.getValue().getAsInt(); n > 0; n--) blocks.add(block(e.getKey()));
        JsonObject seam = o.getAsJsonObject("seam"), slick = o.getAsJsonObject("slickrock"), soil = o.getAsJsonObject("soil"), stain = o.getAsJsonObject("stain");
        double[] bed = numbers(o.getAsJsonArray("bed")), shares = new double[soil.size()];
        BlockState[] soils = new BlockState[soil.size()];
        int i = 0;
        for (Map.Entry<String, JsonElement> e : soil.entrySet()) { soils[i] = block(e.getKey()); shares[i++] = e.getValue().getAsDouble(); }
        return new Group(bed[0], bed[1], blocks.toArray(BlockState[]::new), seam.get("share").getAsDouble(), blocks(seam.getAsJsonArray("blocks")),
                stain.get("share").getAsDouble(), blocks(stain.getAsJsonArray("blocks")),
                slick.get("from").getAsDouble(), slick.get("share").getAsDouble(), soils, shares, blocks(o.getAsJsonArray("talus")), block(o.get("under").getAsString()), salt);
    }

    private static BlockState block(String name) { return Regions.block(name.indexOf(':') < 0 ? "minecraft:" + name : name); }
    private static BlockState[] blocks(JsonArray names) {
        BlockState[] out = new BlockState[names.size()];
        for (int i = 0; i < out.length; i++) out[i] = block(names.get(i).getAsString());
        return out;
    }
    private static double[] numbers(JsonArray a) {
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsDouble();
        return out;
    }
    private static double[][] points(JsonArray a) {
        double[][] out = new double[a.size()][];
        for (int i = 0; i < out.length; i++) out[i] = numbers(a.get(i).getAsJsonArray());
        return out;
    }

    @Override public boolean covers(double lon, double lat, int ecoregion) { return lon > west && lon < east && lat > south && lat < north; }

    private Noise noise(long seed) {
        Noise n = noise;
        if (n == null || seeded != seed) { n = new Noise(seed); noise = n; seeded = seed; }
        return n;
    }

    /** Falls from 1 to 0 over the last 600 m inside the box, so that the area has no edge. */
    private double inside(double lon, double lat) {
        double metres = Math.min(Math.min(lon - west, east - lon) * 90_000, Math.min(lat - south, north - lat) * 111_000);
        return Math.clamp(metres / 600, 0, 1);
    }

    /** Height of the red-to-buff contact. */
    private double contact(double lon, double x, double z, Noise n) {
        double at = contact[0][1];
        for (int i = 1; i < contact.length; i++) {
            if (lon <= contact[i - 1][0]) break;
            double t = Math.min(1, (lon - contact[i - 1][0]) / (contact[i][0] - contact[i - 1][0]));
            at = contact[i - 1][1] + (contact[i][1] - contact[i - 1][1]) * t;
        }
        return at + sway * n.at(x, z, 420, 301);
    }

    private Group group(double lon, double lat, double y, double contact, double x, double z, Noise n) {
        double bank = river[0][0];
        for (int i = 1; i < river.length; i++) {
            if (lat > river[i - 1][1]) break;
            double t = Math.min(1, (river[i - 1][1] - lat) / (river[i - 1][1] - river[i][1]));
            bank = river[i - 1][0] + (river[i][0] - river[i - 1][0]) * t;
        }
        if (lon + 0.0004 * n.at(x, z, 90, 302) < bank) return gravel;
        return y < contact ? red : buff;
    }

    /** Beds keep their distance from the contact, so they fold with it. */
    private BlockState bed(Group g, double y, double contact, double x, double z, Noise n, int voxel) {
        double mean = (g.thin + g.thick) / 2, spread = (g.thick - g.thin) / (g.thick + g.thin);
        double level = (y - contact + 1.6 * n.at(x, z, 70, 303) + 0.7 * n.at(x, z, 13, 304)) / mean;
        long k = (long) Math.floor(level);
        // Each boundary is moved by its own share of a bed, which makes thick beds and thin ones.
        double low = k + edge(g, k, spread, n), high = k + 1 + edge(g, k + 1, spread, n);
        if (level < low) { k--; high = low; } else if (level >= high) { k++; high = k + 1 + edge(g, k + 1, spread, n); }
        if (voxel <= 4 && (high - level) * mean < 1 && n.hash(k, 0, g.salt + 1) < g.seamShare)
            return g.seams[(int) (n.hash(k, 0, g.salt + 2) * g.seams.length)];
        // Weathering: streaks a few blocks long and a block or two high, with loose grains at their edges.
        if (voxel <= 4 && 0.7 * n.even(x + 0.6 * z + 31 * k, 3.5 * y - 0.3 * z, 6, g.salt + 6)
                + 0.3 * n.hash((long) (x + 7919 * y), (long) z, g.salt + 8) < g.stainShare)
            return g.stains[(int) (n.hash(k, 2, g.salt + 7) * g.stains.length)];
        // A bed is a stack of layers about two blocks thick, each with its own draw. One colour for a whole bed left the look
        // of a cliff, which shows two or three beds, to luck: red in one world, tan in the next. A layer keeps its colour for
        // some hundred metres, then may change a little.
        long layer = 64 * k + (long) Math.floor((high - level) * mean / 2 + 0.35 * n.at(x, z, 28, g.salt + 11));
        long stretch = (long) Math.floor(n.at(x, z, 500, g.salt + 3) * 1.5 + n.hash(layer, 1, g.salt + 4));
        return g.blocks[(int) (n.hash(layer, stretch, g.salt + 5) * g.blocks.length)];
    }

    private static double edge(Group g, long k, double spread, Noise n) { return 0.9 * spread * (n.hash(k, 0, g.salt) - 0.5); }

    @Override public boolean shapes() { return true; }

    /**
     * The lidar smooths a wall into a sheet. This cuts it back where joints run through it, hollows it here and there, and
     * lets each bed stand out over the one above: a ledge at its top, a steep face below.
     */
    /**
     * Low lumps on gentle soil. Lidar ground this smooth crosses each whole metre along one long line, which in blocks
     * reads as a farm terrace; half a metre of unevenness turns the line into ragged patches. Fades out before the cliffs.
     */
    private double lumps(double lon, double lat, double x, double z, double slope, long seed) {
        double gentle = Math.clamp((0.8 - slope) / 0.4, 0, 1);
        if (gentle == 0) return 0;
        Noise n = noise(seed);
        return gentle * inside(lon, lat) * (0.4 * n.at(x, z, 9, 313) + 0.25 * n.at(x, z, 3.5, 314));
    }

    @Override public double height(double lon, double lat, double x, double z, double height, double slope, int voxel, long seed) {
        double steep = Math.clamp((slope - 0.8) / 0.7, 0, 1);
        if (steep == 0) return voxel > 2 ? height : height + lumps(lon, lat, x, z, slope, seed);
        Noise n = noise(seed);
        steep *= inside(lon, lat);
        double contact = contact(lon, x, z, n);
        Group g = group(lon, lat, height, contact, x, z, n);
        if (g == gravel) return height;
        double mean = (g.thin + g.thick) / 2, spread = (g.thick - g.thin) / (g.thick + g.thin);
        double level = (height - contact) / mean;
        long k = (long) Math.floor(level);
        double low = k + edge(g, k, spread, n), high = k + 1 + edge(g, k + 1, spread, n);
        if (level < low) { high = low; k--; low = k + edge(g, k, spread, n); }
        else if (level >= high) { low = high; k++; high = k + 1 + edge(g, k + 1, spread, n); }
        double t = 2 * Math.PI * (level - low) / Math.max(0.1, high - low);
        double ledge = -0.95 * Math.sin(t) / (2 * Math.PI) * (high - low) * mean;
        // Blocks cut back from the face: a drop of the slope moves the face by one.
        double joint = Math.max(0, 1 - Math.abs(n.at(x, z, 21, 311)) / 0.09), share = 0.4 + 0.6 * n.hash(k, 3, g.salt + 9);
        double hollow = Math.max(0, n.at(x, z, 34, 312) - 0.15) * 2;
        double back = 2.4 * joint * share + 1.6 * hollow;
        return height + steep * (ledge - Math.min(12, back * slope));
    }

    @Override public Cover at(Site s) {
        Noise n = noise(s.seed());
        double x = s.x(), z = s.z();
        if (n.even(x, z, 160, 305) > inside(s.lon(), s.lat()) * 1.05) return null;
        double contact = contact(s.lon(), x, z, n);
        Group g = group(s.lon(), s.lat(), s.height(), contact, x, z, n);
        double rough = s.voxel() <= 4 ? n.even(x, z, 14, 306) : 0.5;
        // cliffs, then bare rock on the slopes, then loose stones at their feet, then soil
        if (s.slope() > cliffFrom + (cliffFull - cliffFrom) * rough) {
            BlockState rock = bed(g, s.height(), contact, x, z, n, s.voxel());
            return new Cover(rock, rock, 0);
        }
        double bare = g.slickShare * Math.clamp((s.slope() - g.slickFrom) / 10, 0, 1);
        if (n.even(x, z, 38, 307) < bare) {
            BlockState rock = bed(g, s.height(), contact, x, z, n, s.voxel());
            return new Cover(rock, rock, 0.12);
        }
        if (s.slope() > 22 && rough < 0.6)
            return new Cover(s.voxel() <= 4 ? g.talus[(int) (n.hash(s.x(), s.z(), 308) * g.talus.length)] : g.talus[0], g.under, 0.5);
        double at = s.voxel() <= 4 ? 0.8 * n.even(x, z, 11, 309) + 0.2 * n.hash(s.x(), s.z(), 310) : n.even(x, z, 60, 309);
        for (int i = 0; i < g.soils.length; i++) if ((at -= g.shares[i]) < 0) return new Cover(g.soils[i], g.under, 1);
        return new Cover(null, g.under, 1);
    }

    @Override public BlockState rock(double lon, double lat, int x, int y, int z, long seed) {
        Noise n = noise(seed);
        if (n.even(x, z, 160, 305) > inside(lon, lat) * 1.05) return null;
        double contact = contact(lon, x, z, n);
        return bed(group(lon, lat, y, contact, x, z, n), y, contact, x, z, n, 1);
    }
}
