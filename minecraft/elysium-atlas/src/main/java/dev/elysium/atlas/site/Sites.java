package dev.elysium.atlas.site;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Superstructures at real coordinates (data/elysium_atlas/sites/, written by bake/sites_build.py). Where each one
 * stands is worked out from the atlas alone, so every chunk agrees on it in any generation order, and the same list
 * works on the globe and on any window atlas that covers a site. Sites outside the atlas, or under its sea, are left out.
 */
public final class Sites {
    /** A placed site: the template's minimum corner is (x0, y0, z0); baseY is the ground it stands on. */
    public record Site(String id, String template, boolean channel, int x0, int y0, int z0, int sx, int sy, int sz, int centreX, int baseY, int centreZ) {
        public boolean touches(int bx0, int bz0, int bx1, int bz1) { return x0 <= bx1 && x0 + sx > bx0 && z0 <= bz1 && z0 + sz > bz0; }
    }

    /** A world without an atlas that sets the sites down itself, such as the 1:1 Earth. */
    public interface World {
        /** Its stations' positions. Must not wait for terrain. */
        List<Spot> spots();
        /** Those of its stations whose ground is known by now. */
        List<Site> stations();
    }
    public record Spot(int x, int z) {}
    private static volatile World world;

    /** Before levels load: the world that places the sites, or null for the atlas. */
    public static void use(World places) { world = places; }

    /** Where the nearest station stands, seen from a position in its own dimension; null without stations. */
    public static Spot nearestStation(double x, double z) {
        World w = world;
        List<Spot> spots = w != null ? w.spots() : stations().stream().map(s -> new Spot(s.centreX(), s.centreZ())).toList();
        return spots.stream().min(java.util.Comparator.comparingDouble(s -> Math.hypot(s.x() - x, s.z() - z))).orElse(null);
    }

    /** All stations' positions. */
    public static List<Spot> spots() {
        World w = world;
        return w != null ? w.spots() : stations().stream().map(s -> new Spot(s.centreX(), s.centreZ())).toList();
    }

    /** The warp station: the End portal's home, standing in for strongholds. */
    public static final String STATION = "warp_station";

    private static final String ROOT = "/data/elysium_atlas/sites/";
    /** How far from its real coordinates a channel site may move to reach the atlas river, in blocks. */
    private static final int SNAP = 320;

    private static volatile Atlas forAtlas;
    private static volatile List<Site> sites = List.of();
    private static final Map<String, Shape> SHAPES = new ConcurrentHashMap<>();

    private Sites() {}

    public static List<Site> of(Atlas atlas) {
        if (forAtlas != atlas) {
            synchronized (Sites.class) {
                if (forAtlas != atlas) {
                    sites = resolve(atlas);
                    forAtlas = atlas;
                }
            }
        }
        return sites;
    }

    private static List<Site> resolve(Atlas atlas) {
        JsonObject m;
        try (Reader r = new InputStreamReader(open("sites.json"), StandardCharsets.UTF_8)) {
            m = JsonParser.parseReader(r).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException("sites.json", e);
        }
        JsonObject templates = m.getAsJsonObject("templates");
        List<Site> out = new ArrayList<>();
        for (JsonElement e : m.getAsJsonArray("sites")) {
            JsonObject s = e.getAsJsonObject();
            String id = s.get("id").getAsString(), template = s.get("template").getAsString();
            double[] at = atlas.toBlock(s.get("lon").getAsDouble(), s.get("lat").getAsDouble());
            int x = (int) Math.floor(at[0]) + (s.has("dx") ? s.get("dx").getAsInt() : 0);
            int z = (int) Math.floor(at[1]) + (s.has("dz") ? s.get("dz").getAsInt() : 0);
            double h = atlas.height(x, z);
            if (Double.isNaN(h) || h <= atlas.seaLevelY) continue;
            if (s.has("upstream")) template = facing(atlas, templates, s, template, at);
            boolean channel = s.get("mode").getAsString().equals("channel");
            var size = templates.getAsJsonObject(template).getAsJsonArray("size");
            var anchor = templates.getAsJsonObject(template).getAsJsonArray("anchor");
            int sx = size.get(0).getAsInt(), sy = size.get(1).getAsInt(), sz = size.get(2).getAsInt();
            int baseY;
            if (channel) {
                int[] c = nearestChannel(atlas, x, z);
                if (c != null) { x = c[0]; z = c[1]; }
                baseY = (int) Math.floor(atlas.column(x, z).height());
            } else {
                baseY = median(atlas, x, z, Math.min(sx, sz) / 2);
            }
            int top = baseY - anchor.get(1).getAsInt() + sy;
            if (template.equals(STATION) && atlas.profileMaxY > 0 && top > atlas.profileMaxY) {
                Atlas.LOG.warn("Site {} left out: it needs a world height of {}, this atlas allows {}", id, top, atlas.profileMaxY);
                continue;
            }
            Site site = new Site(id, template, channel, x - anchor.get(0).getAsInt(), baseY - anchor.get(1).getAsInt(),
                    z - anchor.get(2).getAsInt(), sx, sy, sz, x, baseY, z);
            out.add(site);
            Atlas.LOG.info("Site {} at {} {} {}", id, x, baseY, z);
        }
        return List.copyOf(out);
    }

