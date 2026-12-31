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
 * (data/capitals.json); the seed picks the place among the best about it, heights for one, feet of mesas for another and a slope down to the sea for a third, on the coarse map, clear of towns,
 * highways, castles and all else, and where nobody had been before there were capitals. So far {@link Almenar} is built, as a castle
 * alone, and {@link Tinahar}, {@link Mananthal}, {@link Kigume}, {@link Gatsaga}, {@link Pleyamar}, {@link Tealloch}, {@link Umrith}, {@link Battour}, {@link Kuparsaar} and {@link Bielden} with the whole of their cities about them, {@link JarCity}, {@link FlowerCity}, {@link TwinCity}, {@link SaltCity}, {@link FanCity}, {@link HearthCity} and {@link WagonCity}.
 *
 * <p>One can also be asked for, to be looked at: -Delysium.earth.capitals=x,z,seed;x,z,seed,tinahar
 */
public final class EarthCapitals implements Built {
    private static final JsonObject DATA = read();
    /** Levels of the tiles a place is sought on, judged on and shaped on; and the last far level it is drawn at. */
    private static final int ROUGH = 3, COARSE = 2, CLOSE = 1, FARTHEST = 5;
    private static final int WIDE = City.WIDE;
    /** How far one reaches. */
    private static int wide(String of) { return of.equals("almenar") ? Almenar.WIDE : City.WIDE; }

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

