package dev.elysium.atlas.city;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.Atlas;
import dev.elysium.atlas.mixin.StructurePaletteInvoker;
import dev.elysium.atlas.mixin.StructureTemplateAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * A baked city plan (bake/bake_city.py): config/elysium_atlas/city/, or one folder each under config/elysium_atlas/cities/. Streets, parks and lots per block column, the
 * ruins each lot holds, and the subway. Tiles load on first use and stay loaded (a city is a few dozen tiles).
 */
public final class City {
    public static final int NONE = 0, ROAD = 1, LOT = 2, YARD = 3, PARK = 4, BROADWAY = 5, BRIDGE = 6, PIER = 7, SEAWALL = 8, RIVER = 9;
    /** Bridge column flags (in the sub byte of a BRIDGE cell). */
    public static final int BR_EDGE = 1, BR_PIER = 2, BR_GAP = 4, BR_TOWER = 8, BR_STONE = 16, BR_RIVER = 32;
    public static final int SUB_TUNNEL = 1, SUB_STATION = 2, SUB_STAIR = 3;

    public record Lot(int x0, int z0, int x1, int z1, int template, int rotation, boolean drowned, int baseY, int seed, int use) {
        public boolean touches(int bx0, int bz0, int bx1, int bz1) { return x0 <= bx1 && x1 >= bx0 && z0 <= bz1 && z1 >= bz0; }
    }

    /** off/len: the ruin's record in the city's structure pack; len 0 means a structures/<id>.nbt file. */
    public record Template(String id, int sx, int sy, int sz, int groundY, long off, int len) {}

    public static final class Tile {
        final byte[] kind, ground, sub, subFloor;
        public final List<Lot> lots;
        Tile(byte[] k, byte[] g, byte[] s, byte[] f, List<Lot> lots) { kind = k; ground = g; sub = s; subFloor = f; this.lots = lots; }
    }

