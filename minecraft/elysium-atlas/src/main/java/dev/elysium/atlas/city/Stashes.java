package dev.elysium.atlas.city;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Where a city's few loot stashes are. Nothing is baked: the list follows from the city plan and the world seed, so
 * existing plans work and every world searches differently.
 *
 * The city is cut into squares (size and fill chance drawn per city and seed). A filled square holds one stash in one
 * of its buildings, taller and drowned buildings more likely. A second, sparser set of squares does the same for
 * subway stations. One or two more stashes per city hold a prize: one at the top of one of its tallest buildings, one
 * under water or underground.
 */
public final class Stashes {
    // density: the numbers to change if a city feels too full or too empty
    static final int CELL_MIN = 272, CELL_MAX = 352, STATION_CELL_MIN = 320, STATION_CELL_MAX = 448;
    static final double FILL_MIN = 0.38, FILL_MAX = 0.52, STATION_FILL_MIN = 0.30, STATION_FILL_MAX = 0.50;
    static final int PRIZE_HEIGHT = 20;

    /** Where in its building a stash hides. */
    public enum Kind { TOP, DEEP, NOOK, STATION }

    /** What a building was. Codes 1..6 are written into the plan by bake_city.py; 0 means the plan does not say. */
    public enum Use { UNKNOWN, HOME, SHOP, OFFICE, MEDICAL, CIVIC, INDUSTRIAL, STATION }

    /** lot is null for a station stash, which sits at (x, y, z). */
    public static final class Stash {
        public final Kind kind;
        public final Use use;
        public final City.Lot lot;
        public final int x, y, z;
        public final long seed;
        public boolean prize;

        Stash(Kind kind, Use use, City.Lot lot, int x, int y, int z, long seed) {
            this.kind = kind; this.use = use; this.lot = lot; this.x = x; this.y = y; this.z = z; this.seed = seed;
        }

        public String table() {
            if (prize) return "chests/city/prize";
            return "chests/city/" + use.name().toLowerCase(java.util.Locale.ROOT) + (kind == Kind.NOOK ? "" : "_hidden");
        }
    }

    public final List<Stash> all;
    /** Chunk key -> the stashes with a block in or beside that chunk. */
    private final Map<Long, List<Stash>> byChunk = new HashMap<>();

    private Stashes(List<Stash> all) {
        this.all = all;
        for (Stash s : all) {
            int ax = s.lot == null ? s.x - 2 : s.lot.x0() - 1, bx = s.lot == null ? s.x + 2 : s.lot.x1() + 1;
            int az = s.lot == null ? s.z - 2 : s.lot.z0() - 1, bz = s.lot == null ? s.z + 2 : s.lot.z1() + 1;
            for (int cz = az >> 4; cz <= bz >> 4; cz++)
                for (int cx = ax >> 4; cx <= bx >> 4; cx++)
                    byChunk.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(s);
        }
    }

