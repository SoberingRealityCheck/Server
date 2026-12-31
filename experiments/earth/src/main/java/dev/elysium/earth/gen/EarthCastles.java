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
import java.util.function.DoubleBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Where the {@link Castle}s of a world are: far apart, each on the best height a lord could have picked in its square of
 * the country: ground that falls away on every side, with room for a ward on top (data/castles.json). They keep out of
 * towns and off highways and other builds. Which squares have one, and where, follows from the seed and the coarse map
 * alone, so the far view may ask; what belongs to a castle is laid out on the detailed map, once somebody comes near.
 * From afar only the castle itself is drawn, shaped on the coarse map.
 *
 * <p>A castle does not stand alone. Its {@link WalledVillage} lies below the gate, a {@link GrandHall} stands somewhere apart,
 * and a {@link Battlefield} lies across the way to it: wherever the ground near by is easy enough, by the shares in the data.
 *
 * <p>A {@link Country} of lanes, homesteads and old fields ties them together.
 *
 * <p>One can also be asked for, to be looked at: -Delysium.earth.castles=x,z,seed;x,z,seed
 */
public final class EarthCastles implements Built {
    private static final JsonObject DATA = read();
    private static final int APART = DATA.get("apart").getAsInt();
    private static final double SHARE = DATA.get("share").getAsDouble(), STRONG = DATA.get("strong").getAsDouble(),
            GATE = DATA.getAsJsonObject("gloom").get("gate").getAsDouble();
    private static final int IN_SIGHT = 4000;
    /** How far a gate to the Nether darkens the land. */
    static final int SHADOW = DATA.getAsJsonObject("gloom").get("reach").getAsInt();
    /** The widest a castle gets; how far from it what belongs to it may reach; and tiles of this level tell how strong a place is. */
    private static final int GROUND = Castle.WIDE, AFIELD = 1000, BEYOND = 1500, COARSE = 2, ROUGH = 3, TRIES = 160;
    /** Voxels read from tiles as fine as this are near enough for all of a domain; up to {@link #COARSE}, for the castle. */
    private static final int CLOSE = 1;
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
    interface Free {
        boolean at(int x, int z, int reach);

        /** Asks all over a stretch of ground, so that the maps of towns and other builds it reads are at hand: before a lock is taken. */
        default void fetch(int x, int z, int reach) {
            for (int i = -reach; i <= reach; i += 250) for (int j = -reach; j <= reach; j += 250) at(x + i, z + j, 125);
        }
    }

    /** Whether players had been within so many blocks of a place before the world had a kind of thing. */
    interface Older { boolean at(String kind, int x, int z, int reach); }

    private final Land land;
    private final Noise noise;
    private final BiFunction<Integer, Integer, Decay> climate;
    /** What a castle asks of its place, which must follow from the coarse map; and what all else about it asks, on the detailed one. */
    private final Free high, free;
    /** Whether people knew a place before anything lay buried in ruins. */
    private final Free known;
    /** How near a gate is, from 0 to 1; and whether players had been about before gates darkened domains. */
    private final DoubleBinaryOperator dark;
    private final Older older;
    private final ConcurrentHashMap<Seat, Double> glooms = new ConcurrentHashMap<>();
    private final long seed;
    /** Where a castle stands. */
    private record Seat(int x, int z, long seed, boolean lived) {}
    private final List<Seat> wanted = new ArrayList<>();
    private final ConcurrentHashMap<Long, List<Seat>> squares = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Seat, List<Ruin>> domains = new ConcurrentHashMap<>(), outlines = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private record Region(int i, int j, List<Ruin> castles) {}
    private final ThreadLocal<Region> last = new ThreadLocal<>(), lastAfar = new ThreadLocal<>();
    private static final int REGION = 512;

