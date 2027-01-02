package dev.elysium.earth.gen;

import io.github.pirut.chunks3.gen.Built;
import io.github.pirut.chunks3.gen.Slim;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Viaducts where the sea has come over an old highway: along true motorways and trunk roads, in water that is shallow and was
 * land, in stretches some kilometres long with open water between. Each pier is a {@link Causeway}.
 */
public final class EarthCauseways implements Built {
    private static final double APART = 30;
    private static final int CELL = 512, FARTHEST = 3, SLIM_FROM = 3, SLIM_TO = 5;

    private final class Pier {
        final Causeway what;
        private volatile Masonry near, far;
        Pier(Causeway what) { this.what = what; }
        Masonry near() { Masonry m = near; return m != null ? m : (near = what.made((x, z) -> world.surface((int) Math.floor(x), (int) Math.floor(z)), true)); }
        Masonry far() { Masonry m = far; return m != null ? m : (far = what.made((x, z) -> world.land(1, x, z), false)); }
    }

    private final EarthPower.World world;
    private final OldRoads roads;
    private final Noise noise;
    private final int sea;
    private final ConcurrentHashMap<Long, Map<Long, List<OldRoads.Post>>> posts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, List<Pier>> cells = new ConcurrentHashMap<>(), distant = new ConcurrentHashMap<>();

    EarthCauseways(EarthPower.World world, OldRoads roads, Noise noise, int sea) { this.world = world; this.roads = roads; this.noise = noise; this.sea = sea; }

    private static long key(long i, long j) { return i << 32 | j & 0xFFFFFFFFL; }

    private List<OldRoads.Post> posts(int i, int j) {
        int tx = Math.floorDiv(i * CELL, OldRoads.POST_TILE), tz = Math.floorDiv(j * CELL, OldRoads.POST_TILE);
        if (posts.size() > 40) posts.clear();
        return Squares.of(posts, key(tx, tz), k -> {
            Map<Long, List<OldRoads.Post>> made = new java.util.HashMap<>();
            for (OldRoads.Post p : roads.posts(tx, tz, APART)) if (lifted(p)) made.computeIfAbsent(key((long) Math.floor(p.x() / CELL), (long) Math.floor(p.z() / CELL)), c -> new ArrayList<>()).add(p);
            return made;
        }).getOrDefault(key(i, j), List.of());
    }

    /** Not every road was worth it: stretches by a slow noise, the same for both directions of a motorway. */
    private boolean lifted(OldRoads.Post p) { return noise.even(p.x(), p.z(), 9000, 712) > 0.42; }

    /** The bed under a post if it stands in the risen sea, or NaN. */
    private double bed(int tiles, OldRoads.Post p) {
        double water = world.water(tiles, p.x(), p.z()), land = world.land(tiles, p.x(), p.z());
        return water != sea || water - land < 1.5 || water - land > 24 ? Double.NaN : land;
    }

    private List<Pier> cell(ConcurrentHashMap<Long, List<Pier>> cells, int tiles, int i, int j) {
        if (sea <= 0) return List.of();
        List<OldRoads.Post> in = posts(i, j);
        if (in.isEmpty()) return List.of();
        if (cells.size() > 2000) cells.clear();
        return Squares.of(cells, key(i, j), k -> {
            List<Pier> made = new ArrayList<>();
            for (OldRoads.Post p : in) {
                int x = (int) Math.floor(p.x()), z = (int) Math.floor(p.z());
                double bed = bed(tiles, p);
                if (Double.isNaN(bed) || world.older(x, z, 200) || !world.free(x, z) || !world.unbuilt(x, z)) continue;
                OldRoads.Post next = p.next()[0];
                if (next != null && (!lifted(next) || Double.isNaN(bed(tiles, next)))) next = null;
                double ruin = 0.6 * noise.even(x, z, 1100, 713) + 0.4 * noise.even(x, z, 170, 714);
                made.add(new Pier(new Causeway(p, next, (int) Math.round(bed), sea, ruin, noise, world.decay(x, z))));
            }
            return List.copyOf(made);
        });
    }

    private List<Pier> over(int x0, int z0, int x1, int z1) {
        List<Pier> found = null;
        int r = Causeway.REACH;
        for (int j = Math.floorDiv(z0 - r, CELL); j <= Math.floorDiv(z1 + r, CELL); j++) for (int i = Math.floorDiv(x0 - r, CELL); i <= Math.floorDiv(x1 + r, CELL); i++)
            for (Pier p : cell(cells, 1, i, j)) if (p.what.x - r <= x1 && p.what.x + r >= x0 && p.what.z - r <= z1 && p.what.z + r >= z0) (found == null ? found = new ArrayList<>() : found).add(p);
        return found == null ? List.of() : found;
    }

    /** The piers in a box, in words: for looking at. */
    public List<String> piers(int x0, int z0, int x1, int z1) { return over(x0, z0, x1, z1).stream().map(p -> p.what.plan()).toList(); }

    @Override public int skyTop(int x, int z) { int top = NOTHING; for (Pier p : over(x, z, x, z)) top = Math.max(top, p.near().roof(x, z)); return top; }
    @Override public int top(int x0, int z0, int x1, int z1) { int top = NOTHING; for (Pier p : over(x0, z0, x1, z1)) top = Math.max(top, p.what.top()); return top; }
    @Override public boolean covers(int x, int z) { for (Pier p : over(x, z, x, z)) if (Math.hypot(p.what.x - x, p.what.z - z) < 20) return true; return false; }
    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        int x0 = cx << 4, z0 = cz << 4;
        for (Pier p : over(x0, z0, x0 + 15, z0 + 15)) p.near().place(section, cx, cy, cz, blockEntities);
    }
    @Override public int farthest() { return FARTHEST; }
    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        if (level >= SLIM_FROM) return;
        int wide = 16 << level;
        for (Pier p : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) p.far().far(level, x0, y0, z0, height, out);
    }
    @Override public void slim(int level, int x0, int z0, int x1, int z1, Slim.Out out) {
        if (level < SLIM_FROM || level > SLIM_TO) return;
        boolean coarse = level > FARTHEST;
        Slim.Out here = s -> { if (s.x() >= x0 && s.x() <= x1 && s.z() >= z0 && s.z() <= z1) out.add(s); };
        for (int j = Math.floorDiv(z0 - 8, CELL); j <= Math.floorDiv(z1 + 8, CELL); j++) for (int i = Math.floorDiv(x0 - 8, CELL); i <= Math.floorDiv(x1 + 8, CELL); i++)
            for (Pier p : cell(coarse ? distant : cells, coarse ? 2 : 1, i, j)) p.what.slim(1 << level, here);
    }
}
