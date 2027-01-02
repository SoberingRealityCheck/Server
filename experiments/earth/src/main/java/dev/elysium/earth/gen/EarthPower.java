package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import io.github.pirut.chunks3.gen.Slim;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The wind and solar farms of the old world, where they truly stand (data/power.gz, from bake/bake_power.py), in ruins.
 * Turbines are {@link Turbine}s. Solar farms are filled with rows of panels, by the block between two lanes: fixed ones face
 * south, others still lean the way they stopped. How much of a farm stands varies from farm to farm and within it.
 *
 * <p>Places players had been near before the world had these stay without them.
 */
public final class EarthPower implements Built {
    /** What it asks of the world around. */
    interface World {
        /** The finished ground, block by block; and the land as a map level shows it, cheap at the coarse ones. */
        int surface(int x, int z);
        double land(int level, double x, double z);
        /** The water over a place, or NaN. */
        double water(int level, double x, double z);
        Decay decay(int x, int z);
        /** How near a gate to the Nether is: 0 out of its reach, 1 beside it. */
        double dark(int x, int z);
        /** Whether nothing else has a claim: as far as the coarse maps tell, and looking closely. */
        boolean free(int x, int z);
        boolean clear(int x, int z);
        boolean older(int x, int z, int reach);
        /** Whether players knew the turbines there before anything grew on them. */
        boolean bare(int x, int z, int reach);
        /** Whether nothing of the after age stands there. */
        boolean unbuilt(int x, int z);
    }

    /** Turbines are drawn as voxels to one far level, and as slim shapes from the next to the last. */
    private static final int CELL = 1024, FARTHEST = 3, SLIM_FROM = 3, SLIM_TO = 5, REACH = 260;
    /** A solar farm's rings, x and z in turn. */
    private record Farm(int[][] rings, int x0, int z0, int x1, int z1) {
        /** Where a line along x crosses its edges, sorted. */
        double[] crossings(double z) {
            double[] at = new double[16];
            int n = 0;
            for (int[] r : rings) for (int i = 0, j = r.length - 2; i < r.length; j = i, i += 2) if (r[i + 1] > z != r[j + 1] > z) {
                if (n == at.length) at = java.util.Arrays.copyOf(at, 2 * n);
                at[n++] = r[i] + (z - r[i + 1]) * (r[j] - r[i]) / (double) (r[j + 1] - r[i + 1]);
            }
            at = java.util.Arrays.copyOf(at, n);
            java.util.Arrays.sort(at);
            return at;
        }
    }
    private static final int[] X, Z;
    private static final byte[] HUB, ROTOR;
    private static final Farm[] FARMS;
    private static final Long2ObjectOpenHashMap<int[]> TURBINES_IN = new Long2ObjectOpenHashMap<>(), FARMS_IN = new Long2ObjectOpenHashMap<>();

