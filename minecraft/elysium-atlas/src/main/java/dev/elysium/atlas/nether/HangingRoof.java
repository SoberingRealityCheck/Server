package dev.elysium.atlas.nether;

/**
 * The Nether's roof is the land above, upside down: plains for a ceiling, mountains that hang from it with their snow
 * lowest, rivers as grooves over the causeways they make, and the sea as a dark hollow past a shore of cliffs. Every biome
 * shares this roof and only gives it a skin. A pure function of position.
 */
public final class HangingRoof {
    private HangingRoof() {}

    /** Height of a Nether that mirrors its overworld, vanilla's 128 or more. The option is for trying others out. */
    public static final int HEIGHT = Integer.getInteger("elysium.nether.height", 192);
    /** Highest block below the bedrock. */
    public static final int TOP = HEIGHT - 6;

    /** Where land at sea level hangs, how far the highest peaks hang below that, and the deepest sea over it. */
    static final int COAST = HEIGHT * 3 / 4 + 4, ROOM = COAST - 70 - (HEIGHT - 128) / 9, DEEP = TOP - 12 - COAST;
    /** Blocks to a cell of the relief map. */
    public static final int CELL = 8;
    private static final int SHORE = 64;

    private record Spot(int x, int z, int roof, float share, boolean sea) {}
    private static final ThreadLocal<Spot[]> recent = ThreadLocal.withInitial(() -> new Spot[4096]);

    /** First block of the roof over a column. */
    public static int at(int x, int z) { return spot(x, z).roof; }

    /** Whether the overworld's water is above. */
    static boolean sea(int x, int z) { return spot(x, z).sea; }

    /** How far the land above hangs, 0 for the lowest in view to 1 for a great peak that towers over all of it. */
    static double share(int x, int z) { return spot(x, z).share; }