    public final Path dir;
    public final String name;
    public final int tileSize, x0, z0, x1, z1, seaLevelY;
    /** Tile bytes hold Y + yOffset. */
    final int yOffset;
    private final Path pack;
    public final List<Template> templates = new ArrayList<>();
    private final ConcurrentHashMap<Long, Tile> tiles = new ConcurrentHashMap<>();
    private static final Tile EMPTY = new Tile(null, null, null, null, List.of());
    /** Least recently used ruins are dropped: a city has thousands, and towers are large. */
    private static final int CACHE = 512;
    private final Map<Integer, StructureTemplate> loaded = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, StructureTemplate> e) { return size() > CACHE; }
    };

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
        yOffset = m.has("y_offset") ? m.get("y_offset").getAsInt() : 64;
        pack = m.has("pack") ? dir.resolve(m.get("pack").getAsString()) : null;
        for (JsonElement e : m.getAsJsonArray("templates")) {
            JsonObject t = e.getAsJsonObject(); var s = t.getAsJsonArray("size");
            templates.add(new Template(t.get("id").getAsString(), s.get(0).getAsInt(), s.get(1).getAsInt(), s.get(2).getAsInt(), t.get("ground_y").getAsInt(),
                    t.has("off") ? t.get("off").getAsLong() : 0, t.has("len") ? t.get("len").getAsInt() : 0));
        }
        Atlas.LOG.info("City {}: {} templates, blocks {}..{} x {}..{}", name, templates.size(), x0, x1, z0, z1);
    }

    /** Every city beside an atlas: atlas dir/city and each folder of atlas dir/cities that has a city.json. */
    public static List<City> openAll(Path atlasDir) {
        List<Path> dirs = new ArrayList<>();
        dirs.add(atlasDir.resolve("city"));
        Path many = atlasDir.resolve("cities");
        if (Files.isDirectory(many)) {
            try (var list = Files.list(many)) { list.sorted().forEach(dirs::add); }
            catch (IOException e) { throw new UncheckedIOException("city plans at " + many, e); }
        }
        List<City> out = new ArrayList<>();
        for (Path d : dirs) {
            if (!Files.exists(d.resolve("city.json"))) continue;
            try { out.add(new City(d)); } catch (IOException e) { throw new UncheckedIOException("city plan at " + d, e); }
        }
        return List.copyOf(out);
    }

    public boolean contains(int x, int z) { return x >= x0 && x < x1 && z >= z0 && z < z1; }

    public Tile tile(int x, int z) {
        if (!contains(x, z)) return null;
        int tx = Math.floorDiv(x, tileSize), tz = Math.floorDiv(z, tileSize);
        Tile t = tiles.computeIfAbsent(((long) tx << 32) ^ (tz & 0xffffffffL), k -> load(tx, tz));
        return t == EMPTY ? null : t;
    }

    Tile load(int tx, int tz) {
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
                lots.add(new Lot(a, c, d, e, tpl, rot, (flags & 1) != 0, base, seed, flags >> 1));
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
        return g == 0 ? Integer.MIN_VALUE : g - yOffset;
    }

    public int sub(int x, int z) { Tile t = tile(x, z); return t == null ? 0 : t.sub[idx(x, z)] & 0xff; }

    public int subFloor(int x, int z) { Tile t = tile(x, z); return t == null ? 0 : (t.subFloor[idx(x, z)] & 0xff) - yOffset; }

    /**
     * The template cut down to the blocks that land inside box when placed at pos with this rotation and no mirror.
     * placeInWorld copies every block of a template before it looks at the box, once for each chunk a building
     * touches; this compares positions first, and keeps the template's own order.
     */
    public static StructureTemplate clip(StructureTemplate template, BoundingBox box, BlockPos pos, Rotation rotation) {
        List<StructureTemplate.Palette> palettes = ((StructureTemplateAccessor) template).elysium$palettes();
        if (palettes.size() != 1) return template;
        Rotation back = switch (rotation) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> rotation;
        };
        // the box in the template's own coordinates
        BlockPos a = StructureTemplate.transform(new BlockPos(box.minX() - pos.getX(), 0, box.minZ() - pos.getZ()), Mirror.NONE, back, BlockPos.ZERO);
        BlockPos b = StructureTemplate.transform(new BlockPos(box.maxX() - pos.getX(), 0, box.maxZ() - pos.getZ()), Mirror.NONE, back, BlockPos.ZERO);
        int x0 = Math.min(a.getX(), b.getX()), x1 = Math.max(a.getX(), b.getX());
        int z0 = Math.min(a.getZ(), b.getZ()), z1 = Math.max(a.getZ(), b.getZ());
        Vec3i size = template.getSize();
        if (x0 <= 0 && z0 <= 0 && x1 >= size.getX() - 1 && z1 >= size.getZ() - 1) return template;
        List<StructureTemplate.StructureBlockInfo> inside = new ArrayList<>();
        for (StructureTemplate.StructureBlockInfo info : palettes.get(0).blocks()) {
            int x = info.pos().getX(), z = info.pos().getZ();
            if (x >= x0 && x <= x1 && z >= z0 && z <= z1) inside.add(info);
        }
        StructureTemplate part = new StructureTemplate();
        ((StructureTemplateAccessor) part).elysium$setSize(size);
        ((StructureTemplateAccessor) part).elysium$palettes().add(StructurePaletteInvoker.elysium$new(inside));
        return part;
    }

    /** Ruin template, read on first use from the city's structure pack (or structures/<id>.nbt). */
    public StructureTemplate template(int i, HolderGetter<Block> blocks) {
        synchronized (loaded) {
            StructureTemplate hit = loaded.get(i);
            if (hit != null) return hit;
        }
        Template t = templates.get(i);
        StructureTemplate st = new StructureTemplate();
        try {
            if (t.len() > 0) st.load(blocks, stripLoot(unpack(t)));
            else try (InputStream in = Files.newInputStream(dir.resolve("structures").resolve(t.id() + ".nbt"))) {
                st.load(blocks, stripLoot(NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap())));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("city template " + t.id() + " in " + dir, e);
        }
        synchronized (loaded) { loaded.put(i, st); }
        return st;
    }

    private StashPlacer stashes;
    private long stashSeed;

    /** This city's loot stashes in a world with this seed, worked out on first use. */
    synchronized StashPlacer stashes(long worldSeed) {
        if (stashes == null || stashSeed != worldSeed) { stashes = new StashPlacer(this, worldSeed); stashSeed = worldSeed; }
        return stashes;
    }

    /**
     * The ruin decay pass (decay.py) scatters chests through most buildings. Loot is only in the stashes now, so those
     * chests become air. Its suspicious sand and gravel stay, with a table that exists.
     */
    private static CompoundTag stripLoot(CompoundTag tag) {
        ListTag palette = tag.getListOrEmpty("palette"), blocks = tag.getListOrEmpty("blocks");
        int air = -1;
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompoundOrEmpty(i);
            CompoundTag nbt = b.getCompoundOrEmpty("nbt");
            String table = nbt.getStringOr("LootTable", "");
            if (!table.startsWith("elysium:")) continue;
            if (table.startsWith("elysium:archaeology/")) {
                nbt.putString("LootTable", "elysium_atlas:archaeology/city_rubble");
                continue;
            }
            if (air < 0) {
                air = palette.size();
                CompoundTag a = new CompoundTag();
                a.putString("Name", "minecraft:air");
                palette.add(a);
            }
            b.putInt("state", air);
            b.remove("nbt");
        }
        return tag;
    }

    /**
     * One record of structures.pak (format in bake/city_lots.py) as a vanilla structure tag: zlib; u16 size x, y, z;
     * u16 palette length and "name[prop=value,...]" strings; u8 cell width; cells in y, z, x order (0 = void, else
     * palette index + 1); block entities.
     */
    private CompoundTag unpack(Template t) throws IOException {
        byte[] packed = new byte[t.len()];
        try (RandomAccessFile f = new RandomAccessFile(pack.toFile(), "r")) { f.seek(t.off()); f.readFully(packed); }
        byte[] raw;
        try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(packed))) { raw = in.readAllBytes(); }
        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int nx = bb.getShort() & 0xffff, ny = bb.getShort() & 0xffff, nz = bb.getShort() & 0xffff, np = bb.getShort() & 0xffff;
        ListTag palette = new ListTag();
        for (int i = 0; i < np; i++) {
            byte[] s = new byte[bb.getShort() & 0xffff];
            bb.get(s);
            palette.add(state(new String(s, StandardCharsets.UTF_8)));
        }
        int width = bb.get();
        int cells = bb.position();
        bb.position(cells + nx * ny * nz * width);
        Map<Long, CompoundTag> entities = new HashMap<>();
        for (int i = bb.getInt(); i > 0; i--) {
            int x = bb.getShort() & 0xffff, y = bb.getShort() & 0xffff, z = bb.getShort() & 0xffff;
            byte[] nbt = new byte[bb.getInt()];
            bb.get(nbt);
            entities.put(((long) y * nz + z) * nx + x, CompoundTag.TYPE.load(new DataInputStream(new ByteArrayInputStream(nbt)), NbtAccounter.unlimitedHeap()));
        }
        ListTag blocks = new ListTag();
        for (int y = 0, k = 0; y < ny; y++)
            for (int z = 0; z < nz; z++)
                for (int x = 0; x < nx; x++, k++) {
                    int v = width == 1 ? raw[cells + k] & 0xff : bb.getShort(cells + 2 * k) & 0xffff;
                    if (v == 0) continue;
                    CompoundTag b = new CompoundTag();
                    b.put("pos", ints(x, y, z));
                    b.putInt("state", v - 1);
                    CompoundTag e = entities.get((long) k);
                    if (e != null) b.put("nbt", e);
                    blocks.add(b);
                }
        CompoundTag tag = new CompoundTag();
        tag.put("size", ints(nx, ny, nz));
        tag.put("palette", palette);
        tag.put("blocks", blocks);
        tag.put("entities", new ListTag());
        return tag;
    }

    private static ListTag ints(int a, int b, int c) {
        ListTag l = new ListTag();
        l.add(IntTag.valueOf(a));
        l.add(IntTag.valueOf(b));
        l.add(IntTag.valueOf(c));
        return l;
    }

    private static CompoundTag state(String s) {
        CompoundTag tag = new CompoundTag();
        int open = s.indexOf('[');
        tag.putString("Name", open < 0 ? s : s.substring(0, open));
        if (open >= 0) {
            CompoundTag props = new CompoundTag();
            for (String kv : s.substring(open + 1, s.length() - 1).split(",")) {
                int eq = kv.indexOf('=');
                props.putString(kv.substring(0, eq), kv.substring(eq + 1));
            }
            tag.put("Properties", props);
        }
        return tag;
    }
}
