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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Where the {@link Castle}s of a world are: far apart, each on the best height a lord could have picked in its square of
 * the country: ground that falls away on every side, with room for a ward on top (data/castles.json). They keep out of
 * towns and off highways and other builds. Which squares have one, and where, follows from the seed and the coarse map.
 *
 * <p>One can also be asked for, to be looked at: -Delysium.earth.castles=x,z,seed;x,z,seed
 */
final class EarthCastles implements Built {
    private static final JsonObject DATA = read();
    private static final int APART = DATA.get("apart").getAsInt();
    private static final double SHARE = DATA.get("share").getAsDouble(), STRONG = DATA.get("strong").getAsDouble(),
            FADED = DATA.getAsJsonArray("gloom").get(0).getAsDouble(), BLACK = DATA.getAsJsonArray("gloom").get(1).getAsDouble();
    /** The widest a castle gets; and tiles of this level tell how strong a place is. */
    private static final int GROUND = Castle.WIDE, COARSE = 2, ROUGH = 3, TRIES = 160;
    /** The far view draws a castle this far out: a landmark, meant to be seen from the next ridge and beyond. */
    private static final int FARTHEST = 5;

    private static JsonObject read() {
        try (var in = new InputStreamReader(EarthCastles.class.getResourceAsStream("/elysium_earth/castles.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    /** Whether nothing else has a claim on the ground within so many blocks of a place. */
    interface Free { boolean at(int x, int z, int reach); }

    private final Land land;
    private final Noise noise;
    private final BiFunction<Integer, Integer, Decay> climate;
    private final Free free;
    private final long seed;
    private final List<Castle> asked = new ArrayList<>();
    private final List<long[]> wanted = new ArrayList<>();
    private final ConcurrentHashMap<Long, List<Castle>> squares = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private record Region(int i, int j, List<Castle> castles) {}
    private final ThreadLocal<Region> last = new ThreadLocal<>();
    private static final int REGION = 512;
    private volatile boolean raisedAsked;

    EarthCastles(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate, Free free, long seed) {
        this.land = land; this.noise = noise; this.climate = climate; this.free = free; this.seed = seed;
        for (String one : System.getProperty("elysium.earth.castles", "").split(";")) {
            if (one.isBlank()) continue;
            String[] p = one.trim().split(",");
            wanted.add(new long[]{Long.parseLong(p[0]), Long.parseLong(p[1]), Long.parseLong(p[2])});
        }
    }

    /**
     * How strong a place is: how far the land falls below it on the whole, and on its worst side, with the ground on top
     * level enough to build on. Below zero where there is water or no room.
     */
    double strength(int level, int x, int z) {
        Land.Sample s = samples.get();
        land.at(level, x, z, s);
        if (!Double.isNaN(s.water)) return -1;
        double top = s.ground, fall = 0, worst = 1e9, steep = 0;
        for (int k = 0; k < 8; k++) {
            double c = Math.cos(k * Math.PI / 4), w = Math.sin(k * Math.PI / 4);
            land.at(level, x + 40 * c, z + 40 * w, s);
            if (!Double.isNaN(s.water)) return -1;
            steep = Math.max(steep, Math.abs(top - s.ground));
            land.at(level, x + 170 * c, z + 170 * w, s);
            double under = Math.min(90, top - s.ground);
            fall += under / 8;
            worst = Math.min(worst, under);
        }
        return steep > 24 ? -1 : fall + 0.8 * Math.min(worst, 20) - 0.7 * steep;
    }

    /** How dark a castle has gone, of any seed. */
    static double gloom(long seed) { return FADED + (BLACK - FADED) * RandomSource.create(seed ^ 0x474C4F4FL).nextDouble(); }

    private Castle raise(int x, int z, long seed) {
        Castle castle = new Castle(x, z, seed, gloom(seed), noise, climate.apply(x, z), (px, pz) -> {
            Land.Sample s = samples.get();
            land.at(1, px, pz, s);
            return s.ground;
        });
        System.out.println("[castles] " + x + " " + castle.base + " " + z + " strength " + (int) strength(COARSE, x, z) + " " + castle.plan());
        return castle;
    }

    /** The castle of a square of the country, if it has one. */
    private List<Castle> square(int i, int j) {
        return squares.computeIfAbsent((long) i << 32 | j & 0xFFFFFFFFL, key -> {
            RandomSource r = RandomSource.create(seed ^ HashCommon.mix(key * 0x9E3779B97F4A7C15L + 0x43415354L));
            if (r.nextDouble() >= SHARE) return List.of();
            // Keeping off the square's edges keeps neighbours apart.
            int margin = APART / 6;
            List<double[]> found = new ArrayList<>();
            for (int n = 0; n < TRIES; n++) {
                int x = i * APART + margin + r.nextInt(APART - 2 * margin), z = j * APART + margin + r.nextInt(APART - 2 * margin);
                // Uphill from there on the coarse map, which costs few tiles: hills are found, not hit.
                double best = strength(ROUGH, x, z);
                for (int step = 256; step >= 32; step /= 2) for (int k = 0; k < 8; k++) {
                    int nx = x + (int) (step * Math.cos(k * Math.PI / 4)), nz = z + (int) (step * Math.sin(k * Math.PI / 4));
                    double there = strength(ROUGH, nx, nz);
                    if (there > best) { best = there; x = nx; z = nz; }
                }
                if (best >= STRONG) found.add(new double[]{best, x, z});
            }
            found.sort((a, b) -> Double.compare(b[0], a[0]));
            for (double[] f : found.subList(0, Math.min(12, found.size()))) {
                int x = (int) f[1], z = (int) f[2];
                if (strength(COARSE, x, z) >= STRONG && free.at(x, z, GROUND)) return List.of(raise(x, z, r.nextLong()));
            }
            return List.of();
        });
    }

    private List<Castle> asked() {
        if (raisedAsked) return asked;
        synchronized (this) {
            if (!raisedAsked) for (long[] w : wanted) asked.add(raise((int) w[0], (int) w[1], w[2] * 0x9E3779B97F4A7C15L));
            raisedAsked = true;
        }
        return asked;
    }

    /** Whether a castle asked for by hand stands where this one would. */
    private boolean replaced(Castle c) {
        for (Castle a : asked()) if (a != c && Math.hypot(a.x - c.x, a.z - c.z) < 2 * GROUND + 16) return true;
        return false;
    }

    private List<Castle> near(long x0, long z0, long x1, long z1) {
        int w = Castle.WIDE + 8;
        List<Castle> found = null;
        for (Castle c : asked()) if (c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0) (found == null ? found = new ArrayList<>(1) : found).add(c);
        for (long j = Math.floorDiv(z0 - w, APART); j <= Math.floorDiv(z1 + w, APART); j++)
            for (long i = Math.floorDiv(x0 - w, APART); i <= Math.floorDiv(x1 + w, APART); i++)
                for (Castle c : square((int) i, (int) j)) if (!replaced(c) && c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0) (found == null ? found = new ArrayList<>(1) : found).add(c);
        return found == null ? List.of() : found;
    }

    /** Middles of the castles within so many blocks, for checks. */
    List<int[]> about(int x, int z, int reach) { return near(x - reach, z - reach, x + reach, z + reach).stream().map(c -> new int[]{c.x, c.z}).toList(); }

    /** Courts that may reach a column: terrain asks for neighbouring columns in turn. */
    private List<Castle> here(int x, int z) {
        int i = Math.floorDiv(x, REGION), j = Math.floorDiv(z, REGION);
        Region known = last.get();
        if (known == null || known.i != i || known.j != j)
            last.set(known = new Region(i, j, near((long) i * REGION, (long) j * REGION, (i + 1L) * REGION - 1, (j + 1L) * REGION - 1)));
        return known.castles;
    }

    private List<Castle> over(int x0, int z0, int x1, int z1) {
        List<Castle> close = x1 - x0 < REGION && Math.floorDiv(x0, REGION) == Math.floorDiv(x1, REGION) && Math.floorDiv(z0, REGION) == Math.floorDiv(z1, REGION)
                ? here(x0, z0) : near(x0, z0, x1, z1);
        if (close.isEmpty()) return close;
        int w = Castle.WIDE;
        return close.stream().filter(c -> c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0).toList();
    }

    double level(int x, int z, double height) {
        for (Castle c : over(x, z, x, z)) height = c.ground(x, z, height);
        return height;
    }

    /** Whether the land here is the castle's own. */
    boolean built(int x, int z) {
        for (Castle c : over(x, z, x, z)) if (c.covers(x, z)) return true;
        return false;
    }

    /** Whether something else built at a place would stand in a castle or under its walls. */
    boolean within(int x, int z, int margin) {
        for (Castle c : near(x, z, x, z)) if (Math.hypot(c.x - x, c.z - z) < GROUND + margin) return true;
        return false;
    }

    BlockState ground(int x, int z) {
        for (Castle c : over(x, z, x, z)) {
            BlockState state = c.cover(x, z);
            if (state != null) return state;
        }
        return null;
    }

    double trees(int x, int z) {
        double share = 1;
        for (Castle c : over(x, z, x, z)) share = Math.min(share, c.trees(x, z));
        return share;
    }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (Castle c : over(x, z, x, z)) top = Math.max(top, c.roof(x, z));
        return top;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (Castle c : over(x0, z0, x1, z1)) top = Math.max(top, c.summit());
        return top;
    }

    @Override public boolean covers(int x, int z) { return built(x, z); }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (Castle c : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) c.place(section, cx, cy, cz, blockEntities);
    }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        if (level > FARTHEST) return;
        int wide = 16 << level;
        for (Castle c : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) c.far(level, x0, y0, z0, height, out);
    }
}
