package dev.elysium.earth.gen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.earth.WorldFrame;
import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The capitals of the after age's kingdoms, one of each in a world. Each has a seat in the real country
 * (data/capitals.json); the seed picks the place among the strongest heights about it, on the coarse map, clear of towns,
 * highways, castles and all else, and where nobody had been before there were capitals. So far only {@link Almenar} is built.
 *
 * <p>One can also be asked for, to be looked at: -Delysium.earth.capitals=x,z,seed;x,z,seed
 */
public final class EarthCapitals implements Built {
    private static final JsonObject DATA = read();
    /** Levels of the tiles a place is sought on, judged on and shaped on; and the last far level it is drawn at. */
    private static final int ROUGH = 3, COARSE = 2, CLOSE = 1, FARTHEST = 5;
    private static final int WIDE = Almenar.WIDE, TRIES = 90;

    private static JsonObject read() {
        try (var in = new InputStreamReader(EarthCapitals.class.getResourceAsStream("/elysium_earth/capitals.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    /** How strong a height is, on tiles of a level: {@link EarthCastles#strength}. */
    interface Strength { double at(int level, int x, int z); }

    /** The biome of a place by its height, as the country has it: nothing built there is asked. */
    interface Wild { Biome at(int x, int z, double height); }

    private record Seat(int x, int z, long seed) {}
    private final Land land;
    private final Noise noise;
    private final BiFunction<Integer, Integer, Decay> climate;
    private final Strength strength;
    private final EarthCastles.Free free;
    private final EarthCastles.Older older;
    private final Wild wild;
    private final long seed;
    private final int seatX, seatZ, reach;
    private final double strong;
    private final int off;
    private final List<Seat> wanted = new ArrayList<>();
    private final ConcurrentHashMap<Long, List<Seat>> found = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Seat, Ruin> near = new ConcurrentHashMap<>(), afar = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);

    /** @param free whether nothing else has a claim on the ground within so many blocks, castles asked for as many as the data says */
    EarthCapitals(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate, Strength strength, EarthCastles.Free free, EarthCastles.Older older, Wild wild, long seed) {
        this.land = land; this.noise = noise; this.climate = climate; this.strength = strength; this.free = free; this.older = older; this.wild = wild; this.seed = seed;
        JsonObject one = DATA.getAsJsonObject("almenar");
        double[] at = WorldFrame.toBlock(one.getAsJsonArray("seat").get(0).getAsDouble(), one.getAsJsonArray("seat").get(1).getAsDouble());
        seatX = (int) at[0]; seatZ = (int) at[1];
        reach = one.get("reach").getAsInt(); strong = one.get("strong").getAsDouble(); off = one.get("off").getAsInt();
        for (String w : System.getProperty("elysium.earth.capitals", "").split(";")) {
            if (w.isBlank()) continue;
            String[] p = w.trim().split(",");
            wanted.add(new Seat(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Long.parseLong(p[2]) * 0x9E3779B97F4A7C15L));
        }
    }

    static int off() { return DATA.getAsJsonObject("almenar").get("off").getAsInt(); }

    /** Where it stands: a strong height, drawn from many so that worlds differ. */
    private List<Seat> seat() {
        return Squares.of(found, 0L, key -> {
            RandomSource r = RandomSource.create(seed ^ 0x4B494E47444F4DL);
            List<double[]> good = new ArrayList<>();
            for (int n = 0; n < TRIES; n++) {
                double a = r.nextDouble() * 2 * Math.PI, d = (reach - 600) * Math.sqrt(r.nextDouble()), luck = 0.75 + 0.5 * r.nextDouble();
                int x = seatX + (int) (d * Math.cos(a)), z = seatZ + (int) (d * Math.sin(a));
                double best = strength.at(ROUGH, x, z);
                for (int step = 256; step >= 32; step /= 2) for (int k = 0; k < 8; k++) {
                    int nx = x + (int) (step * Math.cos(k * Math.PI / 4)), nz = z + (int) (step * Math.sin(k * Math.PI / 4));
                    double there = strength.at(ROUGH, nx, nz);
                    if (there > best) { best = there; x = nx; z = nz; }
                }
                if (best >= strong && Math.hypot(x - seatX, z - seatZ) < reach) good.add(new double[]{best * luck, x, z});
            }
            good.sort((p, q) -> Double.compare(q[0], p[0]));
            for (double[] g : good) {
                int x = (int) g[1], z = (int) g[2];
                if (strength.at(COARSE, x, z) >= strong && free.at(x, z, WIDE) && !older.at("capitals", x, z, WIDE)) return List.of(new Seat(x, z, seed ^ 0x414C4D454E4152L));
            }
            return List.of();
        });
    }

    private DoubleBinaryOperator ground(int level) {
        return (px, pz) -> {
            Land.Sample s = samples.get();
            land.at(level, px, pz, s);
            return s.ground;
        };
    }

    private Ruin raise(Seat s, boolean close) {
        var made = close ? near : afar;
        Ruin known = made.get(s);
        if (known != null) return known;
        int level = close ? CLOSE : COARSE;
        // The maps first, with no lock held.
        land.fetch(level, s.x - WIDE - 90, s.z - WIDE - 90, s.x + WIDE + 90, s.z + WIDE + 90);
        climate.apply(s.x, s.z);
        Biome here = wild.at(s.x, s.z, ground(level).applyAsDouble(s.x, s.z));
        return made.computeIfAbsent(s, k -> {
            Ruin one = new Almenar(s.x, s.z, s.seed, 0, noise, climate.apply(s.x, s.z), ground(level), here == null ? Map.of() : Mounts.of(here));
            if (close) System.out.println("[capitals] " + s.x + " " + one.base + " " + s.z + " " + one.plan());
            return one;
        });
    }

    private List<Ruin> over(boolean close, long x0, long z0, long x1, long z1, int margin) {
        int w = WIDE + margin;
        List<Ruin> all = null;
        for (Seat s : wanted) if (by(s, x0, z0, x1, z1, w)) (all == null ? all = new ArrayList<>(1) : all).add(raise(s, close));
        // Far from its seat nothing has to be sought.
        if (wanted.isEmpty() && seatX - reach - w <= x1 && seatX + reach + w >= x0 && seatZ - reach - w <= z1 && seatZ + reach + w >= z0)
            for (Seat s : seat()) if (by(s, x0, z0, x1, z1, w)) (all == null ? all = new ArrayList<>(1) : all).add(raise(s, close));
        return all == null ? List.of() : all;
    }
    private static boolean by(Seat s, long x0, long z0, long x1, long z1, int w) { return s.x - w <= x1 && s.x + w >= x0 && s.z - w <= z1 && s.z + w >= z0; }

    /** @param close whether tiles fine enough for all of it are at hand: {@link EarthCastles#close(int)} */
    double level(boolean close, int x, int z, double height) {
        for (Ruin c : over(close, x, z, x, z, 0)) height = c.ground(x, z, height);
        return height;
    }
    boolean within(int x, int z, int margin) {
        for (Ruin c : over(true, x, z, x, z, margin)) if (c.within(x, z, margin)) return true;
        return false;
    }
    BlockState ground(boolean close, int x, int z) {
        for (Ruin c : over(close, x, z, x, z, 0)) {
            BlockState patch = close ? Buried.patch(c.shown(NEW), noise, x, z) : null;
            return patch != null ? patch : c.cover(x, z);
        }
        return null;
    }
    double trees(boolean close, int x, int z) {
        double share = 1;
        for (Ruin c : over(close, x, z, x, z, 0)) share = Math.min(share, c.trees(x, z));
        return share;
    }

    /** A capital never stands where people had been, so all that lies buried in it does too. */
    private static final EarthCastles.Free NEW = (x, z, reach) -> false;
    List<Buried> finds(int x, int z, int reach) { return over(true, x - reach, z - reach, x + reach, z + reach, 0).stream().flatMap(c -> c.uncovered(NEW).stream()).toList(); }

    /** Those in a box, for maps and tests: their middle and floor, and how far they reach. */
    public List<EarthCastles.Spot> spots(int x, int z, int reach) {
        return over(true, x - reach, z - reach, x + reach, z + reach, 0).stream().map(c -> new EarthCastles.Spot(c.getClass().getSimpleName(), c.x, c.base, c.z, c.wide)).toList();
    }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (Ruin c : over(true, x, z, x, z, 0)) top = Math.max(top, c.roof(x, z));
        return top;
    }
    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (Ruin c : over(x1 - x0 + 1 < 16 << 2 * (CLOSE + 1), x0, z0, x1, z1, 0)) top = Math.max(top, c.summit(x0, z0, x1, z1));
        return top;
    }
    @Override public boolean covers(int x, int z) {
        for (Ruin c : over(true, x, z, x, z, 0)) if (c.covers(x, z)) return true;
        return false;
    }
    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (Ruin c : over(true, cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15, 0)) {
            c.place(section, cx, cy, cz, blockEntities);
            Buried.spread(c.floors(NEW), noise, section, cx, cy, cz);
            Buried.lay(c.uncovered(NEW), noise, section, cx, cy, cz, blockEntities);
            c.beings(cx, cy, cz, entities);
        }
    }
    @Override public int farthest() { return FARTHEST; }
    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        for (Ruin c : over(EarthCastles.close(level / 2), x0, z0, x0 + wide - 1, z0 + wide - 1, 0)) c.far(level, x0, y0, z0, height, out);
    }
}
