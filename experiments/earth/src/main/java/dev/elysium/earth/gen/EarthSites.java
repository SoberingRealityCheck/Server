package dev.elysium.earth.gen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.site.Sites;
import dev.elysium.atlas.site.StationSpawners;
import dev.elysium.earth.WorldFrame;
import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.HashCommon;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The atlas mod's superstructures on the 1:1 Earth: warp stations, dishes, cooling towers and derelict ships at their real
 * coordinates (data/elysium_atlas/sites/sites.json), and further ships scattered by the seed, since the few listed ones
 * would be a week's walk apart. The land under a site is levelled by {@link #level}, as part of the ground itself, so
 * trees, light and the far view all agree on it.
 */
final class EarthSites implements Built, Sites.World {
    /** Blocks between scattered ships, more or less, and how many of the squares have one. */
    private static final int SCATTER = 60_000;
    private static final double SHARE = 0.6;
    /** Over how many blocks a levelled pad runs out into the land. */
    private static final int SKIRT = 36;
    /** How far down a piece of wreck past the pad is built up from the land. */
    private static final int FOOTING = 12;
    /** Pixels of this tile level tell how high a site stands: coarse, so that a far view needs no fine tiles for it. */
    private static final int COARSE = 2;
    private static final String SHIP_LOOT = "elysium_atlas:chests/ship";

    /** Something at a place; its ground is looked up when first needed. */
    private static final class Placed {
        final String id, template;
        final int x, z, sx, sy, sz, ax, ay, az, pad;
        final Rotation turn;
        final boolean scattered;
        volatile Integer base;
        volatile Map<Long, List<CompoundTag>> extras;

        Placed(String id, String template, JsonObject about, int x, int z, Rotation turn, boolean scattered) {
            this.id = id; this.template = template; this.x = x; this.z = z; this.turn = turn; this.scattered = scattered;
            var size = about.getAsJsonArray("size");
            var anchor = about.getAsJsonArray("anchor");
            sx = size.get(0).getAsInt(); sy = size.get(1).getAsInt(); sz = size.get(2).getAsInt();
            ax = anchor.get(0).getAsInt(); ay = anchor.get(1).getAsInt(); az = anchor.get(2).getAsInt();
            // A station's own ground runs into the corners of its box; the longer ships overhang their pads.
            pad = template.equals(Sites.STATION) ? 62 : Math.min(sx, sz) / 2;
        }
        /** Blocks from the middle that it can reach, whichever way it is turned. */
        int reach() { return Math.max(Math.max(ax, sx - ax), Math.max(az, sz - az)); }
        boolean near(int x0, int z0, int x1, int z1, int margin) {
            int r = reach() + margin;
            return x - r <= x1 && x + r >= x0 && z - r <= z1 && z + r >= z0;
        }
        /** From the world to the template's own axes, relative to its anchor. */
        int u(int dx, int dz) { return ax + switch (turn) { case NONE -> dx; case CLOCKWISE_90 -> dz; case CLOCKWISE_180 -> -dx; case COUNTERCLOCKWISE_90 -> -dz; }; }
        int w(int dx, int dz) { return az + switch (turn) { case NONE -> dz; case CLOCKWISE_90 -> -dx; case CLOCKWISE_180 -> -dz; case COUNTERCLOCKWISE_90 -> dx; }; }
    }

