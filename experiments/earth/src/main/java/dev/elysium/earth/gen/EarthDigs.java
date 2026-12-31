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
 * Where the buried houses ({@link Dig}) of a world are: a few in the country about each castle, and now and then one by
 * itself (data/digs.json). They lie on fairly level, dry ground that nothing else has a claim on, and never where people
 * had been before the world had any.
 *
 * <p>One can also be asked for, to be looked at: -Delysium.earth.digs=x,z,seed;x,z,seed,open     "open" draws one as if
 * dug out to its floor
 */
public final class EarthDigs implements Built {
    private static final JsonObject DATA = read();
    private static final int APART = DATA.get("apart").getAsInt(), NEAR = DATA.get("near").getAsInt();
    private static final double SHARE = DATA.get("share").getAsDouble(), LONELY = DATA.get("lonely").getAsDouble(), FLAT = DATA.get("flat").getAsDouble();
    /** Half the width of the ground looked at, and the tile levels to judge it by. */
    private static final int GROUND = 18, ROUGH = 3, FINE = 1, TRIES = 16, REGION = 512, FARTHEST = 1;

    private static JsonObject read() {
        try (var in = new InputStreamReader(EarthDigs.class.getResourceAsStream("/elysium_earth/digs.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    private final Land land;
    private final Noise noise;
    private final BiFunction<Integer, Integer, Decay> climate;
    /** Whether nothing else has a claim on a place, whether a castle stands within so many blocks, and whether people knew the place before. */
    private final EarthCastles.Free free, seated, known;
    private final long seed;
    private record Wanted(int x, int z, long seed, boolean open) {}
    private final List<Wanted> wanted = new ArrayList<>();
    private volatile List<Dig> asked;
    private final ConcurrentHashMap<Long, List<Dig>> squares = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private record Region(int i, int j, List<Dig> digs) {}
    private final ThreadLocal<Region> last = new ThreadLocal<>();

    EarthDigs(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate, EarthCastles.Free free, EarthCastles.Free seated, EarthCastles.Free known, long seed) {
        this.land = land; this.noise = noise; this.climate = climate; this.free = free; this.seated = seated; this.known = known; this.seed = seed;
        for (String one : System.getProperty("elysium.earth.digs", "").split(";")) {
            if (one.isBlank()) continue;
            String[] w = one.trim().split(",");
            wanted.add(new Wanted(Integer.parseInt(w[0]), Integer.parseInt(w[1]), Long.parseLong(w[2]) * 0x9E3779B97F4A7C15L, w.length > 3 && w[3].equals("open")));
        }
    }

    private Dig dig(int x, int z, long seed, boolean open) {
        Dig dig = new Dig(x, z, seed, open, noise, climate.apply(x, z), this::height);
        System.out.println("[digs] " + x + " " + z + " ground " + dig.base + " " + dig.plan());
        return dig;
    }

    private List<Dig> asked() {
        List<Dig> made = asked;
        if (made != null) return made;
        synchronized (this) { return asked != null ? asked : (asked = wanted.stream().map(w -> dig(w.x, w.z, w.seed, w.open)).toList()); }
    }

    private double height(double px, double pz) { Land.Sample s = samples.get(); land.at(0, px, pz, s); return s.ground; }

    /** Whether the ground is dry, and level enough that the rooms lie at one depth. */
    private boolean lies(int level, int x, int z, double most) {
        Land.Sample s = samples.get();
        double low = 1e9, high = -1e9;
        for (int k = 0; k < 25; k++) {
            land.at(level, x + (k % 5 - 2) * GROUND / 2, z + (k / 5 - 2) * GROUND / 2, s);
            // A creek could run between two samples.
            if (!Double.isNaN(s.water) || s.bank < GROUND / 2 + 3) return false;
            low = Math.min(low, s.ground); high = Math.max(high, s.ground);
        }
        return high - low <= most && low > land.sea + 6;
    }

    private List<Dig> square(int i, int j) {
        return Squares.of(squares, (long) i << 32 | j & 0xFFFFFFFFL, key -> {
            RandomSource r = RandomSource.create(seed ^ HashCommon.mix(key * 0x9E3779B97F4A7C15L + 0x44494753L));
            double roll = r.nextDouble();
            if (roll >= SHARE) return List.of();
            boolean lonely = roll < LONELY;
            int margin = APART / 10, size = APART - 2 * margin;
            for (int n = 0; n < TRIES; n++) {
                int x = i * APART + margin + r.nextInt(size), z = j * APART + margin + r.nextInt(size);
                long own = r.nextLong();
                // The cheap questions first: most of the country is far from any castle.
                if (!lonely && !seated.at(x, z, NEAR)) continue;
                if (!lies(ROUGH, x, z, 2 * FLAT) || !lies(FINE, x, z, FLAT) || known.at(x, z, Dig.WIDE + 64) || !free.at(x, z, Dig.WIDE)) continue;
                return List.of(dig(x, z, own, false));
            }
            return List.of();
        });
    }

    private static boolean by(Dig d, long x0, long z0, long x1, long z1, int w) { return d.x - w <= x1 && d.x + w >= x0 && d.z - w <= z1 && d.z + w >= z0; }

    private List<Dig> near(long x0, long z0, long x1, long z1, int margin) {
        int w = Dig.WIDE + margin;
        List<Dig> found = null;
        for (Dig d : asked()) if (by(d, x0, z0, x1, z1, w)) (found == null ? found = new ArrayList<>(1) : found).add(d);
        for (long j = Math.floorDiv(z0 - w, APART); j <= Math.floorDiv(z1 + w, APART); j++)
            for (long i = Math.floorDiv(x0 - w, APART); i <= Math.floorDiv(x1 + w, APART); i++)
                for (Dig d : square((int) i, (int) j)) if (by(d, x0, z0, x1, z1, w)) (found == null ? found = new ArrayList<>(1) : found).add(d);
        return found == null ? List.of() : found;
    }

    /** Digs that may reach a column: terrain asks for neighbouring columns in turn. */
    private List<Dig> over(int x0, int z0, int x1, int z1) {
        int i = Math.floorDiv(x0, REGION), j = Math.floorDiv(z0, REGION);
        if (i != Math.floorDiv(x1, REGION) || j != Math.floorDiv(z1, REGION)) return near(x0, z0, x1, z1, 0);
        Region at = last.get();
        if (at == null || at.i != i || at.j != j) last.set(at = new Region(i, j, near((long) i * REGION, (long) j * REGION, (i + 1L) * REGION - 1, (j + 1L) * REGION - 1, 0)));
        if (at.digs.isEmpty()) return at.digs;
        return at.digs.stream().filter(d -> by(d, x0, z0, x1, z1, Dig.WIDE)).toList();
    }

    /** A buried house, for tests and maps. */
    public record Place(int x, int y, int z, String plan) {}
    public List<Place> about(int x, int z, int reach) { return near(x, z, x, z, reach).stream().map(d -> new Place(d.x, d.base, d.z, d.plan())).toList(); }

    /** Everything to be brushed out at the houses about a place, for tests. */
    public List<Buried> finds(int x, int z, int reach) { return near(x, z, x, z, reach).stream().flatMap(d -> d.finds().stream()).toList(); }

    double level(int x, int z, double height) { for (Dig d : over(x, z, x, z)) height = d.ground(x, z, height); return height; }
    boolean within(int x, int z, int margin) { return !near(x, z, x, z, margin).isEmpty(); }
    double trees(int x, int z) { double share = 1; for (Dig d : over(x, z, x, z)) share = Math.min(share, d.trees(x, z)); return share; }
    BlockState ground(int x, int z) {
        for (Dig d : over(x, z, x, z)) { BlockState state = d.cover(x, z); if (state != null) return state; }
        return null;
    }

    @Override public int skyTop(int x, int z) { int top = NOTHING; for (Dig d : over(x, z, x, z)) top = Math.max(top, d.roof(x, z)); return top; }
    @Override public int top(int x0, int z0, int x1, int z1) { int top = NOTHING; for (Dig d : over(x0, z0, x1, z1)) top = Math.max(top, d.summit()); return top; }
    @Override public boolean covers(int x, int z) { for (Dig d : over(x, z, x, z)) if (d.covers(x, z)) return true; return false; }
    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (Dig d : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) d.place(section, cx, cy, cz, blockEntities);
    }
    @Override public int farthest() { return FARTHEST; }
    /** Nothing of it stands high enough to be seen far off; the pale lines come with the ground. */
    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {}
}