    /**
     * How much the real land is to be seen here, 0 in a valley to 1 near the top of a mountain. A block is 200 m, so bumps, trees and
     * roots are as big as mountains: wherever there is something real to see, they give way to it in the same measure.
     */
    static double bare(int x, int z) {
        double t = Math.clamp((share(x, z) - 0.12) / 0.4, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** The roof over a column as it would be had nobody been there yet. */
    public static int made(int x, int z) {
        HangingCities.City city = HangingCities.get().at(x, z);
        return city != null ? plate(city) + 1 : land(x, z, NetherMap.get().ground(x, z)).roof;
    }

    static void clear() { recent.remove(); generation++; }
    private static volatile int generation;
    private static final ThreadLocal<Integer> seen = ThreadLocal.withInitial(() -> 0);

    private static Spot spot(int x, int z) {
        if (seen.get() != generation) { recent.remove(); seen.set(generation); }
        Spot[] known = recent.get();
        int slot = (z & 63) << 6 | x & 63;
        Spot s = known[slot];
        return s != null && s.x == x && s.z == z ? s : (known[slot] = find(x, z));
    }

    private static Spot find(int x, int z) {
        double ground = NetherMap.get().ground(x, z);
        HangingCities.City city = HangingCities.get().at(x, z);
        if (city != null) return new Spot(x, z, plate(city) + 1, 0, false);
        Spot s = land(x, z, ground);
        NetherMap.Overworld world = NetherMap.overworld();
        int roof = world == null ? s.roof : Math.clamp(world.roof(x, z, s.roof), 64, TOP - 3);
        return roof == s.roof ? s : new Spot(x, z, roof, s.share, s.sea);
    }

    /** The underside of the streets of a hanging city: level, a little lower than the land it is built on. */
    static int plate(HangingCities.City c) {
        return PLATES.computeIfAbsent(c, k -> {
            int known = oldPlate(k);
            if (known >= 0) return known;
            double sum = 0;
            int n = 0, reach = (int) (k.radius() * 0.8);
            for (int dz = -reach; dz <= reach; dz += Math.max(1, reach / 3))
                for (int dx = -reach; dx <= reach; dx += Math.max(1, reach / 3)) {
                    sum += land(k.x() + dx, k.z() + dz, 0).roof;
                    n++;
                }
            return (int) Math.min(COAST, sum / n) - 3;
        });
    }

    /** The plate of a city that an earlier version made part of, which the rest of it must meet, or -1. */
    private static int oldPlate(HangingCities.City c) {
        NetherMap.Overworld world = NetherMap.overworld();
        if (world == null) return -1;
        for (int z = c.z() - c.radius(); z <= c.z() + c.radius(); z += 8) for (int x = c.x() - c.radius(); x <= c.x() + c.radius(); x += 8) {
            int roof = HangingCities.get().at(x, z) == c ? world.oldRoof(x, z) : -1;
            if (roof >= 0) return roof - 1;
        }
        return -1;
    }
    private static final java.util.Map<HangingCities.City, Integer> PLATES = new java.util.concurrent.ConcurrentHashMap<>();
    static void forgetCities() { PLATES.clear(); }

    private static Spot land(int x, int z, double ground) {
        // the map is coarse: bend it a little, so nothing in it shows as a grid
        double wx = x + 9 * (NetherLand.noise(x / 31.0, z / 31.0, 300) - 0.5), wz = z + 9 * (NetherLand.noise(x / 31.0, z / 31.0, 301) - 0.5);
        double v = relief(wx, wz);
        double share = Math.max(0, (v - SHORE) / (255 - SHORE)), depth = Math.max(0, (SHORE - 1 - v) / (SHORE - 1));
        // ridges and spurs, more of them the higher the land
        double ridge = 0.65 * ridge(x, z, 46, 302) + 0.35 * ridge(x, z, 17, 303);
        double rough = NetherLand.noise(x / 24.0, z / 24.0, 304) + 0.5 * NetherLand.noise(x / 9.0, z / 9.0, 305) - 0.75;
        // spurs belong on the slopes: they fade out at the foot and toward the top, which is the land's own shape
        double slope = Math.min(1, share * 3) * Math.max(0, 1 - share * 1.2);
        double y = COAST - share * ROOM * 1.08 - slope * 8 * (ridge - 0.5) - rough * (1.6 + 1.6 * slope);
        // water stands higher than its banks up here: a river some blocks, the sea more the deeper it is
        double wet = Math.clamp((ground - 0.35) / 0.3, 0, 1);
        wet = wet * wet * (3 - 2 * wet);
        double bed = y + 7 + depth * DEEP * (0.8 + 0.4 * NetherLand.noise(x / 90.0, z / 90.0, 306));
        y += (bed - y) * wet;
        return new Spot(x, z, (int) Math.round(Math.clamp(y, 64, TOP - 3)), (float) share, ground > 0.5);
    }

    private static double ridge(int x, int z, double size, int salt) {
        double n = Math.abs(NetherLand.noise(x / size, z / size, salt) - 0.5) * 4;
        return 1 - Math.min(1, n);
    }

    /** The relief map at a point, smooth across its cells. */
    private static double relief(double x, double z) {
        NetherMap.Overworld world = NetherMap.overworld();
        double u = x / CELL - 0.5, w = z / CELL - 0.5;
        int i = (int) Math.floor(u), j = (int) Math.floor(w);
        if (world == null || world.relief(i, j) < 0)           // no map of it: hills of our own
            return SHORE + 191 * Math.pow(NetherLand.noise(x / 260, z / 260, 307), 2) * 0.8;
        double a = u - i, b = w - j, sum = 0;
        // quadratic B-spline over three cells each way
        int ci = a < 0.5 ? i : i + 1, cj = b < 0.5 ? j : j + 1;
        double p = a < 0.5 ? a : a - 1, q = b < 0.5 ? b : b - 1;
        for (int m = -1; m <= 1; m++) for (int n = -1; n <= 1; n++) sum += weight(p, n) * weight(q, m) * Math.max(0, world.relief(ci + n, cj + m));
        return sum;
    }

    private static double weight(double t, int n) {
        return n == 0 ? 0.75 - t * t : 0.5 * (0.5 + n * t) * (0.5 + n * t);
    }
}