    static {
        try (var in = new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(EarthPower.class.getResourceAsStream("/elysium_earth/power.gz")), 1 << 16))) {
            int n = in.readInt();
            X = ints(in, n); Z = ints(in, n);
            HUB = in.readNBytes(n); ROTOR = in.readNBytes(n);
            for (int i = 0; i < n; i++) put(TURBINES_IN, key(Math.floorDiv(X[i], CELL), Math.floorDiv(Z[i], CELL)), i);
            FARMS = new Farm[in.readInt()];
            for (int f = 0; f < FARMS.length; f++) {
                int[][] rings = new int[in.readInt()][];
                int x0 = Integer.MAX_VALUE, z0 = x0, x1 = Integer.MIN_VALUE, z1 = x1;
                for (int r = 0; r < rings.length; r++) {
                    rings[r] = ints(in, 2 * in.readInt());
                    for (int i = 0; i < rings[r].length; i += 2) { x0 = Math.min(x0, rings[r][i]); x1 = Math.max(x1, rings[r][i]); z0 = Math.min(z0, rings[r][i + 1]); z1 = Math.max(z1, rings[r][i + 1]); }
                }
                FARMS[f] = new Farm(rings, x0, z0, x1, z1);
                for (int j = Math.floorDiv(z0, CELL); j <= Math.floorDiv(z1, CELL); j++) for (int i = Math.floorDiv(x0, CELL); i <= Math.floorDiv(x1, CELL); i++) put(FARMS_IN, key(i, j), f);
            }
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }
    private static int[] ints(DataInputStream in, int n) throws IOException { int[] a = new int[n]; for (int i = 0; i < n; i++) a[i] = in.readInt(); return a; }
    private static void put(Long2ObjectOpenHashMap<int[]> map, long key, int value) {
        int[] old = map.get(key), now = old == null ? new int[1] : java.util.Arrays.copyOf(old, old.length + 1);
        now[now.length - 1] = value;
        map.put(key, now);
    }
    private static long key(long i, long j) { return i << 32 | j & 0xFFFFFFFFL; }

    private final World world;
    private final Noise noise;

    EarthPower(World world, Noise noise) { this.world = world; this.noise = noise; }

    /** How hard the ages were on a place: some farms fared well, others hardly stand. */
    private double worn(double x, double z) { return 0.6 * noise.even(x, z, 7000, 520) + 0.4 * noise.even(x, z, 900, 521); }

    // Turbines -----------------------------------------------------------------------------------

    /** A turbine as it is built near, and as it is drawn from afar. */
    private final class Standing {
        final Turbine what;
        final int base;
        private final double water;
        private volatile Masonry near, far;
        private Boolean clear;
        Standing(Turbine what, int base, double water) { this.what = what; this.base = base; this.water = water; }
        Masonry near() {
            Masonry made = near;
            if (made != null) return made;
            made = clear() ? what.build((x, z) -> world.surface((int) Math.floor(x), (int) Math.floor(z)), true) : new Masonry(base).sorted();
            return near = made;
        }
        private synchronized boolean clear() { return clear != null ? clear : (clear = world.clear(what.x, what.z)); }
        Masonry far() {
            Masonry made = far;
            return made != null ? made : (far = what.build((x, z) -> world.land(1, x, z), false));
        }
    }
    /** By 1 km squares: as the fine map has the land, and as a coarse one does, for the far view alone. */
    private final ConcurrentHashMap<Long, List<Standing>> cells = new ConcurrentHashMap<>(), distant = new ConcurrentHashMap<>();

    private List<Standing> cell(int i, int j) { return cell(cells, 1, i, j); }

    private List<Standing> cell(ConcurrentHashMap<Long, List<Standing>> cells, int tiles, int i, int j) {
        int[] in = TURBINES_IN.get(key(i, j));
        if (in == null) return List.of();
        if (cells.size() > 600) cells.clear();
        return Squares.of(cells, key(i, j), k -> {
            List<Standing> made = new ArrayList<>();
            for (int n : in) {
                int x = X[n], z = Z[n];
                if (world.older(x, z, 400) || !world.free(x, z)) continue;
                double wind = 1.4 * noise.at(x, z, 60_000, 522) + 0.35 * noise.at(x, z, 5000, 523) + Math.PI, water = world.water(tiles, x, z), land = world.land(tiles, x, z);
                if (water - land > 60) continue;
                made.add(new Standing(new Turbine(x, z, HUB[n] & 255, ROTOR[n] & 255, worn(x, z), wind, noise, world.decay(x, z), water, !world.bare(x, z, 400)), (int) Math.round(Double.isNaN(water) ? land : water), water));
            }
            return List.copyOf(made);
        });
    }

    private List<Standing> over(int x0, int z0, int x1, int z1) {
        List<Standing> found = null;
        for (int j = Math.floorDiv(z0 - REACH, CELL); j <= Math.floorDiv(z1 + REACH, CELL); j++) for (int i = Math.floorDiv(x0 - REACH, CELL); i <= Math.floorDiv(x1 + REACH, CELL); i++)
            for (Standing s : cell(i, j)) {
                int w = s.what.wide();
                if (s.what.x - w <= x1 && s.what.x + w >= x0 && s.what.z - w <= z1 && s.what.z + w >= z0) (found == null ? found = new ArrayList<>(4) : found).add(s);
            }
        return found == null ? List.of() : found;
    }

    /** The turbines in a box, in words: for tests and for looking at. */
    public List<String> turbines(int x0, int z0, int x1, int z1) {
        return over(x0, z0, x1, z1).stream().filter(s -> s.what.x >= x0 && s.what.x <= x1 && s.what.z >= z0 && s.what.z <= z1).map(s -> s.what.x + " " + s.base + " " + s.what.z + " " + s.what.plan()).toList();
    }

    // Solar farms --------------------------------------------------------------------------------

    private static final int PIXEL = 4, SIDE = CELL / PIXEL;
    private static final short[] NONE = new short[0];
    private final ConcurrentHashMap<Long, short[]> fields = new ConcurrentHashMap<>();

    /** The farm at a place, or -1. */
    private int farm(int x, int z) {
        int i = Math.floorDiv(x, CELL), j = Math.floorDiv(z, CELL);
        int[] in = FARMS_IN.get(key(i, j));
        if (in == null) return -1;
        if (fields.size() > 400) fields.clear();
        short[] map = Squares.of(fields, key(i, j), k -> {
            short[] made = null;
            for (int f = 0; f < in.length; f++) for (int row = 0; row < SIDE; row++) {
                double[] at = FARMS[in[f]].crossings(j * (double) CELL + (row + 0.5) * PIXEL);
                for (int n = 0; n + 1 < at.length; n += 2)
                    for (int c = Math.max(0, (int) Math.ceil((at[n] - i * (double) CELL) / PIXEL - 0.5)); c < SIDE && i * (double) CELL + (c + 0.5) * PIXEL < at[n + 1]; c++) {
                        if (made == null) made = new short[SIDE * SIDE];
                        made[row * SIDE + c] = (short) (f + 1);
                    }
            }
            return made == null ? NONE : made;
        });
        if (map.length == 0) return -1;
        int f = map[Math.floorMod(z, CELL) / PIXEL * SIDE + Math.floorMod(x, CELL) / PIXEL];
        return f == 0 ? -1 : in[f - 1];
    }

    /** Blocks between lanes. */
    private static final int LONG = 122, WIDE = 88, LANE = 7, RUN = 4;
    private final ConcurrentHashMap<Long, Boolean> kept = new ConcurrentHashMap<>();

    private static BlockState slab(net.minecraft.world.level.block.Block of, SlabType type) { return of.defaultBlockState().setValue(SlabBlock.TYPE, type); }
    private static final BlockState[] LOW = {slab(Blocks.DEEPSLATE_TILE_SLAB, SlabType.BOTTOM), slab(Blocks.POLISHED_DEEPSLATE_SLAB, SlabType.BOTTOM), slab(Blocks.DARK_PRISMARINE_SLAB, SlabType.BOTTOM)},
            HIGH = {slab(Blocks.DEEPSLATE_TILE_SLAB, SlabType.TOP), slab(Blocks.POLISHED_DEEPSLATE_SLAB, SlabType.TOP), slab(Blocks.DARK_PRISMARINE_SLAB, SlabType.TOP)};
    private static final BlockState POST = Blocks.IRON_BARS.defaultBlockState(), BOX = Ruin.named("light_gray_terracotta"), BOX_WORN = Ruin.named("brown_terracotta"), PAD = Blocks.SMOOTH_STONE.defaultBlockState();

    /** What is left of a stretch of panels four blocks long: all, its posts alone, panels on the ground, or nothing. */
    private enum State { WHOLE, POSTS, DOWN, NONE }
    /** One such stretch: its lowest corner, and along which way it runs. */
    private record Panel(State state, int along, int across, int lean, boolean fixed, int x0, int z0, int glass) {}

    /** The stretch of panels over a column, or null in the lanes and gaps. */
    private Panel panel(int x, int z) {
        int f = farm(x, z);
        if (f < 0) return null;
        // Older farms and those of the north were fixed, later ones turned with the sun.
        boolean fixed = noise.hash(f, 1, 530) < 0.35;
        int ox = (int) (512 * noise.hash(f, 2, 530)), oz = (int) (512 * noise.hash(f, 3, 530));
        int along = fixed ? x + ox : z + oz, across = fixed ? z + oz : x + ox;
        int bi = Math.floorDiv(along, LONG), bj = Math.floorDiv(across, WIDE), a = Math.floorMod(along, LONG), c = Math.floorMod(across, WIDE);
        int pitch = 6 + (int) (3 * noise.hash(f, 4, 530)), row = c / pitch, k = c % pitch;
        if (a >= LONG - LANE || c >= WIDE - LANE || k > 2 || row * pitch + 2 >= WIDE - LANE) return null;
        // A gap between the tables of a row.
        int n = a / RUN, inRun = a % RUN;
        if (n % 5 == 4 && inRun > 1) return null;
        int px = x - (fixed ? inRun : k), pz = z - (fixed ? k : inRun);
        if (farm(px, pz) != f || farm(px + (fixed ? 3 : 2), pz + (fixed ? 2 : 3)) != f) return null;
        // By the block between lanes: land players knew without panels stays without.
        Boolean here = kept.get(key(bi, bj) * 31 + f);
        if (here == null) {
            if (kept.size() > 20_000) kept.clear();
            int mx = x + (fixed ? LONG / 2 - a : WIDE / 2 - c), mz = z + (fixed ? WIDE / 2 - c : LONG / 2 - a);
            kept.put(key(bi, bj) * 31 + f, here = !world.older(mx, mz, 200) && world.free(mx, mz));
        }
        if (!here) return null;
        double worn = worn(px, pz), patch = noise.even(px, pz, 38, 531), one = noise.hash(px, pz, 532), row_ = noise.hash(bi * 977L + row, bj, 533);
        double r = 0.42 * patch + 0.22 * one + 0.16 * row_ + 0.35 * (worn - 0.3);
        State state = r < 0.52 ? State.WHOLE : r < 0.60 ? State.POSTS : r < 0.72 ? State.DOWN : State.NONE;
        // Those that turned stopped at one hour all over a block; here and there a row came loose.
        double hour = row_ < 0.12 ? noise.hash(row, bi, 534) : noise.hash(f * 31L + bi, bj, 535);
        int lean = fixed ? -1 : hour < 0.4 ? 1 : hour < 0.6 ? 0 : -1;
        double tone = noise.hash(px, pz, 536);
        return new Panel(state, inRun, k, lean, fixed, px, pz, tone < 0.82 ? 0 : tone < 0.93 ? 1 : 2);
    }

    /** The ground a stretch of panels stands on: the highest under it, or MIN_VALUE where it is too steep. */
    private int table(Panel p) {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int a = 0; a < 4; a++) for (int c = 0; c < 3; c++) {
            int g = world.surface(p.x0 + (p.fixed ? a : c), p.z0 + (p.fixed ? c : a));
            low = Math.min(low, g); high = Math.max(high, g);
        }
        return high - low > 2 ? Integer.MIN_VALUE : high;
    }

    /** The blocks of a column, from the first over its ground; null leaves what is there. */
    BlockState[] column(int x, int z) {
        Panel p = panel(x, z);
        if (p == null) return box(x, z);
        if (p.state == State.NONE) return null;
        int ground = world.surface(x, z), stand = table(p);
        if (stand == Integer.MIN_VALUE) return null;
        BlockState[] out = new BlockState[stand - ground + 4];
        if (p.state == State.DOWN) {
            if (noise.hash(x, z, 537) < 0.6) out[0] = LOW[p.glass];
            return out;
        }
        // The low edge a block clear of the ground, and half a block of rise for each across; the post under the high edge.
        int step = p.lean == 0 ? 3 : p.lean > 0 ? p.across : 2 - p.across, up = stand - ground + 1;
        boolean post = p.along == 1 && (p.lean == 0 ? p.across == 1 : step == 2);
        if (post) for (int y = 0; y <= up; y++) out[y] = POST;
        if (p.state == State.POSTS) { if (post && noise.hash(x, z, 538) < 0.3) out[up] = null; return out; }
        if (step == 0) out[up] = LOW[p.glass];
        else if (step == 1) out[up] = HIGH[p.glass];
        else out[up + 1] = LOW[p.glass];
        return out;
    }

    /** The converter of a block of panels, a steel box in the lane on a slab of concrete. */
    private BlockState[] box(int x, int z) {
        int f = farm(x, z);
        if (f < 0) return null;
        boolean fixed = noise.hash(f, 1, 530) < 0.35;
        int along = (fixed ? x : z) + (int) (512 * noise.hash(f, fixed ? 2 : 3, 530)), across = (fixed ? z : x) + (int) (512 * noise.hash(f, fixed ? 3 : 2, 530));
        int a = Math.floorMod(along, LONG) - (LONG - LANE) - 1, c = Math.floorMod(across, WIDE) - WIDE / 2 + 3;
        if (a < 0 || a > 4 || c < 0 || c > 7) return null;
        int mx = x - (fixed ? a - 2 : c - 3), mz = z - (fixed ? c - 3 : a - 2);
        if (farm(mx, mz) != f || world.older(mx, mz, 200) || !world.free(mx, mz) || noise.hash(mx, mz, 540) < 0.25) return null;
        int ground = world.surface(x, z), stand = world.surface(mx, mz);
        if (Math.abs(ground - stand) > 2) return null;
        BlockState[] out = new BlockState[Math.max(1, stand - ground + 4)];
        for (int y = 0; y < out.length; y++) {
            int r = y + ground - stand;
            if (r <= 0) out[y] = PAD;
            else if (a > 0 && a < 4 && c > 0 && c < 7) {
                boolean gone = noise.even(x * 1.0, z + 3 * r, 3, 541) < 0.2 + 0.1 * r;
                // Only what stands on the course below it.
                if (gone || y > 0 && out[y - 1] == null) break;
                out[y] = noise.even(x, z + 2 * r, 3, 542) < 0.35 ? BOX_WORN : BOX;
            }
        }
        return out;
    }

    /** Whether a solar farm was laid out over a column, for the ground and trees there. */
    boolean field(int x, int z) {
        return near(x, z, x, z) && farm(x, z) >= 0 && !world.older(x, z, 200) && world.free(x, z);
    }

    /** The gravel of the service ways, where soil hasn't taken them back, or null. */
    BlockState way(int x, int z) {
        int f = farm(x, z);
        boolean fixed = noise.hash(f, 1, 530) < 0.35;
        int along = (fixed ? x : z) + (int) (512 * noise.hash(f, fixed ? 2 : 3, 530)), across = (fixed ? z : x) + (int) (512 * noise.hash(f, fixed ? 3 : 2, 530));
        boolean lane = Math.floorMod(along, LONG) >= LONG - LANE || Math.floorMod(across, WIDE) >= WIDE - LANE;
        if (!lane || noise.even(x, z, 17, 543) + 0.35 * (noise.hash(x, z, 544) - 0.5) > 0.6) return null;
        return (noise.even(x, z, 6, 545) < 0.6 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState();
    }

    /** From afar a solar farm darkens the ground: what lies on top there, or null. */
    BlockState cover(int voxel, int x, int z) {
        Panel p = voxel < 2 ? null : panel(x, z);
        return p == null || p.state != State.WHOLE && !(p.state == State.DOWN && noise.hash(x, z, 537) < 0.4) ? null : Blocks.DEEPSLATE_TILES.defaultBlockState();
    }

    /** The farms that reach into a box, by a place in each: for tests. */
    public List<int[]> farms(int x0, int z0, int x1, int z1) {
        List<int[]> found = new ArrayList<>();
        for (Farm f : FARMS) if (f.x0 <= x1 && f.x1 >= x0 && f.z0 <= z1 && f.z1 >= z0) found.add(new int[]{f.x0, f.z0, f.x1, f.z1});
        return found;
    }

    private static boolean near(int x0, int z0, int x1, int z1) {
        for (int j = Math.floorDiv(z0, CELL); j <= Math.floorDiv(z1, CELL); j++) for (int i = Math.floorDiv(x0, CELL); i <= Math.floorDiv(x1, CELL); i++) if (FARMS_IN.containsKey(key(i, j))) return true;
        return false;
    }

    // Into the world -----------------------------------------------------------------------------

    private static boolean dark(BlockState s) { return s != null && !s.isAir() && !(s.propagatesSkylightDown() && s.getLightDampening() == 0); }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (Standing s : over(x, z, x, z)) top = Math.max(top, s.near().roof(x, z));
        if (near(x, z, x, z)) {
            BlockState[] c = column(x, z);
            if (c != null) for (int y = c.length - 1; y >= 0; y--) if (dark(c[y])) { top = Math.max(top, world.surface(x, z) + 1 + y); break; }
        }
        return top;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (Standing s : over(x0, z0, x1, z1)) top = Math.max(top, s.base + s.what.high() + 16);
        if (near(x0, z0, x1, z1)) for (int k = 0; k < 9; k++) top = Math.max(top, (int) world.land(1, x0 + (x1 - x0) * (k % 3) / 2.0, z0 + (z1 - z0) * (k / 3) / 2.0) + 16);
        return top;
    }

    @Override public boolean covers(int x, int z) {
        for (Standing s : over(x, z, x, z)) if (Math.hypot(s.what.x - x, s.what.z - z) < 12) return true;
        return near(x, z, x, z) && farm(x, z) >= 0;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        int x0 = cx << 4, y0 = cy << 4, z0 = cz << 4;
        if (near(x0, z0, x0 + 15, z0 + 15)) for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
            BlockState[] c = column(x0 + lx, z0 + lz);
            if (c == null) continue;
            int first = world.surface(x0 + lx, z0 + lz) + 1;
            // Room is made up to two over the panel, or half a tall plant would stay.
            for (int y = Math.max(first, y0); y < Math.min(first + c.length + 1, y0 + 16); y++) {
                BlockState there = section.getBlockState(lx, y - y0, lz), is = y - first < c.length ? c[y - first] : null;
                if (!there.isAir() && !there.canBeReplaced() && !soft(there)) continue;
                if (is != null) section.setBlockState(lx, y - y0, lz, is, false);
                else if (!there.isAir() && there.getFluidState().isEmpty()) section.setBlockState(lx, y - y0, lz, Masonry.AIR, false);
            }
        }
        for (Standing s : over(x0, z0, x0 + 15, z0 + 15)) s.near().place(section, cx, cy, cz, blockEntities);
    }
    private static boolean soft(BlockState s) { return s.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty(); }

    @Override public int farthest() { return FARTHEST; }

    @Override public void slim(int level, int x0, int z0, int x1, int z1, Slim.Out out) {
        if (level < SLIM_FROM || level > SLIM_TO) return;
        boolean coarse = level > FARTHEST;
        Slim.Out here = s -> { if (s.x() >= x0 && s.x() <= x1 && s.z() >= z0 && s.z() <= z1) out.add(s); };
        // One that leans may stand in the next square.
        int over = 64;
        for (int j = Math.floorDiv(z0 - over, CELL); j <= Math.floorDiv(z1 + over, CELL); j++) for (int i = Math.floorDiv(x0 - over, CELL); i <= Math.floorDiv(x1 + over, CELL); i++)
            for (Standing s : cell(coarse ? distant : cells, coarse ? 2 : 1, i, j))
                if (s.what.x >= x0 - over && s.what.x <= x1 + over && s.what.z >= z0 - over && s.what.z <= z1 + over) s.what.slim(s.base, 1 << level, here);
    }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        // Where both are drawn, voxels are for those that lie on the ground.
        for (Standing s : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) if (level < SLIM_FROM || !s.what.stands()) s.far().far(level, x0, y0, z0, height, out);
    }
}