    private static long key(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xffffffffL); }

    public List<Stash> inChunk(int bx0, int bz0) { return byChunk.getOrDefault(key(bx0 >> 4, bz0 >> 4), List.of()); }

    static long mix(long... parts) {
        long h = 0x243F6A8885A308D3L;
        for (long p : parts) {
            h = (h ^ p) * 0xff51afd7ed558ccdL;
            h ^= h >>> 33;
            h *= 0xc4ceb9fe1a85ec53L;
            h ^= h >>> 29;
        }
        return h;
    }

    static double unit(long h) { return (h >>> 11) * 0x1.0p-53; }

    private static int between(long h, int lo, int hi) { return lo + (int) (unit(h) * (hi - lo + 1)); }

    private record Weighted(City.Lot lot, double weight) {}

    /** Reads every tile of the plan once, without keeping them. */
    public static Stashes of(City c, long worldSeed) {
        long base = mix(worldSeed, c.name.hashCode());
        int cell = between(mix(base, 1), CELL_MIN, CELL_MAX), stationCell = between(mix(base, 2), STATION_CELL_MIN, STATION_CELL_MAX);
        double fill = FILL_MIN + unit(mix(base, 3)) * (FILL_MAX - FILL_MIN);
        double stationFill = STATION_FILL_MIN + unit(mix(base, 4)) * (STATION_FILL_MAX - STATION_FILL_MIN);
        Map<Long, List<Weighted>> cells = new HashMap<>();
        Map<Long, int[]> stations = new HashMap<>();
        Map<Long, Long> stationScore = new HashMap<>();
        var seen = new HashSet<City.Lot>();
        List<City.Lot> tall = new ArrayList<>(), sunk = new ArrayList<>();
        int n = c.tileSize;
        for (int tz = Math.floorDiv(c.z0, n); tz <= Math.floorDiv(c.z1 - 1, n); tz++)
            for (int tx = Math.floorDiv(c.x0, n); tx <= Math.floorDiv(c.x1 - 1, n); tx++) {
                City.Tile t = c.load(tx, tz);
                if (t.kind == null) continue;
                for (City.Lot l : t.lots) {
                    City.Template tp = c.templates.get(l.template());
                    int above = tp.sy() - tp.groundY();
                    if (l.x1() - l.x0() < 4 || l.z1() - l.z0() < 4 || above < 4 || !seen.add(l)) continue;
                    if (above >= PRIZE_HEIGHT) tall.add(l);
                    if (l.drowned() || tp.groundY() >= 4) sunk.add(l);
                    long at = key(Math.floorDiv((l.x0() + l.x1()) / 2, cell), Math.floorDiv((l.z0() + l.z1()) / 2, cell));
                    cells.computeIfAbsent(at, k -> new ArrayList<>()).add(new Weighted(l, 1 + Math.min(above, 160) / 16.0 + (l.drowned() ? 1 : 0)));
                }
                for (int i = 0; i < n * n; i++) {
                    if ((t.sub[i] & 15) != City.SUB_STATION) continue;
                    int x = tx * n + i % n, z = tz * n + i / n;
                    // only cells on the edge of a platform hall, so the stash stands against a wall
                    int ix = i % n, iz = i / n;
                    boolean wall = ix > 0 && t.sub[i - 1] == 0 || ix < n - 1 && t.sub[i + 1] == 0 || iz > 0 && t.sub[i - n] == 0 || iz < n - 1 && t.sub[i + n] == 0;
                    int kind = t.kind[i] & 0xff;
                    if (!wall || kind == City.BRIDGE || kind == City.RIVER) continue;
                    long at = key(Math.floorDiv(x, stationCell), Math.floorDiv(z, stationCell)), score = mix(base, 5, x, z);
                    Long best = stationScore.get(at);
                    if (best == null || score < best) {
                        stationScore.put(at, score);
                        stations.put(at, new int[]{x, (t.subFloor[i] & 0xff) - c.yOffset, z});
                    }
                }
            }
        List<Stash> out = new ArrayList<>();
        for (var e : cells.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            long at = e.getKey();
            if (unit(mix(base, 6, at)) >= fill) continue;
            // sorted, so the pick does not depend on the order tiles list their lots in
            List<Weighted> lots = e.getValue().stream().sorted(Comparator.<Weighted>comparingInt(w -> w.lot.x0()).thenComparingInt(w -> w.lot.z0())
                    .thenComparingInt(w -> w.lot.x1()).thenComparingInt(w -> w.lot.z1())).toList();
            double total = lots.stream().mapToDouble(Weighted::weight).sum(), r = unit(mix(base, 7, at)) * total;
            City.Lot l = lots.get(lots.size() - 1).lot;
            for (Weighted w : lots) if ((r -= w.weight) < 0) { l = w.lot; break; }
            City.Template tp = c.templates.get(l.template());
            int above = tp.sy() - tp.groundY();
            long seed = mix(base, 8, l.x0(), l.z0());
            double k = unit(mix(seed, 1));
            Kind kind = above >= 32 && k < 0.65 ? Kind.TOP : (l.drowned() || tp.groundY() >= 4) && k < 0.5 ? Kind.DEEP : Kind.NOOK;
            out.add(new Stash(kind, use(l, tp, seed), l, (l.x0() + l.x1()) / 2, l.baseY(), (l.z0() + l.z1()) / 2, seed));
        }
        for (var e : stations.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            if (unit(mix(base, 9, e.getKey())) >= stationFill) continue;
            int[] p = e.getValue();
            out.add(new Stash(Kind.STATION, Use.STATION, null, p[0], p[1], p[2], mix(base, 10, p[0], p[2])));
        }
        prizes(c, out, base, tall, sunk);
        return new Stashes(List.copyOf(out));
    }

    /** One or two per city, on top of the ordinary stashes: high in a tall building, or deep below. */
    private static void prizes(City c, List<Stash> out, long base, List<City.Lot> tall, List<City.Lot> sunk) {
        Comparator<City.Lot> order = Comparator.<City.Lot>comparingInt(City.Lot::x0).thenComparingInt(City.Lot::z0)
                .thenComparingInt(City.Lot::x1).thenComparingInt(City.Lot::z1);
        // the tallest handful of this city, so a low town still has a "top"
        tall.sort(Comparator.<City.Lot>comparingInt(l -> -above(c, l)).thenComparing(order));
        sunk.sort(order);
        Stash high = tall.isEmpty() ? null : prize(c, tall.get((int) (unit(mix(base, 11)) * Math.min(tall.size(), 12))), Kind.TOP, base);
        Stash low = sunk.isEmpty() ? null : prize(c, sunk.get((int) (unit(mix(base, 12)) * sunk.size())), Kind.DEEP, base);
        if (low == null) {   // a dry city: its subway, if it has one
            var stations = out.stream().filter(s -> s.kind == Kind.STATION).toList();
            if (!stations.isEmpty()) low = stations.get((int) (unit(mix(base, 13)) * stations.size()));
        }
        boolean both = unit(mix(base, 14)) < 0.5, highFirst = unit(mix(base, 15)) < 0.5;
        List<Stash> picks = new ArrayList<>();
        Stash first = highFirst ? high : low, second = highFirst ? low : high;
        if (first != null) picks.add(first);
        if (second != null && (both || first == null)) picks.add(second);
        for (Stash p : picks) {
            if (p.lot != null) {   // one stash to a building
                out.removeIf(s -> p.lot.equals(s.lot));
                out.add(p);
            }
            p.prize = true;
        }
    }

    private static int above(City c, City.Lot l) {
        City.Template t = c.templates.get(l.template());
        return t.sy() - t.groundY();
    }

    private static Stash prize(City c, City.Lot l, Kind kind, long base) {
        long seed = mix(base, 16, l.x0(), l.z0());
        return new Stash(kind, use(l, c.templates.get(l.template()), seed), l, (l.x0() + l.x1()) / 2, l.baseY(), (l.z0() + l.z1()) / 2, seed);
    }

    private static Use use(City.Lot l, City.Template tp, long seed) {
        if (l.use() > 0 && l.use() < Use.STATION.ordinal()) return Use.values()[l.use()];
        // plans baked before uses were recorded: guess from the building's shape
        int above = tp.sy() - tp.groundY(), area = (l.x1() - l.x0() + 1) * (l.z1() - l.z0() + 1);
        double r = unit(mix(seed, 3));
        if (above >= 48) return r < 0.7 ? Use.OFFICE : Use.HOME;
        if (area >= 600 && above < 16) return r < 0.4 ? Use.INDUSTRIAL : r < 0.75 ? Use.SHOP : r < 0.9 ? Use.CIVIC : Use.MEDICAL;
        if (above >= 16) return r < 0.55 ? Use.HOME : r < 0.85 ? Use.OFFICE : r < 0.93 ? Use.MEDICAL : Use.CIVIC;
        return r < 0.75 ? Use.HOME : r < 0.92 ? Use.SHOP : Use.INDUSTRIAL;
    }
}
