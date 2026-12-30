package dev.elysium.earth.gen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.HashCommon;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Where the {@link OldTower}s of a world are: on the highest ground about, as radio towers have always been, so whoever wants
 * one looks for the hill it must be on (data/masts.json). Without the walkie-talkie mod there are none.
 *
 * <p>None stands where players had been before there were towers: land that was visited stays as it was.
 *
 * <p>One can also be asked for, to be looked at: -Delysium.earth.masts=x,z,seed;x,z,seed
 */
public final class EarthMasts implements Built {
    private static final JsonObject DATA = read();
    private static final int APART = DATA.get("apart").getAsInt();
    private static final double SHARE = DATA.get("share").getAsDouble(), FLAT = DATA.get("flat").getAsDouble();
    /** The tile levels to find a hill on and to judge its top by; the last far level towers are drawn at. */
    static final int ROUGH = 3, COARSE = 1;
    private static final int TRIES = 14, CLOSER = 6, REGION = 512, FARTHEST = 3;
    /** Blocks from a castle within which its village, fields and lanes may lie. */
    private static final int DOMAIN = 1200;

    private static JsonObject read() {
        try (var in = new InputStreamReader(EarthMasts.class.getResourceAsStream("/elysium_earth/masts.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }
    static int most(String of) { return DATA.getAsJsonArray(of).get(1).getAsInt(); }
    static int least(String of) { return DATA.getAsJsonArray(of).get(0).getAsInt(); }

    /** Whether a cube column was visited while another edition made the land. */
    interface Visited { boolean at(int cx, int cz); }

    private final Land land;
    private final Noise noise;
    private final BiFunction<Integer, Integer, Decay> climate;
    private final EarthCourts.Free free;
    private final Visited visited;
    private final IntBinaryOperator surface;
    private final long seed;
    private final List<String[]> wanted = new ArrayList<>();
    private volatile List<OldTower> asked;
    private final ConcurrentHashMap<Long, List<OldTower>> squares = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private record Region(int i, int j, List<OldTower> towers) {}
    private final ThreadLocal<Region> last = new ThreadLocal<>();
    private final boolean radio = OldTower.known();

    EarthMasts(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate, EarthCourts.Free free, Visited visited, IntBinaryOperator surface, long seed) {
        this.land = land; this.noise = noise; this.climate = climate; this.free = free; this.visited = visited; this.surface = surface; this.seed = seed;
        for (String one : System.getProperty("elysium.earth.masts", "").split(";")) if (!one.isBlank()) wanted.add(one.trim().split(","));
    }

    /** How far a place stands over the land for two kilometres about it, on the whole; far below zero in water. */
    private double stands(int level, int x, int z) {
        Land.Sample s = samples.get();
        land.at(level, x, z, s);
        if (!Double.isNaN(s.water)) return -1e6;
        double top = s.ground, about = 0;
        for (int k = 0; k < 12; k++) {
            double a = k * Math.PI / 6, d = k % 2 == 0 ? 900 : 2100;
            land.at(ROUGH, x + d * Math.cos(a), z + d * Math.sin(a), s);
            about += Math.max(s.ground, Double.isNaN(s.water) ? -1e6 : s.water) / 12;
        }
        return top - about;
    }

    /** The middle height of the ground under a tower's legs, or null where it is too steep or wet. */
    private Integer lie(int x, int z) {
        Land.Sample s = samples.get();
        double[] h = new double[17];
        for (int k = 0; k < h.length; k++) {
            double a = k * Math.PI / 4, d = k == 16 ? 0 : k < 8 ? 6 : 12;
            land.at(COARSE, x + d * Math.cos(a), z + d * Math.sin(a), s);
            if (!Double.isNaN(s.water) || s.bank < 8) return null;
            h[k] = s.ground;
        }
        java.util.Arrays.sort(h);
        return h[15] - h[1] > FLAT || h[0] < land.sea + 4 ? null : (int) Math.round(h[8]);
    }

    private boolean touched(int x, int z) {
        int w = OldTower.WIDE;
        for (int cz = z - w >> 4; cz <= z + w >> 4; cz++) for (int cx = x - w >> 4; cx <= x + w >> 4; cx++) if (visited.at(cx, cz)) return true;
        return false;
    }

    private List<OldTower> square(int i, int j) {
        return Squares.of(squares, (long) i << 32 | j & 0xFFFFFFFFL, key -> {
            RandomSource r = RandomSource.create(seed ^ HashCommon.mix(key * 0x9E3779B97F4A7C15L + 0x4D415354L));
            if (r.nextDouble() >= SHARE) return List.of();
            int margin = APART / 8, size = APART - 2 * margin;
            List<double[]> hills = new ArrayList<>();
            for (int n = 0; n < TRIES; n++) {
                int x = i * APART + margin + r.nextInt(size), z = j * APART + margin + r.nextInt(size);
                double best = stands(ROUGH, x, z);
                // Uphill on the coarse map, which costs few tiles.
                for (int step = 1024; step >= 64; step /= 2) for (int k = 0; k < 8; k++) {
                    int nx = x + (int) (step * Math.cos(k * Math.PI / 4)), nz = z + (int) (step * Math.sin(k * Math.PI / 4));
                    double there = stands(ROUGH, nx, nz);
                    if (there > best) { best = there; x = nx; z = nz; }
                }
                if (best > -1e5) hills.add(new double[]{best, x, z});
            }
            hills.sort((a, b) -> Double.compare(b[0], a[0]));
            long own = r.nextLong();
            for (double[] hill : hills.subList(0, Math.min(CLOSER, hills.size()))) {
                // The highest spot by its top with room for the legs.
                int[] at = null;
                double best = -1e9;
                for (int n = 0; n < 48; n++) {
                    double a = n * 2.399963, d = 26 * Math.sqrt(n);
                    int x = (int) (hill[1] + d * Math.cos(a)), z = (int) (hill[2] + d * Math.sin(a));
                    Integer base = lie(x, z);
                    if (base != null && base > best) { best = base; at = new int[]{x, z, base}; }
                }
                if (at == null || !free.at(at[0], at[1], DOMAIN)) continue;
                // Not moved to the next hill: a later edition, for which this one is visited land, must not raise a second.
                return touched(at[0], at[1]) ? List.of() : List.of(raise(at[0], at[1], at[2], own));
            }
            return List.of();
        });
    }

    private OldTower raise(int x, int z, int base, long seed) {
        OldTower tower = new OldTower(x, z, base, seed, noise, climate.apply(x, z), surface);
        System.out.println("[masts] " + x + " " + base + " " + z + " " + tower.plan());
        return tower;
    }

    private List<OldTower> asked() {
        List<OldTower> known = asked;
        if (known != null) return known;
        synchronized (this) {
            if (asked != null) return asked;
            List<OldTower> made = new ArrayList<>();
            for (String[] w : wanted) {
                int x = Integer.parseInt(w[0]), z = Integer.parseInt(w[1]);
                Land.Sample at = samples.get();
                land.at(COARSE, x, z, at);
                made.add(raise(x, z, (int) Math.round(at.ground), Long.parseLong(w[2]) * 0x9E3779B97F4A7C15L));
            }
            return asked = List.copyOf(made);
        }
    }

    private List<OldTower> near(long x0, long z0, long x1, long z1, int margin) {
        if (!radio) return List.of();
        List<OldTower> found = null;
        for (OldTower c : asked()) if (by(c, x0, z0, x1, z1, margin)) (found == null ? found = new ArrayList<>(1) : found).add(c);
        for (long j = Math.floorDiv(z0 - margin, APART); j <= Math.floorDiv(z1 + margin, APART); j++)
            for (long i = Math.floorDiv(x0 - margin, APART); i <= Math.floorDiv(x1 + margin, APART); i++)
                for (OldTower c : square((int) i, (int) j)) if (by(c, x0, z0, x1, z1, margin)) (found == null ? found = new ArrayList<>(1) : found).add(c);
        return found == null ? List.of() : found;
    }
    private static boolean by(OldTower c, long x0, long z0, long x1, long z1, int w) { return c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0; }

    /** The transmitters of the towers in a box: for tests and maps. */
    public List<BlockPos> about(int x0, int z0, int x1, int z1) { return near(x0, z0, x1, z1, 0).stream().map(OldTower::works).toList(); }
    /** Which segments of the mast over a transmitter are missing, up to the last that stands. */
    public List<BlockPos> gaps(BlockPos works) { return near(works.getX(), works.getZ(), works.getX(), works.getZ(), 0).stream().flatMap(t -> t.gaps().stream()).toList(); }

    /** Towers that may reach a column: terrain asks for neighbouring columns in turn. */
    private List<OldTower> here(int x, int z) {
        int i = Math.floorDiv(x, REGION), j = Math.floorDiv(z, REGION);
        Region known = last.get();
        if (known == null || known.i != i || known.j != j)
            last.set(known = new Region(i, j, near((long) i * REGION, (long) j * REGION, (i + 1L) * REGION - 1, (j + 1L) * REGION - 1, OldTower.WIDE + 4)));
        return known.towers;
    }

    private List<OldTower> over(int x0, int z0, int x1, int z1) {
        List<OldTower> close = x1 - x0 < REGION && Math.floorDiv(x0, REGION) == Math.floorDiv(x1, REGION) && Math.floorDiv(z0, REGION) == Math.floorDiv(z1, REGION)
                ? here(x0, z0) : near(x0, z0, x1, z1, OldTower.WIDE);
        if (close.isEmpty()) return close;
        return close.stream().filter(c -> by(c, x0, z0, x1, z1, OldTower.WIDE)).toList();
    }

    double level(int x, int z, double height) {
        for (OldTower c : over(x, z, x, z)) height = c.ground(x, z, height);
        return height;
    }

    boolean within(int x, int z, int margin) { return !near(x, z, x, z, margin).isEmpty(); }

    BlockState ground(int x, int z) {
        for (OldTower c : over(x, z, x, z)) {
            BlockState state = c.cover(x, z);
            if (state != null) return state;
        }
        return null;
    }

    double trees(int x, int z) {
        double share = 1;
        for (OldTower c : over(x, z, x, z)) share = Math.min(share, c.trees(x, z));
        return share;
    }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (OldTower c : over(x, z, x, z)) top = Math.max(top, c.roof(x, z));
        return top;
    }

    /** Known without building one. */
    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (OldTower c : over(x0, z0, x1, z1)) top = Math.max(top, c.top());
        return top;
    }

    @Override public boolean covers(int x, int z) {
        for (OldTower c : over(x, z, x, z)) if (c.covers(x, z)) return true;
        return false;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (OldTower c : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) c.place(section, cx, cy, cz, blockEntities);
    }

    @Override public int farthest() { return FARTHEST; }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        for (OldTower c : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) c.far(level, x0, y0, z0, height, out);
    }
}