    private record Seat(int x, int z, long seed, String of) {}
    /** One kingdom's: about where, how far from there at most, on what kind of place and how good, how far from castles, and how many places are tried. */
    private record Realm(String of, int x, int z, int reach, String on, double strong, int off, int tries, double room, long salt) {}
    private final Land land;
    private final Noise noise;
    private final BiFunction<Integer, Integer, Decay> climate;
    private final Strength strength;
    private final EarthCastles.Free free, apart;
    private final EarthCastles.Older older;
    private final Wild wild;
    private final long seed;
    private final List<Realm> realms = new ArrayList<>();
    private final List<Seat> wanted = new ArrayList<>();
    private final ConcurrentHashMap<Long, List<Seat>> found = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Seat, Ruin> near = new ConcurrentHashMap<>(), afar = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);

    /** @param free whether nothing else has a claim on the ground within so many blocks  @param apart whether no castle has a seat within so many */
    EarthCapitals(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate, Strength strength, EarthCastles.Free free, EarthCastles.Free apart, EarthCastles.Older older, Wild wild, long seed) {
        this.land = land; this.noise = noise; this.climate = climate; this.strength = strength; this.free = free; this.apart = apart; this.older = older; this.wild = wild; this.seed = seed;
        for (String of : DATA.keySet()) {
            if (!(DATA.get(of) instanceof JsonObject one)) continue;
            double[] at = WorldFrame.toBlock(one.getAsJsonArray("seat").get(0).getAsDouble(), one.getAsJsonArray("seat").get(1).getAsDouble());
            // The first keeps the numbers it was drawn with before there were others.
            long salt = of.equals("almenar") ? 0 : of.hashCode() * 0x9E3779B97F4A7C15L;
            realms.add(new Realm(of, (int) at[0], (int) at[1], one.get("reach").getAsInt(), one.get("on").getAsString(), one.get("strong").getAsDouble(), one.get("off").getAsInt(), one.get("tries").getAsInt(), one.has("room") ? one.get("room").getAsDouble() : 0, salt));
        }
        for (String w : System.getProperty("elysium.earth.capitals", "").split(";")) {
            if (w.isBlank()) continue;
            String[] p = w.trim().split(",");
            wanted.add(new Seat(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Long.parseLong(p[2]) * 0x9E3779B97F4A7C15L, p.length > 3 ? p[3] : "almenar"));
        }
    }


    /** Where a kingdom's stands: a good place, drawn from many so that worlds differ. */
    private List<Seat> seat(Realm m) {
        return Squares.of(found, (long) realms.indexOf(m), key -> {
            RandomSource r = RandomSource.create(seed ^ 0x4B494E47444F4DL ^ m.salt);
            List<double[]> good = new ArrayList<>();
            for (int n = 0; n < m.tries; n++) {
                double a = r.nextDouble() * 2 * Math.PI, d = (m.reach - 600) * Math.sqrt(r.nextDouble()), luck = 0.75 + 0.5 * r.nextDouble();
                int x = m.x + (int) (d * Math.cos(a)), z = m.z + (int) (d * Math.sin(a));
                double best = worth(m, ROUGH, x, z);
                for (int step = 256; step >= 32; step /= 2) for (int k = 0; k < 8; k++) {
                    int nx = x + (int) (step * Math.cos(k * Math.PI / 4)), nz = z + (int) (step * Math.sin(k * Math.PI / 4));
                    double there = worth(m, ROUGH, nx, nz);
                    if (there > best) { best = there; x = nx; z = nz; }
                }
                if (best >= m.strong && Math.hypot(x - m.x, z - m.z) < m.reach) good.add(new double[]{best * luck, x, z});
            }
            good.sort((p, q) -> Double.compare(q[0], p[0]));
            for (double[] g : good) {
                int x = (int) g[1], z = (int) g[2];
                if (worth(m, COARSE, x, z) >= m.strong && room(m, x, z) && free.at(x, z, wide(m.of)) && apart.at(x, z, m.off) && !older.at(m.room > 0 ? "cities" : "capitals", x, z, wide(m.of))) return List.of(new Seat(x, z, seed ^ 0x414C4D454E4152L ^ m.salt, m.of));
            }
            return List.of();
        });
    }

    /** Whether a city has room there: easy, dry ground, for so many blocks from the middle on the whole. */
    private boolean room(Realm m, int x, int z) {
        if (m.room == 0) return true;
        Land.Sample s = samples.get();
        if (m.on.equals("shore")) return bay(COARSE, x, z)[0] >= m.strong && slope(m, x, z, bay(COARSE, x, z)[1]);
        if (m.on.equals("river") || m.on.equals("lake") || m.on.equals("haven")) return bank(COARSE, x, z)[0] >= m.strong && slope(m, x, z, bank(COARSE, x, z)[1]);
        land.at(COARSE, x, z, s);
        double here = s.ground, all = 0;
        for (int k = 0; k < 24; k++) {
            double c = Math.cos(k * Math.PI / 12), w = Math.sin(k * Math.PI / 12), last = here, d = 0;
            boolean open = true;
            for (int e = 25; e <= 325; e += 25) {
                land.at(COARSE, x + e * c, z + e * w, s);
                if (!Double.isNaN(s.water)) return false;
                open &= e <= 75 || Math.abs(s.ground - last) < 13 && Math.abs(s.ground - here) < 34;
                if (open) d = e;
                last = s.ground;
            }
            all += d / 24;
        }
        return all >= m.room;
    }

    /** The same for one by the sea, whose hill may be steeper: dry ground on the whole of the side away from the water. */
    private boolean slope(Realm m, int x, int z, double sea) {
        Land.Sample s = samples.get();
        land.at(COARSE, x, z, s);
        double here = s.ground, all = 0;
        for (int k = -8; k <= 8; k++) {
            double c = Math.cos(sea + Math.PI + k * 0.15), w = Math.sin(sea + Math.PI + k * 0.15), last = here;
            for (int e = 20; e <= 300; e += 20) {
                land.at(COARSE, x + e * c, z + e * w, s);
                if (!Double.isNaN(s.water) || Math.abs(s.ground - last) > 15 || Math.abs(s.ground - here) > 120) break;
                last = s.ground;
                all += 20 / 17.0;
            }
        }
        return all >= m.room;
    }

    private double worth(Realm m, int level, int x, int z) { return switch (m.on) { case "foot" -> foot(level, x, z); case "shore" -> bay(level, x, z)[0]; case "river" -> bank(level, x, z)[0]; case "lake", "haven" -> { double[] b = bank(level, x, z); yield b[0] < 0 || m.on.equals("haven") && !salt(level, x, z, b[1]) ? -1 : b[0] - 2 * Math.max(0, b[2] - 6); } default -> strength.at(level, x, z); }; }

    /**
     * How good a place is that looks down on open water: how far the land rises behind it, less how uneven that is. The water has to
     * begin between 50 and 130 blocks away and go on for a kilometer. With it the way to the water; below zero where there is none.
     */
    double[] bay(int level, int x, int z) {
        Land.Sample s = samples.get();
        double[] none = {-1, 0};
        land.at(level, x, z, s);
        if (!Double.isNaN(s.water)) return none;
        double here = s.ground, best = -1, way = 0;
        for (int k = 0; k < 16; k++) {
            double c = Math.cos(k * Math.PI / 8), w = Math.sin(k * Math.PI / 8), rise = 0, uneven = 0, level0 = Double.NaN;
            land.at(level, x + 50 * c, z + 50 * w, s);
            if (!Double.isNaN(s.water)) continue;
            boolean open = true;
            for (int d : new int[]{130, 180, 260, 400, 650, 1000}) {
                land.at(level, x + d * c, z + d * w, s);
                open &= !Double.isNaN(s.water) && (Double.isNaN(level0) || Math.abs(s.water - level0) < 0.5);
                level0 = s.water;
                if (!open) break;
            }
            // The sea or a bay of it, and no lake.
            if (!open || level0 > 20 || here < level0 + 5) continue;
            double last = here;
            for (int d = 40; d <= 240 && open; d += 40) {
                land.at(level, x - d * c, z - d * w, s);
                open = Double.isNaN(s.water);
                uneven = Math.max(uneven, Math.max(0, last - s.ground) + Math.max(0, s.ground - last - 24));
                last = s.ground;
                rise = Math.max(rise, Math.min(70, s.ground - here));
            }
            // And dry to either hand.
            for (int side = -1; side <= 1 && open; side += 2) { land.at(level, x - side * 150 * w - 60 * c, z + side * 150 * c - 60 * w, s); open = Double.isNaN(s.water); }
            if (open && rise - 2 * uneven > best) { best = rise - 2 * uneven; way = k * Math.PI / 8; }
        }
        return new double[]{best, way};
    }

    /**
     * How good a place is on the flat bank of a great river, which has to begin between 90 and 150 blocks away and be 150 across: the
     * flatter behind it the better. With it the way to the water, and how
     * high over it the place lies; below zero where there is none.
     */
    double[] bank(int level, int x, int z) {
        Land.Sample s = samples.get();
        double[] none = {-1, 0, 0};
        land.at(level, x, z, s);
        if (!Double.isNaN(s.water)) return none;
        double here = s.ground, best = -1, way = 0, over = 0;
        for (int k = 0; k < 16; k++) {
            double c = Math.cos(k * Math.PI / 8), w = Math.sin(k * Math.PI / 8), uneven = 0, stands = 0;
            land.at(level, x + 90 * c, z + 90 * w, s);
            if (!Double.isNaN(s.water)) continue;
            boolean open = true;
            for (int d : new int[]{150, 200, 250, 300}) { land.at(level, x + d * c, z + d * w, s); open &= !Double.isNaN(s.water); stands = s.water; if (!open) break; }
            if (!open || here < stands + 1.5 || here > stands + 18) continue;
            for (int side = -2; side <= 2 && open; side++) for (int d = 60; d <= 300 && open; d += 60) {
                double e = 0.45 * side;
                land.at(level, x - d * Math.cos(k * Math.PI / 8 + e), z - d * Math.sin(k * Math.PI / 8 + e), s);
                open = Double.isNaN(s.water);
                uneven = Math.max(uneven, Math.abs(s.ground - here));
            }
            if (open && 20 - uneven > best) { best = 20 - uneven; way = k * Math.PI / 8; over = here - stands; }
        }
        return new double[]{best, way, over};
    }

    /** Whether the water that way is the sea, or stands as low, and goes on for half a kilometer. */
    private boolean salt(int level, int x, int z, double way) {
        Land.Sample s = samples.get();
        for (int d = 200; d <= 500; d += 100) { land.at(level, x + d * Math.cos(way), z + d * Math.sin(way), s); if (Double.isNaN(s.water) || s.water > 20) return false; }
        return true;
    }

    /**
     * How good a place is that wants high ground at its back: how far the land rises on its best side, with easy ground where it
     * stands and in front. Below zero where there is water or no room.
     */
    double foot(int level, int x, int z) {
        Land.Sample s = samples.get();
        land.at(level, x, z, s);
        if (!Double.isNaN(s.water)) return -1;
        double here = s.ground, uneven = 0;
        double[] rise = new double[8];
        for (int k = 0; k < 8; k++) {
            double c = Math.cos(k * Math.PI / 4), w = Math.sin(k * Math.PI / 4);
            for (int d = 25; d <= 50; d += 25) {
                land.at(level, x + d * c, z + d * w, s);
                if (!Double.isNaN(s.water)) return -1;
                uneven = Math.max(uneven, Math.abs(s.ground - here) - (d > 25 ? 4 : 0));
            }
            land.at(level, x + 130 * c, z + 130 * w, s);
            if (!Double.isNaN(s.water)) return -1;
            rise[k] = Math.min(70, s.ground - here);
        }
        if (uneven > 9) return -1;
        double best = -1;
        for (int k = 0; k < 8; k++) {
            double front = 0;
            for (int o = 3; o <= 5; o++) front = Math.max(front, Math.abs(rise[k + o & 7]) - 8);
            best = Math.max(best, rise[k] / 2 + (rise[k + 1 & 7] + rise[k + 7 & 7]) / 4 - 0.8 * front - uneven);
        }
        return best;
    }

    // The wind farm round Umrith -------------------------------------------------------------------

    /** How far from the city its wind towers go on, and how near the first ones come: none can fall on a house. */
    private static final int FARM = 3300, FIELD = 500;
    private final ConcurrentHashMap<Long, List<int[]>> farms = new ConcurrentHashMap<>();

    /**
     * Wind towers of the old world that this country's map does not know, in a box: the wheel city was laid out in the midst of a great
     * farm of them. They stand in rows across the wind, each on the best rise near its place, closer about the city than at the edges.
     */
    List<int[]> windmills(int x0, int z0, int x1, int z1) {
        List<Seat> by = new ArrayList<>();
        for (Seat s : wanted) if (s.of.equals("umrith")) by.add(s);
        if (wanted.isEmpty()) for (Realm m : realms) if (m.of.equals("umrith") && m.x - m.reach - FARM <= x1 && m.x + m.reach + FARM >= x0 && m.z - m.reach - FARM <= z1 && m.z + m.reach + FARM >= z0) by.addAll(seat(m));
        List<int[]> all = new ArrayList<>();
        for (Seat s : by) if (by(s, x0, z0, x1, z1, FARM)) for (int[] w : Squares.of(farms, (long) s.x << 32 | s.z & 0xFFFFFFFFL, k -> farm(s))) if (w[0] >= x0 && w[0] <= x1 && w[1] >= z0 && w[1] <= z1) all.add(w);
        return all;
    }
    private List<int[]> farm(Seat s) {
        RandomSource r = RandomSource.create(s.seed ^ 0x57494E44L);
        // The wind as the towers themselves have it: EarthPower.
        double wind = EarthPower.wind(noise, s.x, s.z), c = Math.cos(wind), w = Math.sin(wind), row = 330 + 60 * r.nextDouble(), gap = 235 + 45 * r.nextDouble(), wave = 6.283 * r.nextDouble();
        List<int[]> made = new ArrayList<>();
        for (int i = (int) (-FARM / row); i <= FARM / row; i++) for (int j = (int) (-FARM / gap); j <= FARM / gap; j++) {
            double v = (j + 0.5 * (i & 1)) * gap, u = i * row + 70 * Math.sin(v / 900 + wave + i);
            double px = s.x + u * c - v * w + 16 * r.nextGaussian(), pz = s.z + u * w + v * c + 16 * r.nextGaussian(), luck = r.nextDouble();
            double best = -1e9;
            int bx = 0, bz = 0;
            for (int k = 0; k < 9; k++) {
                double qx = px + (k == 0 ? 0 : 40 * Math.cos(k * Math.PI / 4)), qz = pz + (k == 0 ? 0 : 40 * Math.sin(k * Math.PI / 4));
                Land.Sample at = samples.get();
                land.at(ROUGH, qx, qz, at);
                if (Double.isNaN(at.water) && at.ground > best) { best = at.ground; bx = (int) qx; bz = (int) qz; }
            }
            double d = Math.hypot(bx - s.x, bz - s.z);
            if (best < -1e8 || d < FIELD || d > FARM - 60 || luck > 1.25 - 0.9 * Math.pow(d / FARM, 2) || older.at("cities", bx, bz, 400)) continue;
            int mx = bx, mz = bz;
            if (made.stream().noneMatch(o -> Math.hypot(o[0] - mx, o[1] - mz) < 175)) made.add(new int[]{bx, bz});
        }
        return List.copyOf(made);
    }

    private DoubleBinaryOperator water(int level) {
        return (px, pz) -> {
            Land.Sample s = samples.get();
            land.at(level, px, pz, s);
            return Double.isNaN(s.water) ? -1e9 : s.water;
        };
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
        int wide = wide(s.of) + 90;
        land.fetch(level, s.x - wide, s.z - wide, s.x + wide, s.z + wide);
        climate.apply(s.x, s.z);
        Biome here = wild.at(s.x, s.z, ground(level).applyAsDouble(s.x, s.z));
        return made.computeIfAbsent(s, k -> {
            Decay decay = climate.apply(s.x, s.z);
            Map<String, Integer> mounts = here == null ? Map.of() : Mounts.of(here);
            Ruin one = switch (s.of) {
                case "almenar" -> new Almenar(s.x, s.z, s.seed, 0, noise, decay, ground(level), mounts);
                case "tinahar" -> new JarCity(s.x, s.z, s.seed, 0, noise, decay, ground(level), mounts);
                case "mananthal" -> new FlowerCity(s.x, s.z, s.seed, 0, noise, decay, ground(level));
                case "kigume" -> new TwinCity(s.x, s.z, s.seed, 0, noise, decay, ground(level), mounts);
                case "gatsaga" -> new SaltCity(s.x, s.z, s.seed, 0, noise, decay, ground(level), mounts);
                case "pleyamar" -> new FanCity(s.x, s.z, s.seed, 0, noise, decay, ground(level), water(level));
                case "tealloch" -> new HearthCity(s.x, s.z, s.seed, 0, noise, decay, ground(level));
                case "umrith" -> new WagonCity(s.x, s.z, s.seed, 0, noise, decay, ground(level), mounts);
                case "battour" -> new LeveeCity(s.x, s.z, s.seed, 0, noise, decay, ground(level), water(level));
                case "kuparsaar" -> new StarCity(s.x, s.z, s.seed, 0, noise, decay, ground(level), water(level));
                case "veillaye" -> new VigilCity(s.x, s.z, s.seed, 0, noise, decay, ground(level));
                case "boukane" -> new HavenCity(s.x, s.z, s.seed, 0, noise, decay, ground(level), water(level));
                case "azogar" -> new MirrorCity(s.x, s.z, s.seed, 0, noise, decay, ground(level));
                case "bielden" -> new HollowCity(s.x, s.z, s.seed, 0, noise, decay, ground(level));
                default -> throw new IllegalStateException("no capital " + s.of);
            };
            if (close) System.out.println("[capitals] " + s.x + " " + one.base + " " + s.z + " " + one.plan());
            return one;
        });
    }

    private List<Ruin> over(boolean close, long x0, long z0, long x1, long z1, int margin) {
        int w = WIDE + margin;
        List<Ruin> all = null;
        for (Seat s : wanted) if (by(s, x0, z0, x1, z1, wide(s.of) + margin)) (all == null ? all = new ArrayList<>(1) : all).add(raise(s, close));
        // Far from its seat nothing has to be sought.
        if (wanted.isEmpty()) for (Realm m : realms) if (m.x - m.reach - w <= x1 && m.x + m.reach + w >= x0 && m.z - m.reach - w <= z1 && m.z + m.reach + w >= z0)
            for (Seat s : seat(m)) if (by(s, x0, z0, x1, z1, wide(s.of) + margin)) (all == null ? all = new ArrayList<>(1) : all).add(raise(s, close));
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