    EarthCastles(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate, Free high, Free free, DoubleBinaryOperator dark, Older older, long seed) {
        this.land = land; this.noise = noise; this.climate = climate; this.high = high; this.free = free; this.dark = dark; this.older = older; this.known = (x, z, reach) -> older.at("digs", x, z, reach); this.seed = seed;
        for (String one : System.getProperty("elysium.earth.castles", "").split(";")) {
            if (one.isBlank()) continue;
            String[] p = one.trim().split(",");
            wanted.add(new Seat(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Long.parseLong(p[2]) * 0x9E3779B97F4A7C15L, false));
        }
        for (String one : System.getProperty("elysium.earth.havens", "").split(";")) {
            if (one.isBlank()) continue;
            String[] p = one.trim().split(",");
            wanted.add(new Seat(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Long.parseLong(p[2]) * 0x9E3779B97F4A7C15L, true));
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

    private static double roll(String range, long seed) {
        var of = DATA.getAsJsonObject("gloom").getAsJsonArray(range);
        double low = of.get(0).getAsDouble(), high = of.get(1).getAsDouble();
        return low + (high - low) * RandomSource.create(seed ^ 0x474C4F4FL).nextDouble();
    }

    /** How dark a ruin of any seed has gone: the nearer a gate to the Nether, from 0, out of its reach, to 1, the darker. */
    static double gloom(long seed, double dark) { return Math.clamp(roll("alone", seed) + GATE * dark, 0, 1); }

    /** The same all over a domain, near and far. One in sight of land visited before gates mattered stays as it was. */
    private double gloom(Seat s) {
        if (s.lived) return 0;
        Double known = glooms.get(s);
        if (known == null) glooms.put(s, known = older.at("gloom", s.x, s.z, IN_SIGHT) ? roll("before", s.seed) : gloom(s.seed, dark.applyAsDouble(s.x, s.z)));
        return known;
    }

    /** Whether a voxel read from tiles of a level shows any of this. */
    static boolean shows(int tiles) { return tiles <= COARSE; }
    /** Whether it shows all of it: what is asked of any other voxel concerns the castle alone, and costs no detailed tile. */
    static boolean close(int tiles) { return tiles <= CLOSE; }

    private DoubleBinaryOperator ground(int level) {
        return (px, pz) -> {
            Land.Sample s = samples.get();
            land.at(level, px, pz, s);
            return s.ground;
        };
    }

    private List<Ruin> domain(Seat seat) {
        List<Ruin> known = domains.get(seat);
        if (known != null) return known;
        // The maps first, with no lock held: others must not wait for a download. Then only one lays it out.
        int reach = AFIELD + GROUND;
        for (int level = CLOSE; level <= COARSE; level++) land.fetch(level, seat.x - reach, seat.z - reach, seat.x + reach, seat.z + reach);
        climate.apply(seat.x, seat.z);
        free.fetch(seat.x, seat.z, reach);
        double gloom = gloom(seat);
        return domains.computeIfAbsent(seat, s -> s.lived ? settle(s) : raise(s.x, s.z, s.seed, gloom));
    }

    /** The castle as the far view draws it. */
    private List<Ruin> outline(Seat seat) {
        List<Ruin> known = outlines.get(seat);
        if (known != null) return known;
        land.fetch(COARSE, seat.x - GROUND, seat.z - GROUND, seat.x + GROUND, seat.z + GROUND);
        climate.apply(seat.x, seat.z);
        double gloom = gloom(seat);
        return outlines.computeIfAbsent(seat, s -> List.of(s.lived ? village(s, ground(COARSE)) : new Castle(s.x, s.z, s.seed, gloom, noise, climate.apply(s.x, s.z), ground(COARSE)).of(whose(s.x, s.z), rival(s.x, s.z))));
    }

    /** A castle and what belongs to it, the castle first. */
    private List<Ruin> raise(int x, int z, long seed, double gloom) {
        Decay decay = climate.apply(x, z);
        DoubleBinaryOperator ground = ground(CLOSE);
        List<Ruin> domain = new ArrayList<>();
        Kingdom whose = whose(x, z), rival = rival(x, z);
        Castle castle = new Castle(x, z, seed, gloom, noise, decay, ground).of(whose, rival);
        domain.add(castle);
        RandomSource r = RandomSource.create(seed ^ 0x444F4D41494EL);
        double out = castle.looks();
        if (r.nextDouble() < share("village")) {
            int[] at = easy(r, domain, WalledVillage.WIDE, 74, 15, out, 0.9, 290, 520);
            if (at != null) domain.add(new WalledVillage(at[0], at[1], Math.atan2(z - at[1], x - at[0]), seed + 1, gloom, false, noise, decay, ground).of(whose, rival));
        }
        if (r.nextDouble() < share("battlefield")) {
            int[] at = easy(r, domain, Battlefield.WIDE, 60, 14, out, 0.7, 270, 800);
            if (at != null) domain.add(new Battlefield(at[0], at[1], Math.atan2(z - at[1], x - at[0]), seed + 2, gloom, noise, decay, ground).of(whose, rival));
        }
        if (r.nextDouble() < share("hall")) {
            int[] at = easy(r, domain, GrandHall.WIDE, 56, 9, out, Math.PI, 300, AFIELD - GrandHall.WIDE);
            if (at != null) domain.add(new GrandHall(at[0], at[1], seed + 3, gloom, noise, decay, ground).of(whose, rival));
        }
        domain.add(new Country(domain, seed + 4, gloom, false, noise, decay, ground, land, free, DATA.getAsJsonObject("country")).of(whose, rival));
        for (Ruin one : domain) if (!(one instanceof Country)) System.out.println("[castles] " + one.x + " " + one.base + " " + one.z + (one == castle ? " strength " + (int) strength(COARSE, x, z) : " of " + x + " " + z) + " " + one.plan());
        return domain;
    }

    /** Whose land a domain is on; nobody's where people had seen it before there were kingdoms. */
    private Kingdom whose(int x, int z) { return older.at("kingdoms", x, z, IN_SIGHT) ? null : Kingdom.at(noise, x, z); }
    private Kingdom rival(int x, int z) { return whose(x, z) == null ? null : Kingdom.rival(noise, x, z); }

    private WalledVillage village(Seat s, DoubleBinaryOperator ground) {
        return new WalledVillage(s.x, s.z, RandomSource.create(s.seed ^ 0x484156454EL).nextDouble() * 2 * Math.PI, s.seed + 1, 0, true, noise, climate.apply(s.x, s.z), ground).of(whose(s.x, s.z), rival(s.x, s.z));
    }

    /** A village where people still live, and the land that feeds it. */
    private List<Ruin> settle(Seat s) {
        List<Ruin> domain = new ArrayList<>(List.of(village(s, ground(CLOSE))));
        domain.add(new Country(domain, s.seed + 4, 0, true, noise, climate.apply(s.x, s.z), ground(CLOSE), land, free, HAVEN).of(whose(s.x, s.z), rival(s.x, s.z)));
        System.out.println("[castles] " + s.x + " " + domain.get(0).base + " " + s.z + " " + domain.get(0).plan());
        return domain;
    }

    private static final JsonObject HAVEN = DATA.getAsJsonObject("haven");
    private static final int HAVENS = HAVEN.get("apart").getAsInt();
    private final ConcurrentHashMap<Long, List<Seat>> havens = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<Void>> seeking = new ConcurrentHashMap<>();

    /** How uneven the ground of a village would be, or a lot where it is wet, on the map of a level. */
    private double uneven(int level, int x, int z) {
        Land.Sample s = samples.get();
        double low = 1e9, high = -1e9;
        for (int k = 0; k < 17; k++) {
            double b = k * Math.PI / 4, e = k == 16 ? 0 : k < 8 ? 78 : 39;
            land.at(level, x + e * Math.cos(b), z + e * Math.sin(b), s);
            if (!Double.isNaN(s.water)) return 1e9;
            low = Math.min(low, s.ground); high = Math.max(high, s.ground);
        }
        return high - low;
    }

    /** Whether there is water within a short walk. */
    private boolean watered(int level, int x, int z) {
        Land.Sample s = samples.get();
        for (int d = 110; d <= 560; d += 50) for (int k = 0; k < 24; k++) {
            land.at(level, x + d * Math.cos(k * Math.PI / 12), z + d * Math.sin(k * Math.PI / 12), s);
            if (!Double.isNaN(s.water)) return true;
        }
        return false;
    }

    /** Where people still live in a square of the country, if anywhere: level ground by water, out of reach of any gate, and no castle near. */
    private List<Seat> haven(int i, int j) {
        return Squares.shared(havens, seeking, (long) i << 32 | j & 0xFFFFFFFFL, key -> {
            RandomSource r = RandomSource.create(seed ^ HashCommon.mix(key * 0x9E3779B97F4A7C15L + 0x484156454EL));
            if (r.nextDouble() >= HAVEN.get("share").getAsDouble()) return List.of();
            int margin = HAVENS / 8;
            List<double[]> found = new ArrayList<>();
            for (int n = 0; n < TRIES; n++) {
                int x = i * HAVENS + margin + r.nextInt(HAVENS - 2 * margin), z = j * HAVENS + margin + r.nextInt(HAVENS - 2 * margin);
                if (dark.applyAsDouble(x, z) > 0) continue;
                double lie = uneven(ROUGH, x, z);
                if (lie < 14) found.add(new double[]{lie + (watered(ROUGH, x, z) ? 0 : 20) + 3 * r.nextDouble(), x, z});
            }
            found.sort((a, b) -> Double.compare(a[0], b[0]));
            for (double[] f : found.subList(0, Math.min(14, found.size()))) {
                int x = (int) f[1], z = (int) f[2];
                if (!older.at("havens", x, z, HAVEN.get("off").getAsInt()) && uneven(COARSE, x, z) <= 13 && watered(COARSE, x, z) && high.at(x, z, WalledVillage.WIDE) && !beside(x, z))
                    return List.of(new Seat(x, z, r.nextLong(), true));
            }
            return List.of();
        });
    }

    /** Whether a castle's land would touch a village's here. */
    private boolean beside(int x, int z) {
        int w = 2 * BEYOND;
        for (long j = Math.floorDiv(z - w, APART); j <= Math.floorDiv(z + w, APART); j++) for (long i = Math.floorDiv(x - w, APART); i <= Math.floorDiv(x + w, APART); i++)
            for (Seat s : square((int) i, (int) j)) if (by(s, x, z, x, z, w)) return true;
        return false;
    }

    private static double share(String of) { return DATA.getAsJsonObject("domain").get(of).getAsDouble(); }

    /**
     * The easiest ground near a castle, or null: dry, clear of what else is built, and nowhere more than so many blocks
     * higher in one place than another.
     */
    private int[] easy(RandomSource r, List<Ruin> domain, int wide, int across, double uneven, double toward, double spread, double from, double to) {
        Ruin castle = domain.get(0);
        Land.Sample s = samples.get();
        List<double[]> found = new ArrayList<>();
        for (int n = 0; n < 90; n++) {
            double a = toward + spread * (2 * r.nextDouble() - 1), d = from + (to - from) * r.nextDouble();
            int x = (int) (castle.x + d * Math.cos(a)), z = (int) (castle.z + d * Math.sin(a));
            boolean fits = true;
            for (Ruin o : domain) fits &= Math.hypot(o.x - x, o.z - z) > o.wide + wide + 4;
            double low = 1e9, high = -1e9;
            for (int k = 0; k < 17 && fits; k++) {
                double b = k * Math.PI / 4, e = k == 16 ? 0 : k < 8 ? across : across / 2.0;
                land.at(COARSE, x + e * Math.cos(b), z + e * Math.sin(b), s);
                fits = Double.isNaN(s.water);
                low = Math.min(low, s.ground); high = Math.max(high, s.ground);
            }
            // A stream is too narrow for that map to show.
            for (int k = 0; k < 49 && fits; k++) { land.at(1, x + (k % 7 - 3) * across / 3.0, z + (k / 7 - 3) * across / 3.0, s); fits = Double.isNaN(s.water); }
            if (fits && high - low <= uneven) found.add(new double[]{high - low + 4 * r.nextDouble(), x, z});
        }
        found.sort((a, b) -> Double.compare(a[0], b[0]));
        for (double[] f : found.subList(0, Math.min(6, found.size()))) if (free.at((int) f[1], (int) f[2], wide)) return new int[]{(int) f[1], (int) f[2]};
        return null;
    }

    /** Where the castle of a square of the country stands, if it has one: found on the coarse map. */
    private List<Seat> square(int i, int j) {
        return Squares.of(squares, (long) i << 32 | j & 0xFFFFFFFFL, key -> {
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
                if (strength(COARSE, x, z) >= STRONG && high.at(x, z, GROUND)) return List.of(new Seat(x, z, r.nextLong(), false));
            }
            return List.of();
        });
    }

    /** The seats within so many blocks of a box. One asked for by hand takes the place of any whose land it would share. */
    private List<Seat> seats(long x0, long z0, long x1, long z1, int w) {
        List<Seat> found = null;
        for (Seat s : wanted) if (by(s, x0, z0, x1, z1, w)) (found == null ? found = new ArrayList<>(1) : found).add(s);
        for (long j = Math.floorDiv(z0 - w, APART); j <= Math.floorDiv(z1 + w, APART); j++)
            for (long i = Math.floorDiv(x0 - w, APART); i <= Math.floorDiv(x1 + w, APART); i++)
                for (Seat s : square((int) i, (int) j)) if (by(s, x0, z0, x1, z1, w) && !replaced(s)) (found == null ? found = new ArrayList<>(1) : found).add(s);
        for (long j = Math.floorDiv(z0 - w, HAVENS); j <= Math.floorDiv(z1 + w, HAVENS); j++)
            for (long i = Math.floorDiv(x0 - w, HAVENS); i <= Math.floorDiv(x1 + w, HAVENS); i++)
                for (Seat s : haven((int) i, (int) j)) if (by(s, x0, z0, x1, z1, w) && !replaced(s)) (found == null ? found = new ArrayList<>(1) : found).add(s);
        return found == null ? List.of() : found;
    }

    private static boolean by(Seat s, long x0, long z0, long x1, long z1, int w) { return s.x - w <= x1 && s.x + w >= x0 && s.z - w <= z1 && s.z + w >= z0; }

    private boolean replaced(Seat s) {
        for (Seat a : wanted) if (Math.hypot(a.x - s.x, a.z - s.z) < 2 * BEYOND) return true;
        return false;
    }

    /** Whether a castle, not what belongs to it, has a claim on the ground within so many blocks. Reads the coarse map only. */
    boolean seated(int x, int z, int reach) { return !seats(x, z, x, z, GROUND + reach + 20).isEmpty(); }

    private static boolean touches(Ruin c, long x0, long z0, long x1, long z1) { int w = c.wide + 8; return c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0; }

    private List<Ruin> near(long x0, long z0, long x1, long z1) { return near(true, x0, z0, x1, z1); }

    private List<Ruin> near(boolean close, long x0, long z0, long x1, long z1) {
        List<Ruin> found = null;
        for (Seat s : seats(x0, z0, x1, z1, (close ? BEYOND : GROUND) + 8)) for (Ruin c : close ? domain(s) : outline(s))
            if (touches(c, x0, z0, x1, z1)) (found == null ? found = new ArrayList<>(1) : found).add(c);
        return found == null ? List.of() : found;
    }

    /** Middles of the castles, villages, halls and battlefields within so many blocks, for checks. */
    List<int[]> about(int x, int z, int reach) { return near(x - reach, z - reach, x + reach, z + reach).stream().map(c -> new int[]{c.x, c.z}).toList(); }

    /** All of a domain near its castle, for looking at. */
    List<Ruin> domain(int x, int z) { return near(x - AFIELD, z - AFIELD, x + AFIELD, z + AFIELD); }

    /** One ruin of a domain: which it is, its middle and floor, and how far it reaches. */
    public record Spot(String kind, int x, int y, int z, int wide) {}

    /** The ruins within so many blocks, for tests on a server. */
    public List<Spot> spots(int x, int z, int reach) {
        return near(x - reach, z - reach, x + reach, z + reach).stream().flatMap(c -> c instanceof Country land ? land.places().stream() : java.util.stream.Stream.of(c)).map(c -> new Spot(c.getClass().getSimpleName(), c.x, c.base, c.z, (int) Math.ceil(c.wide))).toList();
    }

    /** Everything to be brushed out in the ruins within so many blocks, for tests. */
    public List<Buried> finds(int x, int z, int reach) { return near(x - reach, z - reach, x + reach, z + reach).stream().flatMap(c -> c.uncovered(known).stream()).toList(); }

    /** A ruin worth a mark on a map, by what it is, with the ground in its middle. */
    public record Known(String kind, int x, int y, int z) {}

    /** The castles, villages, halls and battlefields in a box, of those laid out so far: never waits for the map. */
    public List<Known> known(int x0, int z0, int x1, int z1) {
        List<Known> found = new ArrayList<>();
        domains.forEach((seat, domain) -> { if (by(seat, x0, z0, x1, z1, AFIELD)) for (Ruin c : domain) mark(c, x0, z0, x1, z1, found); });
        return found;
    }

    private static void mark(Ruin c, int x0, int z0, int x1, int z1, List<Known> found) {
        if (c.x < x0 || c.x > x1 || c.z < z0 || c.z > z1) return;
        String kind = c instanceof Castle ? "castle" : c instanceof WalledVillage ? "village" : c instanceof GrandHall ? "hall" : c instanceof Battlefield ? "battlefield" : null;
        if (kind != null) found.add(new Known(kind, c.x, c.dug(c.x, c.z), c.z));
    }

    /** What may reach a column: terrain asks for neighbouring columns in turn. */
    private List<Ruin> here(boolean close, int x, int z) {
        int i = Math.floorDiv(x, REGION), j = Math.floorDiv(z, REGION);
        var mine = close ? last : lastAfar;
        Region known = mine.get();
        if (known == null || known.i != i || known.j != j)
            mine.set(known = new Region(i, j, near(close, (long) i * REGION, (long) j * REGION, (i + 1L) * REGION - 1, (j + 1L) * REGION - 1)));
        return known.castles;
    }

    private List<Ruin> over(int x0, int z0, int x1, int z1) { return over(true, x0, z0, x1, z1); }

    private List<Ruin> over(boolean close, int x0, int z0, int x1, int z1) {
        List<Ruin> near = x1 - x0 < REGION && Math.floorDiv(x0, REGION) == Math.floorDiv(x1, REGION) && Math.floorDiv(z0, REGION) == Math.floorDiv(z1, REGION)
                ? here(close, x0, z0) : near(close, x0, z0, x1, z1);
        if (near.isEmpty()) return near;
        return near.stream().filter(c -> touches(c, x0, z0, x1, z1)).toList();
    }

    /** @param close whether all of a domain is wanted, or the castle as seen from afar: {@link #close(int)} */
    double level(boolean close, int x, int z, double height) {
        for (Ruin c : over(close, x, z, x, z)) height = c.ground(x, z, height);
        return height;
    }

    /** Whether the land here is the castle's own. */
    boolean built(int x, int z) {
        for (Ruin c : over(x, z, x, z)) if (c.covers(x, z)) return true;
        return false;
    }

    /** Whether something else built at a place would stand in a castle or under its walls. */
    boolean within(int x, int z, int margin) {
        for (Ruin c : near(x, z, x, z)) if (c.within(x, z, margin)) return true;
        return false;
    }

    BlockState ground(boolean close, int x, int z) {
        for (Ruin c : over(close, x, z, x, z)) {
            BlockState state = close ? Buried.patch(c.shown(known), noise, x, z) : null;
            Masonry pit = close && state == null ? c.filled(known) : null;
            if (pit != null) state = pit.get(x, c.dug(x, z), z);
            // Sunk a little: nothing grows over it.
            if (state != null && state.isAir()) state = net.minecraft.world.level.block.Blocks.GRAVEL.defaultBlockState();
            if (state == null) state = c.cover(x, z);
            if (state != null) return state;
        }
        return null;
    }

    double trees(boolean close, int x, int z) {
        double share = 1;
        for (Ruin c : over(close, x, z, x, z)) share = Math.min(share, c.trees(x, z));
        return share;
    }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (Ruin c : over(x, z, x, z)) top = Math.max(top, c.roof(x, z));
        return top;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        // How wide a far column is tells its level.
        for (Ruin c : over(x1 - x0 + 1 < 16 << 2 * (CLOSE + 1), x0, z0, x1, z1)) top = Math.max(top, c.summit(x0, z0, x1, z1));
        return top;
    }

    @Override public boolean covers(int x, int z) { return built(x, z); }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (Ruin c : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) {
            c.place(section, cx, cy, cz, blockEntities);
            c.beings(cx, cy, cz, entities);
            if (c.filled(known) != null) c.filled(known).place(section, cx, cy, cz, blockEntities);
            if (!c.finds(known).isEmpty()) Buried.spread(c.floors(known), noise, section, cx, cy, cz);
            if (!c.finds(known).isEmpty()) Buried.lay(c.uncovered(known), noise, section, cx, cy, cz, blockEntities);
        }
    }

    @Override public int farthest() { return FARTHEST; }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        for (Ruin c : over(close(level / 2), x0, z0, x0 + wide - 1, z0 + wide - 1)) c.far(level, x0, y0, z0, height, out);
    }
}
