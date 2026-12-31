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
 * Where the {@link SunkenCourt}s of a world are: far apart, on broad flat ground away from towns, highways and whatever
 * else is built, so that nothing shows of one until a traveller comes to its edge (data/courts.json). Which squares of the
 * country have one, and where in them, follows from the seed and the coarse map, whatever was generated first.
 *
 * <p>One can also be asked for, to be looked at: -Delysium.earth.courts=x,z,seed;x,z,seed
 */
final class EarthCourts implements Built {
    private static final JsonObject DATA = read();
    private static final int APART = DATA.get("apart").getAsInt();
    private static final double SHARE = DATA.get("share").getAsDouble(), FLAT = DATA.get("flat").getAsDouble();
    /** The widest a court gets, out to the foot of the land about it; and pixels of this tile level tell how flat it is. */
    static final int COARSE = 2;
    private static final int GROUND = 150, ROUGH = 3, TRIES = 24;
    /** The far view draws a court's stonework only this near: beyond it the hole and its terraces are in the land itself. */
    private static final int FARTHEST = 2;

    private static JsonObject read() {
        try (var in = new InputStreamReader(EarthCourts.class.getResourceAsStream("/elysium_earth/courts.json"), StandardCharsets.UTF_8)) {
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
    /** Whether people knew a place before anything lay buried in it. */
    private final Free known;
    private final ConcurrentHashMap<SunkenCourt, List<Buried>> finds = new ConcurrentHashMap<>();
    private final long seed;
    private final List<SunkenCourt> asked = new ArrayList<>();
    private final List<long[]> wanted = new ArrayList<>();
    private final ConcurrentHashMap<Long, List<SunkenCourt>> squares = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private record Region(int i, int j, List<SunkenCourt> courts) {}
    private final ThreadLocal<Region> last = new ThreadLocal<>();
    private static final int REGION = 512;
    private volatile boolean dugAsked;

    EarthCourts(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate, Free free, Free known, long seed) {
        this.land = land; this.noise = noise; this.climate = climate; this.free = free; this.known = known; this.seed = seed;
        for (String one : System.getProperty("elysium.earth.courts", "").split(";")) {
            if (one.isBlank()) continue;
            String[] p = one.trim().split(",");
            wanted.add(new long[]{Long.parseLong(p[0]), Long.parseLong(p[1]), Long.parseLong(p[2])});
        }
    }

    /** The middle height of the land about, how far the land strays from it, and whether any of it is water. */
    private record Lie(int base, double rough, boolean wet) {}

    private Lie lie(int level, int x, int z) {
        Land.Sample s = samples.get();
        double[] h = new double[49];
        boolean wet = false;
        for (int k = 0; k < h.length; k++) {
            land.at(level, x + (k % 7 - 3) * GROUND / 3, z + (k / 7 - 3) * GROUND / 3, s);
            wet |= !Double.isNaN(s.water);
            h[k] = s.ground;
        }
        java.util.Arrays.sort(h);
        // A hillock or a gully at one side does not matter; a slope or a valley does.
        return new Lie((int) Math.round(h[24]), Math.max(h[44] - h[24], h[24] - h[4]), wet);
    }

    private SunkenCourt dig(int x, int z, int base, long seed) {
        SunkenCourt court = new SunkenCourt(x, z, base, seed, noise, climate.apply(x, z));
        System.out.println("[courts] " + x + " " + z + " rim " + base + " depth " + court.depth + " " + court.focus + " " + court.plan());
        return court;
    }

    /** The court of a square of the country, if it has one. */
    private List<SunkenCourt> square(int i, int j) {
        return Squares.of(squares, (long) i << 32 | j & 0xFFFFFFFFL, key -> {
            RandomSource r = RandomSource.create(seed ^ HashCommon.mix(key * 0x9E3779B97F4A7C15L + 0x434F5552L));
            if (r.nextDouble() >= SHARE) return List.of();
            // Keeping off the square's edges keeps neighbours apart.
            int margin = APART / 6;
            for (int n = 0; n < TRIES; n++) {
                int x = i * APART + margin + r.nextInt(APART - 2 * margin), z = j * APART + margin + r.nextInt(APART - 2 * margin);
                // A glance at the coarse map first, which costs few tiles; then a closer look.
                Lie lie = lie(ROUGH, x, z);
                if (lie.wet || lie.rough > FLAT) continue;
                lie = lie(COARSE, x, z);
                // Deep enough above the sea that its floor is not far under it.
                if (lie.wet || lie.rough > FLAT || lie.base < land.sea + 20 || !free.at(x, z, GROUND)) continue;
                return List.of(dig(x, z, lie.base, r.nextLong()));
            }
            return List.of();
        });
    }

    private List<SunkenCourt> asked() {
        if (dugAsked) return asked;
        synchronized (this) {
            if (!dugAsked) for (long[] w : wanted) asked.add(dig((int) w[0], (int) w[1], lie(COARSE, (int) w[0], (int) w[1]).base, w[2] * 0x9E3779B97F4A7C15L));
            dugAsked = true;
        }
        return asked;
    }

    private List<SunkenCourt> near(long x0, long z0, long x1, long z1) {
        int w = SunkenCourt.WIDE + 8;
        List<SunkenCourt> found = null;
        for (SunkenCourt c : asked()) if (c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0) (found == null ? found = new ArrayList<>(1) : found).add(c);
        for (long j = Math.floorDiv(z0 - w, APART); j <= Math.floorDiv(z1 + w, APART); j++)
            for (long i = Math.floorDiv(x0 - w, APART); i <= Math.floorDiv(x1 + w, APART); i++)
                for (SunkenCourt c : square((int) i, (int) j)) if (c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0) (found == null ? found = new ArrayList<>(1) : found).add(c);
        return found == null ? List.of() : found;
    }

    private List<Buried> finds(SunkenCourt court) { return finds.computeIfAbsent(court, c -> known.at(c.x, c.z, SunkenCourt.WIDE) ? List.of() : c.buried()); }

    /** Everything to be brushed out in the courts within so many blocks, for tests. */
    List<Buried> finds(int x, int z, int reach) { return near(x - reach, z - reach, x + reach, z + reach).stream().flatMap(c -> finds(c).stream()).toList(); }

    /** Middles of the courts within so many blocks, for checks. */
    List<int[]> about(int x, int z, int reach) { return near(x - reach, z - reach, x + reach, z + reach).stream().map(c -> new int[]{c.x, c.z}).toList(); }

    /** Courts that may reach a column: terrain asks for neighbouring columns in turn. */
    private List<SunkenCourt> here(int x, int z) {
        int i = Math.floorDiv(x, REGION), j = Math.floorDiv(z, REGION);
        Region known = last.get();
        if (known == null || known.i != i || known.j != j)
            last.set(known = new Region(i, j, near((long) i * REGION, (long) j * REGION, (i + 1L) * REGION - 1, (j + 1L) * REGION - 1)));
        return known.courts;
    }

    private List<SunkenCourt> over(int x0, int z0, int x1, int z1) {
        List<SunkenCourt> close = x1 - x0 < REGION && Math.floorDiv(x0, REGION) == Math.floorDiv(x1, REGION) && Math.floorDiv(z0, REGION) == Math.floorDiv(z1, REGION)
                ? here(x0, z0) : near(x0, z0, x1, z1);
        if (close.isEmpty()) return close;
        int w = SunkenCourt.WIDE;
        return close.stream().filter(c -> c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0).toList();
    }

    double level(int x, int z, double height) {
        for (SunkenCourt c : over(x, z, x, z)) height = c.ground(x, z, height);
        return height;
    }

    /** Whether the land here is the court's own, and dry whatever the map says. */
    boolean dug(int x, int z) {
        for (SunkenCourt c : over(x, z, x, z)) if (c.covers(x, z)) return true;
        return false;
    }

    /** Whether something else built at a place would stand in a court or on its edge. */
    boolean within(int x, int z, int margin) {
        for (SunkenCourt c : near(x, z, x, z)) if (Math.hypot(c.x - x, c.z - z) < GROUND + margin) return true;
        return false;
    }

    BlockState ground(int x, int z, BlockState natural) {
        for (SunkenCourt c : over(x, z, x, z)) {
            BlockState state = Buried.patch(finds(c), noise, x, z);
            if (state == null) state = c.cover(x, z, natural);
            if (state != null) return state;
        }
        return null;
    }

    double trees(int x, int z) {
        double share = 1;
        for (SunkenCourt c : over(x, z, x, z)) share = Math.min(share, c.trees(x, z));
        return share;
    }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (SunkenCourt c : over(x, z, x, z)) top = Math.max(top, c.roof(x, z));
        return top;
    }

    /** Nothing of it stands higher than a tree on its rim, which is known without building it. */
    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (SunkenCourt c : over(x0, z0, x1, z1)) top = Math.max(top, c.base + 24);
        return top;
    }

    @Override public boolean covers(int x, int z) { return dug(x, z); }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (SunkenCourt c : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) {
            c.place(section, cx, cy, cz, blockEntities);
            Buried.lay(finds(c), noise, section, cx, cy, cz, blockEntities);
        }
    }

    @Override public int farthest() { return FARTHEST; }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        for (SunkenCourt c : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) c.far(level, x0, y0, z0, height, out);
    }
}
