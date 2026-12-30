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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Where the {@link OldTower}s of a world are: few, and on the peaks and cliff edges that command the land, as radio towers
 * have always been, so whoever wants one looks for the mountain it must be on. The places come from a survey of the whole
 * continent (data/summits.tsv); the world's seed picks among them (data/masts.json). Without the walkie-talkie mod there are none.
 *
 * <p>None stands where players had been before there were towers: land that was visited stays as it was.
 *
 * <p>One can also be asked for, to be looked at: -Delysium.earth.masts=x,z,seed;x,z,seed
 */
public final class EarthMasts implements Built {
    private static final JsonObject DATA = read();
    private static final int APART = DATA.get("apart").getAsInt();
    private static final double UNEVEN = DATA.get("uneven").getAsDouble();
    /** The tile level to judge a summit by; the last far level towers are drawn at. */
    static final int COARSE = 1;
    private static final int REGION = 512, FARTHEST = 3;
    /** Spots tried on a summit, and how far from its top the last of them is. */
    private static final int SPOTS = 48, STRAY = (int) (18 * Math.sqrt(SPOTS)) + 1;
    /** Blocks from a castle within which its village, fields and lanes may lie. */
    private static final int DOMAIN = 1200;

    private static JsonObject read() {
        try (var in = new InputStreamReader(EarthMasts.class.getResourceAsStream("/elysium_earth/masts.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }
    /** A commanding place: how much land it commands decides how likely a tower is. */
    private record Summit(int x, int z, int commands) {}
    private static final List<Summit> SUMMITS = survey();
    private static List<Summit> survey() {
        List<Summit> all = new ArrayList<>();
        try (var in = new java.io.BufferedReader(new InputStreamReader(EarthMasts.class.getResourceAsStream("/elysium_earth/summits.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (line.startsWith("#")) continue;
                String[] w = line.split("\t");
                all.add(new Summit(Integer.parseInt(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[3])));
            }
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
        return List.copyOf(all);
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
    /** The summits that have a tower, by the square of APART blocks they are in, and the towers by summit once asked for. */
    private final Map<Long, List<Summit>> chosen;
    private final ConcurrentHashMap<Long, List<OldTower>> towers = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private record Region(int i, int j, List<OldTower> towers) {}
    private final ThreadLocal<Region> last = new ThreadLocal<>();
    private final boolean radio = OldTower.known();

    EarthMasts(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate, EarthCourts.Free free, Visited visited, IntBinaryOperator surface, long seed) {
        this.land = land; this.noise = noise; this.climate = climate; this.free = free; this.visited = visited; this.surface = surface; this.seed = seed;
        for (String one : System.getProperty("elysium.earth.masts", "").split(";")) if (!one.isBlank()) wanted.add(one.trim().split(","));
        chosen = radio ? choose(seed) : Map.of();
    }

    private static long square(long x, long z) { return Math.floorDiv(x, (long) APART) << 32 | Math.floorDiv(z, (long) APART) & 0xFFFFFFFFL; }

    /**
     * Each summit draws a number, better ones a higher one on the whole, and has a tower if none within APART blocks drew
     * higher. So every seed has its own towers, never two close together, and no summit needs to know of far ones.
     */
    private static Map<Long, List<Summit>> choose(long seed) {
        Map<Long, List<Summit>> chosen = new HashMap<>();
        Map<Long, List<Summit>> all = new HashMap<>();
        Map<Summit, Double> drew = new HashMap<>();
        for (Summit s : SUMMITS) {
            all.computeIfAbsent(square(s.x, s.z), k -> new ArrayList<>()).add(s);
            drew.put(s, Math.sqrt(s.commands) * (0.6 + 0.4 * random(seed, s).nextDouble()));
        }
        for (Summit s : SUMMITS) {
            boolean first = true;
            for (int k = 0; k < 9 && first; k++) for (Summit o : all.getOrDefault(square(s.x + (k % 3 - 1L) * APART, s.z + (k / 3 - 1L) * APART), List.of()))
                if (o != s && Math.hypot(o.x - (double) s.x, o.z - (double) s.z) < APART && drew.get(o) >= drew.get(s)) { first = false; break; }
            if (first) chosen.computeIfAbsent(square(s.x, s.z), k -> new ArrayList<>()).add(s);
        }
        return chosen;
    }
    /** The summits a seed gives towers, for maps (tools/mast). */
    static List<BlockPos> chosen(long seed) { return choose(seed).values().stream().flatMap(List::stream).map(s -> new BlockPos(s.x, s.commands, s.z)).toList(); }

    private static RandomSource random(long seed, Summit s) { return RandomSource.create(HashCommon.mix(HashCommon.mix((long) s.x << 32 | s.z & 0xFFFFFFFFL) + HashCommon.mix(seed + 0x4D415354L))); }

    /** The height to build at on a spot, or null where it is wet or too steep. */
    private Integer lie(int x, int z) {
        Land.Sample s = samples.get();
        double[] h = new double[17];
        for (int k = 0; k < h.length; k++) {
            double a = k * Math.PI / 4, d = k == 16 ? 0 : k < 8 ? 5 : 10;
            land.at(COARSE, x + d * Math.cos(a), z + d * Math.sin(a), s);
            if (!Double.isNaN(s.water) || s.bank < 8) return null;
            h[k] = s.ground;
        }
        java.util.Arrays.sort(h);
        // On its upper ground: legs reach down a slope, and little of a crag is cut away.
        return h[15] - h[1] > UNEVEN || h[0] < land.sea + 4 ? null : (int) Math.round(h[11]);
    }

    private boolean touched(int x, int z) {
        int w = OldTower.WIDE;
        for (int cz = z - w >> 4; cz <= z + w >> 4; cz++) for (int cx = x - w >> 4; cx <= x + w >> 4; cx++) if (visited.at(cx, cz)) return true;
        return false;
    }

    /** The tower of a chosen summit, on the highest spot of it with room for the legs. */
    private List<OldTower> tower(Summit s) {
        return Squares.of(towers, (long) s.x << 32 | s.z & 0xFFFFFFFFL, key -> {
            RandomSource r = random(seed, s);
            r.nextDouble();
            List<int[]> spots = new ArrayList<>();
            for (int n = 0; n < SPOTS; n++) {
                double a = n * 2.399963, d = 18 * Math.sqrt(n);
                int x = (int) (s.x + d * Math.cos(a)), z = (int) (s.z + d * Math.sin(a));
                Integer base = lie(x, z);
                if (base != null) spots.add(new int[]{x, z, base});
            }
            if (spots.isEmpty()) return List.of();
            int[] at = java.util.Collections.max(spots, java.util.Comparator.comparingInt(c -> c[2]));
            // Not moved to another summit: a later edition, for which this one is visited land, must not raise a second.
            return !free.at(at[0], at[1], DOMAIN) || touched(at[0], at[1]) ? List.of() : List.of(raise(at[0], at[1], at[2], r.nextLong()));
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
                Integer base = lie(x, z);
                if (base == null) { System.out.println("[masts] no room at " + x + " " + z); continue; }
                made.add(raise(x, z, base, Long.parseLong(w[2]) * 0x9E3779B97F4A7C15L));
            }
            return asked = List.copyOf(made);
        }
    }

    private List<OldTower> near(long x0, long z0, long x1, long z1, int margin) {
        if (!radio) return List.of();
        List<OldTower> found = null;
        for (OldTower c : asked()) if (by(c, x0, z0, x1, z1, margin)) (found == null ? found = new ArrayList<>(1) : found).add(c);
        int w = margin + STRAY;
        for (long j = Math.floorDiv(z0 - w, (long) APART); j <= Math.floorDiv(z1 + w, (long) APART); j++)
            for (long i = Math.floorDiv(x0 - w, (long) APART); i <= Math.floorDiv(x1 + w, (long) APART); i++)
                for (Summit s : chosen.getOrDefault(i << 32 | j & 0xFFFFFFFFL, List.of()))
                    if (s.x - w <= x1 && s.x + w >= x0 && s.z - w <= z1 && s.z + w >= z0)
                        for (OldTower c : tower(s)) if (by(c, x0, z0, x1, z1, margin)) (found == null ? found = new ArrayList<>(1) : found).add(c);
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