    /** A template as an array of block states in [x][y][z] order, 65535 where it leaves the world alone. */
    private record Shape(int sx, int sy, int sz, BlockState[] states, char[] data, short[] roof, short[] foot, Map<Integer, CompoundTag> tags) {
        BlockState at(int x, int y, int z) {
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) return null;
            char i = data[(x * sy + y) * sz + z];
            return i == 65535 ? null : states[i];
        }
    }

    private final Land land;
    private final HolderGetter<Block> blocks;
    private final long seed;
    private final JsonObject templates;
    private final List<Placed> fixed = new ArrayList<>();
    private final List<String> ships = new ArrayList<>();
    private final List<Sites.Spot> spots;
    private final ConcurrentHashMap<Long, Placed[]> scattered = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Behind<Shape>> shapes = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);

    EarthSites(Land land, HolderGetter<Block> blocks, long seed) {
        this.land = land; this.blocks = blocks; this.seed = seed;
        JsonObject m;
        try (var in = new InputStreamReader(Sites.open("sites.json"), StandardCharsets.UTF_8)) {
            m = JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        templates = m.getAsJsonObject("templates");
        for (String name : templates.keySet()) if (name.startsWith("ship_")) ships.add(name);
        for (JsonElement e : m.getAsJsonArray("sites")) {
            JsonObject s = e.getAsJsonObject();
            // Dams were shaped for the small map's rivers.
            if (!s.get("mode").getAsString().equals("pad")) continue;
            double[] at = WorldFrame.toBlock(s.get("lon").getAsDouble(), s.get("lat").getAsDouble());
            int x = (int) Math.floor(at[0]) + (s.has("dx") ? s.get("dx").getAsInt() : 0), z = (int) Math.floor(at[1]) + (s.has("dz") ? s.get("dz").getAsInt() : 0);
            if (x < -6_200_000 || x > 5_000_000 || z < -6_200_000 || z > 4_200_000) continue;       // another continent's
            String template = s.get("template").getAsString();
            fixed.add(new Placed(s.get("id").getAsString(), template, templates.getAsJsonObject(template), x, z, Rotation.NONE, false));
        }
        spots = fixed.stream().filter(p -> p.template.equals(Sites.STATION)).map(p -> new Sites.Spot(p.x, p.z)).toList();
    }

    // Where things stand -------------------------------------------------------------------------

    private List<Placed> near(int x0, int z0, int x1, int z1, int margin) {
        List<Placed> found = null;
        for (Placed p : fixed) if (p.near(x0, z0, x1, z1, margin)) (found == null ? found = new ArrayList<>(2) : found).add(p);
        int far = 200 + margin;
        for (int j = Math.floorDiv(z0 - far, SCATTER); j <= Math.floorDiv(z1 + far, SCATTER); j++)
            for (int i = Math.floorDiv(x0 - far, SCATTER); i <= Math.floorDiv(x1 + far, SCATTER); i++)
                for (Placed p : ships(i, j)) if (p.near(x0, z0, x1, z1, margin) && dry(p)) (found == null ? found = new ArrayList<>(2) : found).add(p);
        return found == null ? List.of() : found;
    }

    private Placed[] ships(int i, int j) {
        return Squares.of(scattered, (long) i << 32 | j & 0xFFFFFFFFL, key -> {
            RandomSource r = RandomSource.create(seed ^ HashCommon.mix(key * 0x9E3779B97F4A7C15L + 0x53484950));
            if (r.nextDouble() >= SHARE) return new Placed[0];
            int x = i * SCATTER + 1000 + r.nextInt(SCATTER - 2000), z = j * SCATTER + 1000 + r.nextInt(SCATTER - 2000);
            String ship = ships.get(r.nextInt(ships.size()));
            Placed made = new Placed("ship_" + i + "_" + j, ship, templates.getAsJsonObject(ship), x, z, Rotation.getRandom(r), true);
            for (Placed p : fixed) if (Math.hypot(p.x - x, p.z - z) < 5000) return new Placed[0];
            return new Placed[]{made};
        });
    }

    private boolean dry(Placed p) { return base(p) != NOTHING; }

    /** The height a site stands at: the middle one of the heights around it. A scattered one keeps off water and steep land. */
    private int base(Placed p) {
        Integer known = p.base;
        if (known != null) return known;
        double[] h = new double[49];
        boolean wet = false;
        Land.Sample s = samples.get();
        for (int n = 0; n < h.length; n++) {
            land.at(COARSE, p.x + (n % 7 - 3) * p.pad / 3.0, p.z + (n / 7 - 3) * p.pad / 3.0, s);
            wet |= !Double.isNaN(s.water);
            h[n] = Double.isNaN(s.water) ? s.ground : s.water;
        }
        Arrays.sort(h);
        int base = p.scattered && (wet || h[44] - h[4] > 40) ? NOTHING : (int) Math.round(h[24]);
        p.base = base;
        return base;
    }

    @Override public List<Sites.Spot> spots() { return spots; }

    /** What stands within so many blocks, by the name of its template, for checks. */
    Map<String, int[]> about(int x, int z, int reach) {
        Map<String, int[]> found = new java.util.TreeMap<>();
        for (Placed p : near(x - reach, z - reach, x + reach, z + reach, 0)) found.putIfAbsent(p.template, new int[]{p.x, p.z, p.reach()});
        return found;
    }

    @Override public List<Sites.Site> stations() {
        return fixed.stream().filter(p -> p.template.equals(Sites.STATION) && p.base != null).map(EarthSites::site).toList();
    }

    private static Sites.Site site(Placed p) {
        return new Sites.Site(p.id, p.template, false, p.x - p.ax, p.base - p.ay, p.z - p.az, p.sx, p.sy, p.sz, p.x, p.base, p.z);
    }

    // The land under them ------------------------------------------------------------------------

    /** Ground height at a column once pads are levelled: even under a site, easing out into the land around. */
    double level(int x, int z, double height) {
        for (Placed p : near(x, z, x, z, SKIRT + 8)) {
            double d = Math.hypot(x - p.x, z - p.z) - p.pad;
            if (d >= SKIRT) continue;
            double t = Math.clamp(d / SKIRT, 0, 1);
            t = t * t * (3 - 2 * t);
            height = base(p) * (1 - t) + height * t;
        }
        return height;
    }

    /** Whether trees must keep away. */
    boolean clear(int x, int z) {
        for (Placed p : near(x, z, x, z, 6)) if (Math.hypot(x - p.x, z - p.z) < p.pad + 6) return true;
        return false;
    }

    /** Whether a site's box comes within {@code margin} blocks. */
    boolean within(int x, int z, int margin) { return !near(x, z, x, z, margin).isEmpty(); }

    // Blocks -------------------------------------------------------------------------------------

    /** The plan of a working warp station, for {@link BrokenStation}. */
    BrokenStation.Plan station() { return shape(Sites.STATION)::at; }
    /** Its size across, its height, and how much of that is underground. */
    int[] stationSize() {
        JsonObject about = templates.getAsJsonObject(Sites.STATION);
        return new int[]{about.getAsJsonArray("size").get(0).getAsInt(), about.getAsJsonArray("size").get(1).getAsInt(), about.getAsJsonArray("anchor").get(1).getAsInt()};
    }

    private Shape shape(String name) { return shapes.computeIfAbsent(name, n -> new Behind<>(n, () -> load(n))).get(); }

    private Shape load(String name) {
        boolean dense = Sites.class.getResource("/data/elysium_atlas/sites/" + name + ".vox") != null;
        try (InputStream in = Sites.open(name + (dense ? ".vox" : ".nbt"))) {
            CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            ListTag size = tag.getListOrEmpty("size"), palette = tag.getListOrEmpty("palette");
            int sx = size.getIntOr(0, 0), sy = size.getIntOr(1, 0), sz = size.getIntOr(2, 0);
            BlockState[] states = new BlockState[palette.size()];
            for (int i = 0; i < states.length; i++) states[i] = NbtUtils.readBlockState(blocks, palette.getCompoundOrEmpty(i));
            char[] data = new char[sx * sy * sz];
            Map<Integer, CompoundTag> tags = new HashMap<>();
            if (dense) {
                byte[] raw = tag.getByteArray("data").orElseThrow();
                for (int k = 0; k < data.length; k++) data[k] = (char) ((raw[2 * k] & 255) << 8 | raw[2 * k + 1] & 255);
            } else {
                Arrays.fill(data, (char) 65535);
                ListTag list = tag.getListOrEmpty("blocks");
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag b = list.getCompoundOrEmpty(i);
                    ListTag pos = b.getListOrEmpty("pos");
                    int k = (pos.getIntOr(0, 0) * sy + pos.getIntOr(1, 0)) * sz + pos.getIntOr(2, 0);
                    int state = b.getIntOr("state", 0);
                    if (states[state].is(Blocks.STRUCTURE_VOID)) continue;
                    data[k] = (char) state;
                    b.getCompound("nbt").ifPresent(t -> tags.put(k, t));
                }
            }
            states = mend(name, sx, sy, sz, states, data);
            boolean[] opaque = new boolean[states.length];
            for (int i = 0; i < opaque.length; i++) opaque[i] = !states[i].propagatesSkylightDown() || states[i].getLightDampening() > 0;
            short[] roof = new short[sx * sz], foot = new short[sx * sz];
            for (int x = 0; x < sx; x++) for (int z = 0; z < sz; z++) {
                int y = sy - 1;
                while (y >= 0) { char i = data[(x * sy + y) * sz + z]; if (i != 65535 && opaque[i]) break; y--; }
                roof[x * sz + z] = (short) y;
                int f = 0, high = templates.getAsJsonObject(name).getAsJsonArray("anchor").get(1).getAsInt() + 1;
                while (f <= high) { char i = data[(x * sy + f) * sz + z]; if (i != 65535 && !states[i].isAir()) break; f++; }
                foot[x * sz + z] = (short) (f <= high && states[data[(x * sy + f) * sz + z]].isSolidRender() ? f : -1);
            }
            return new Shape(sx, sy, sz, states, data, roof, foot, tags);
        } catch (IOException e) {
            throw new UncheckedIOException("site " + name, e);
        }
    }

    /** Joins or takes away what hangs loose in a template; what it leaves alone above its ground is taken for air. */
    private BlockState[] mend(String name, int sx, int sy, int sz, BlockState[] states, char[] data) {
        // Weightless rock is what the null ship is about.
        if (name.equals("ship_4_null")) return states;
        List<BlockState> palette = new ArrayList<>(Arrays.asList(states));
        int ground = templates.getAsJsonObject(name).getAsJsonArray("anchor").get(1).getAsInt();
        boolean climbed = name.equals(Sites.STATION);
        int n = Mend.all(0, 0, 0, sx - 1, sy - 1, sz - 1, climbed ? 0 : 3, climbed ? 12 : 3, s -> s.is(Blocks.LIGHT), (x, y, z) -> {
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) return y <= ground ? null : Blocks.AIR.defaultBlockState();
            char i = data[(x * sy + y) * sz + z];
            return i != 65535 ? palette.get(i) : y <= ground ? null : Blocks.AIR.defaultBlockState();
        }, (x, y, z, state) -> {
            int i = palette.indexOf(state);
            if (i < 0) { i = palette.size(); palette.add(state); }
            data[(x * sy + y) * sz + z] = (char) i;
        });
        // Sand and gravel over a hollow would fall at the first touch: the undermost turns to stone.
        for (int x = 0; x < sx; x++) for (int z = 0; z < sz; z++) for (int y = 1; y < sy; y++) {
            int k = (x * sy + y) * sz + z;
            char i = data[k], under = data[k - sz];
            if (i == 65535 || !(palette.get(i).getBlock() instanceof FallingBlock) || (under == 65535 ? y <= ground : !palette.get(under).isAir())) continue;
            BlockState firm = palette.get(i).is(Blocks.SAND) ? Blocks.SANDSTONE.defaultBlockState() : palette.get(i).is(Blocks.RED_SAND) ? Blocks.RED_SANDSTONE.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
            int f = palette.indexOf(firm);
            if (f < 0) { f = palette.size(); palette.add(firm); }
            data[k] = (char) f;
        }
        System.out.println("[earth] site " + name + ": " + n + " blocks changed to hold or clear loose ones");
        return palette.toArray(BlockState[]::new);
    }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (Placed p : near(x, z, x, z, 0)) {
            Shape s = shape(p.template);
            int u = p.u(x - p.x, z - p.z), w = p.w(x - p.x, z - p.z);
            if (u < 0 || w < 0 || u >= s.sx || w >= s.sz || s.roof[u * s.sz + w] < 0) continue;
            top = Math.max(top, base(p) - p.ay + s.roof[u * s.sz + w]);
        }
        return top;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (Placed p : near(x0, z0, x1, z1, 0)) top = Math.max(top, base(p) - p.ay + p.sy - 1);
        return top;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        int x0 = cx << 4, y0 = cy << 4, z0 = cz << 4;
        for (Placed p : near(x0, z0, x0 + 15, z0 + 15, 0)) {
            int bottom = base(p) - p.ay;
            if (y0 + 15 < bottom - FOOTING || y0 >= bottom + p.sy) continue;
            Shape s = shape(p.template);
            for (int z = z0; z < z0 + 16; z++) for (int x = x0; x < x0 + 16; x++) {
                int u = p.u(x - p.x, z - p.z), w = p.w(x - p.x, z - p.z);
                if (u < 0 || w < 0 || u >= s.sx || w >= s.sz) continue;
                int foot = s.foot[u * s.sz + w];
                // Past its level pad the land may fall away, and what lies on the ground there gets a footing.
                if (foot >= 0 && Math.hypot(x - p.x, z - p.z) > p.pad)
                    for (int y = Math.max(y0, bottom + foot - FOOTING); y < Math.min(y0 + 16, bottom + foot); y++)
                        if (!section.getBlockState(x & 15, y & 15, z & 15).isSolidRender()) section.setBlockState(x & 15, y & 15, z & 15, s.at(u, foot, w).rotate(p.turn), false);
                for (int y = Math.max(y0, bottom); y < Math.min(y0 + 16, bottom + s.sy); y++) {
                    BlockState state = s.at(u, y - bottom, w);
                    if (state == null) continue;
                    section.setBlockState(x & 15, y & 15, z & 15, state.rotate(p.turn), false);
                    CompoundTag tag = null;
                    if (!s.tags.isEmpty()) tag = s.tags.get((u * s.sy + y - bottom) * s.sz + w);
                    if (tag != null) tag = tag.copy();
                    else if (p.template.startsWith("ship_") && state.is(Blocks.CHEST)) {
                        // Seeded by position and world, so the same ship holds different things elsewhere.
                        tag = new CompoundTag();
                        tag.putString("id", "minecraft:chest");
                        tag.putString("LootTable", SHIP_LOOT);
                        tag.putLong("LootTableSeed", HashCommon.mix(seed ^ BlockPos.asLong(x, y, z)));
                    }
                    if (tag != null) blockEntities.add(at(tag, x, y, z));
                }
            }
            for (CompoundTag spawner : spawners(p).getOrDefault(BlockPos.asLong(cx, cy, cz), List.of())) {
                section.setBlockState(spawner.getIntOr("x", 0) & 15, spawner.getIntOr("y", 0) & 15, spawner.getIntOr("z", 0) & 15, Blocks.TRIAL_SPAWNER.defaultBlockState(), false);
                blockEntities.add(spawner.copy());
            }
        }
    }

    private static CompoundTag at(CompoundTag tag, int x, int y, int z) {
        tag.putInt("x", x); tag.putInt("y", y); tag.putInt("z", z);
        return tag;
    }

    /** A station's trial spawners by the cube they are in. */
    private Map<Long, List<CompoundTag>> spawners(Placed p) {
        if (!p.template.equals(Sites.STATION)) return Map.of();
        Map<Long, List<CompoundTag>> known = p.extras;
        if (known != null) return known;
        Map<Long, List<CompoundTag>> made = new HashMap<>();
        for (StationSpawners.Spawner s : StationSpawners.plan(seed, site(p))) {
            CompoundTag tag = at(s.tag(), s.pos().getX(), s.pos().getY(), s.pos().getZ());
            tag.putString("id", "minecraft:trial_spawner");
            made.computeIfAbsent(BlockPos.asLong(s.pos().getX() >> 4, s.pos().getY() >> 4, s.pos().getZ() >> 4), k -> new ArrayList<>()).add(tag);
        }
        return p.extras = made;
    }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int v = 1 << level, wide = v * 16;
        for (Placed p : near(x0, z0, x0 + wide - 1, z0 + wide - 1, 0)) {
            Shape s = shape(p.template);
            int bottom = base(p) - p.ay, step = Math.max(1, v / 4);
            // Shares of a voxel that are full; thin arms still show, whole halls do not swell.
            int need = Math.max(1, v / step * (v / step) * (v / step) / 6);
            for (int vz = 0; vz < 16; vz++) for (int vx = 0; vx < 16; vx++) {
                if (!p.near(x0 + vx * v, z0 + vz * v, x0 + vx * v + v - 1, z0 + vz * v + v - 1, 0)) continue;
                for (int vy = Math.max(0, Math.floorDiv(p.base - y0, v)); vy < height && y0 + vy * v < bottom + s.sy; vy++) {
                    int full = 0;
                    BlockState seen = null;
                    for (int dy = v - step; dy >= 0; dy -= step) for (int dz = 0; dz < v; dz += step) for (int dx = 0; dx < v; dx += step) {
                        int x = x0 + vx * v + dx - p.x, z = z0 + vz * v + dz - p.z;
                        BlockState state = s.at(p.u(x, z), y0 + vy * v + dy - bottom, p.w(x, z));
                        if (state == null || state.isAir() || !state.canOcclude()) continue;
                        full++;
                        if (seen == null) seen = state;
                    }
                    if (seen != null && full >= need) out.set(vx, vy, vz, seen.rotate(p.turn));
                }
            }
        }
    }
}