    /** The warp stations inside this atlas. With none, strongholds generate as usual. */
    public static List<Site> stations() {
        World w = world;
        if (w != null) return w.stations();
        if (!Atlas.active()) return List.of();
        return of(Atlas.get()).stream().filter(s -> s.template().equals(STATION)).toList();
    }

    /** Of the site's turns, the one whose upstream face looks closest to its upstream point as it lands in this world. */
    private static String facing(Atlas atlas, JsonObject templates, JsonObject s, String fallback, double[] at) {
        var u = s.getAsJsonArray("upstream");
        double[] up = atlas.toBlock(u.get(1).getAsDouble(), u.get(0).getAsDouble());
        double bearing = Math.toDegrees(Math.atan2(up[0] - at[0], at[1] - up[1]));
        String best = fallback;
        double bestOff = 360;
        for (JsonElement e : s.getAsJsonArray("turns")) {
            double off = Math.abs(Math.IEEEremainder(templates.getAsJsonObject(e.getAsString()).get("faces").getAsDouble() - bearing, 360));
            if (off < bestOff) { best = e.getAsString(); bestOff = off; }
        }
        return best;
    }

    /** Middle of the river or stream channel closest to (x, z) within SNAP blocks, or null. */
    private static int[] nearestChannel(Atlas atlas, int x, int z) {
        int[] best = null;
        long bestD = Long.MAX_VALUE;
        for (int dz = -SNAP; dz <= SNAP; dz += 2)
            for (int dx = -SNAP; dx <= SNAP; dx += 2) {
                long d = (long) dx * dx + (long) dz * dz;
                if (d < bestD && atlas.channelEdge(x + dx, z + dz) < -2) { bestD = d; best = new int[]{x + dx, z + dz}; }
            }
        return best;
    }

    private static int median(Atlas atlas, int x, int z, int r) {
        double[] h = new double[81];
        int n = 0;
        for (int j = -4; j <= 4; j++)
            for (int i = -4; i <= 4; i++)
                h[n++] = atlas.column(x + i * r / 4, z + j * r / 4).height();
        Arrays.sort(h);
        return (int) Math.floor(h[n / 2]);
    }

    /**
     * A template and, per column (x + z * sx), its lowest block if that is on the bottom layer, and whether it has any block.
     * Templates of millions of blocks are dense arrays instead (.vox), since a StructureTemplate that size is walked
     * whole for every chunk it touches. Exactly one of template and dense is set.
     */
    public record Shape(StructureTemplate template, BlockState[] foot, boolean[] built, Dense dense) {}

    /** Palette indices in [x][y][z] order, two bytes each, big-endian. A null state leaves the world as it is. */
    public record Dense(int sx, int sy, int sz, BlockState[] states, byte[] data) {
        public BlockState at(int x, int y, int z) {
            int k = 2 * ((x * sy + y) * sz + z);
            int i = (data[k] & 255) << 8 | (data[k + 1] & 255);
            return i == 65535 ? null : states[i];
        }
    }

    private static Dense dense(String name, HolderGetter<Block> blocks) {
        try (InputStream in = open(name + ".vox")) {
            CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            ListTag size = tag.getListOrEmpty("size"), palette = tag.getListOrEmpty("palette");
            BlockState[] states = new BlockState[palette.size()];
            for (int i = 0; i < states.length; i++) states[i] = NbtUtils.readBlockState(blocks, palette.getCompoundOrEmpty(i));
            return new Dense(size.getIntOr(0, 0), size.getIntOr(1, 0), size.getIntOr(2, 0), states,
                    tag.getByteArray("data").orElseThrow());
        } catch (IOException e) {
            throw new UncheckedIOException("site volume " + name, e);
        }
    }

    public static Shape shape(String name, HolderGetter<Block> blocks) {
        return SHAPES.computeIfAbsent(name, n -> {
            if (Sites.class.getResource(ROOT + n + ".vox") != null) return new Shape(null, null, null, dense(n, blocks));
            try (InputStream in = open(n + ".nbt")) {
                CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
                StructureTemplate t = new StructureTemplate();
                t.load(blocks, tag);
                int sx = t.getSize().getX(), sz = t.getSize().getZ();
                ListTag palette = tag.getListOrEmpty("palette"), list = tag.getListOrEmpty("blocks");
                BlockState[] states = new BlockState[palette.size()], foot = new BlockState[sx * sz];
                for (int i = 0; i < states.length; i++) states[i] = NbtUtils.readBlockState(blocks, palette.getCompoundOrEmpty(i));
                boolean[] built = new boolean[sx * sz];
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag b = list.getCompoundOrEmpty(i);
                    ListTag pos = b.getListOrEmpty("pos");
                    int k = pos.getIntOr(0, 0) + pos.getIntOr(2, 0) * sx;
                    built[k] = true;
                    if (pos.getIntOr(1, 0) == 0) foot[k] = states[b.getIntOr("state", 0)];
                }
                return new Shape(t, foot, built, null);
            } catch (IOException e) {
                throw new UncheckedIOException("site template " + n, e);
            }
        });
    }

    public static InputStream open(String name) throws IOException {
        InputStream in = Sites.class.getResourceAsStream(ROOT + name);
        if (in == null) throw new IOException("missing " + ROOT + name + " in the mod jar");
        return in;
    }
}
