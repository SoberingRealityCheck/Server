package dev.elysium.atlas.city;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * A baked city plan (bake/bake_city.py): config/elysium_atlas/city/. Streets, parks and lots per block column, the
 * ruins each lot holds, and the subway. Tiles load on first use and stay loaded (a city is a few dozen tiles).
 */
public final class City {
    public static final int NONE = 0, ROAD = 1, LOT = 2, YARD = 3, PARK = 4, BROADWAY = 5, BRIDGE = 6, PIER = 7, SEAWALL = 8;
    /** Bridge column flags (in the sub byte of a BRIDGE cell). */
    public static final int BR_EDGE = 1, BR_PIER = 2, BR_GAP = 4, BR_TOWER = 8, BR_STONE = 16;
    public static final int SUB_TUNNEL = 1, SUB_STATION = 2, SUB_STAIR = 3;

    public record Lot(int x0, int z0, int x1, int z1, int template, int rotation, boolean drowned, int baseY, int seed) {
        public boolean touches(int bx0, int bz0, int bx1, int bz1) { return x0 <= bx1 && x1 >= bx0 && z0 <= bz1 && z1 >= bz0; }
    }

    public record Template(String id, int sx, int sy, int sz, int groundY) {}

    public static final class Tile {
        final byte[] kind, ground, sub, subFloor;
        public final List<Lot> lots;
        Tile(byte[] k, byte[] g, byte[] s, byte[] f, List<Lot> lots) { kind = k; ground = g; sub = s; subFloor = f; this.lots = lots; }
    }

    public final Path dir;
    public final String name;
    public final int tileSize, x0, z0, x1, z1, seaLevelY;
    public final List<Template> templates = new ArrayList<>();
    private final ConcurrentHashMap<Long, Tile> tiles = new ConcurrentHashMap<>();
    private static final Tile EMPTY = new Tile(null, null, null, null, List.of());
    private final ConcurrentHashMap<Integer, StructureTemplate> loaded = new ConcurrentHashMap<>();

    private City(Path dir) throws IOException {
        this.dir = dir;
        JsonObject m;
        try (Reader r = Files.newBufferedReader(dir.resolve("city.json"))) { m = JsonParser.parseReader(r).getAsJsonObject(); }
        if (m.get("format").getAsInt() != 1) throw new IOException("unsupported city format " + m.get("format"));
        name = m.get("name").getAsString();
        tileSize = m.get("tile_size").getAsInt();
        var b = m.getAsJsonArray("bounds");
        x0 = b.get(0).getAsInt(); z0 = b.get(1).getAsInt(); x1 = b.get(2).getAsInt(); z1 = b.get(3).getAsInt();
        seaLevelY = m.get("sea_level_y").getAsInt();
        for (JsonElement e : m.getAsJsonArray("templates")) {
            JsonObject t = e.getAsJsonObject(); var s = t.getAsJsonArray("size");
            templates.add(new Template(t.get("id").getAsString(), s.get(0).getAsInt(), s.get(1).getAsInt(), s.get(2).getAsInt(), t.get("ground_y").getAsInt()));
        }
        Atlas.LOG.info("City {}: {} templates, blocks {}..{} x {}..{}", name, templates.size(), x0, x1, z0, z1);
    }

    /** The city beside an atlas (atlas dir/city), or null. */
    public static City open(Path atlasDir) {
        Path d = atlasDir.resolve("city");
        if (!Files.exists(d.resolve("city.json"))) return null;
        try { return new City(d); } catch (IOException e) { throw new UncheckedIOException("city plan at " + d, e); }
    }

    public boolean contains(int x, int z) { return x >= x0 && x < x1 && z >= z0 && z < z1; }

    public Tile tile(int x, int z) {
        if (!contains(x, z)) return null;
        int tx = Math.floorDiv(x, tileSize), tz = Math.floorDiv(z, tileSize);
        Tile t = tiles.computeIfAbsent(((long) tx << 32) ^ (tz & 0xffffffffL), k -> load(tx, tz));
        return t == EMPTY ? null : t;
    }

    private Tile load(int tx, int tz) {
        Path p = dir.resolve("tiles").resolve(tx + "_" + tz + ".bin.gz");
        if (!Files.exists(p)) return EMPTY;
        try (InputStream in = new GZIPInputStream(Files.newInputStream(p), 1 << 16)) {
            byte[] all = in.readAllBytes();
            ByteBuffer bb = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
            if (bb.getInt() != 0x59544345) throw new IOException("bad city tile magic in " + p);   // "ECTY"
            int ver = bb.getShort() & 0xffff, n = bb.getShort() & 0xffff;
            if (ver != 1 || n != tileSize) throw new IOException("city tile " + p + ": version " + ver + ", size " + n);
            int nn = n * n;
            byte[] k = new byte[nn], g = new byte[nn], s = new byte[nn], f = new byte[nn];
            bb.get(k); bb.get(g); bb.get(s); bb.get(f);
            int count = bb.getInt();
            List<Lot> lots = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int a = bb.getInt(), c = bb.getInt(), d = bb.getInt(), e = bb.getInt();
                int tpl = bb.getShort() & 0xffff, rot = bb.get() & 0xff, flags = bb.get() & 0xff;
                int base = bb.getShort(), seed = bb.getInt();
                lots.add(new Lot(a, c, d, e, tpl, rot, (flags & 1) != 0, base, seed));
            }
            return new Tile(k, g, s, f, lots);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private int idx(int x, int z) { return Math.floorMod(z, tileSize) * tileSize + Math.floorMod(x, tileSize); }

    public int kind(int x, int z) { Tile t = tile(x, z); return t == null ? NONE : t.kind[idx(x, z)] & 0xff; }

    /** City ground Y, or Integer.MIN_VALUE outside the city. */
    public int ground(int x, int z) {
        Tile t = tile(x, z);
        if (t == null) return Integer.MIN_VALUE;
        int g = t.ground[idx(x, z)] & 0xff;
        return g == 0 ? Integer.MIN_VALUE : g - 64;
    }

    public int sub(int x, int z) { Tile t = tile(x, z); return t == null ? 0 : t.sub[idx(x, z)] & 0xff; }

    public int subFloor(int x, int z) { Tile t = tile(x, z); return t == null ? 0 : (t.subFloor[idx(x, z)] & 0xff) - 64; }

    /** Ruin template, loaded from city/structures/<id>.nbt on first use. */
    public StructureTemplate template(int i, HolderGetter<Block> blocks) {
        return loaded.computeIfAbsent(i, k -> {
            Template t = templates.get(k);
            Path p = dir.resolve("structures").resolve(t.id() + ".nbt");
            try (InputStream in = Files.newInputStream(p)) {
                CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
                StructureTemplate st = new StructureTemplate();
                st.load(blocks, tag);
                return st;
            } catch (IOException e) {
                throw new UncheckedIOException("city template " + p, e);
            }
        });
    }
}
