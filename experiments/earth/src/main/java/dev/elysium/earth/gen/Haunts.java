package dev.elysium.earth.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;

/**
 * Places in the open country and the towns that suit some old machine: a mast to live on, deep water, a green in a ruined
 * town, the underside of a bridge, a wide plain. Only says where; what lives there is up to whoever asks. The seed picks a
 * share of the places that would do, so that most masts, lakes and bridges stay empty.
 */
public final class Haunts {
    /** A place for a kind of machine, at its ground, its water's face or, for a mast, its transmitter. */
    public record Haunt(String kind, int x, int y, int z) {}

    /** What this asks the generator. */
    interface World {
        /** Ground and water of a tile level. */
        Land.Sample land(int level, double x, double z);
        int surface(int x, int z);
        int water(int x, int z);
        /** Whether nothing built stands here. */
        boolean unbuilt(int x, int z);
        /** Whether no town, highway or site is within so many blocks. */
        boolean wild(int x, int z, int reach);
        /** Whether people had been this near before any of this lived anywhere. */
        boolean older(int x, int z, int reach);
        double town(int x, int z);
        /** Whether a spot in a town is open ground, clear of houses and streets. */
        boolean green(int x, int z);
    }

    private static final int BLOCK = 2048, PLAIN = 4096;
    /** Shares: of the masts, of the squares of country with deep water, of the squares of town with a green, of the bridges high enough, of the squares with a plain. -Delysium.earth.machines multiplies them all: 0 for none. */
    private static final double MORE = Double.parseDouble(System.getProperty("elysium.earth.machines", "1")),
            MASTS = 0.5 * MORE, WATERS = 0.2 * MORE, GREENS = 0.2 * MORE, BRIDGES = 0.3 * MORE, PLAINS = 0.12 * MORE;
    /** Blocks about the place where players start that stay free of all this. */
    private static final int START = 600;
    /** Water: how deep in the middle, and how far from any bank. Plains: the most the ground may rise and fall. */
    private static final double DEEP = 6, OFF = 24, LEVEL = 9;

    private final World world;
    private final EarthMasts masts;
    private final EarthCrossings crossings;
    private final Noise noise;
    private final int[] start;
    private final ConcurrentHashMap<Long, CompletableFuture<List<Haunt>>> known = new ConcurrentHashMap<>();

    Haunts(World world, EarthMasts masts, EarthCrossings crossings, Noise noise, int[] start) { this.world = world; this.masts = masts; this.crossings = crossings; this.noise = noise; this.start = start; }

    /** Those in the 2,048 m block of a place. Never waits, so the server thread may ask: empty while it is being worked out, and after a failure asked anew. */
    public List<Haunt> about(int x, int z) {
        int i = Math.floorDiv(x, BLOCK), j = Math.floorDiv(z, BLOCK);
        long key = (long) i << 32 | j & 0xFFFFFFFFL;
        if (known.size() > 512) known.clear();
        var asked = known.computeIfAbsent(key, k -> CompletableFuture.supplyAsync(() -> find(i, j)));
        if (asked.isCompletedExceptionally()) { known.remove(key, asked); return List.of(); }
        return asked.getNow(List.of());
    }

    /** The same, waiting for it: for tests and tools. */
    public List<Haunt> find(int i, int j) {
        int x0 = i * BLOCK, z0 = j * BLOCK, x1 = x0 + BLOCK - 1, z1 = z0 + BLOCK - 1;
        List<Haunt> all = new ArrayList<>();
        for (BlockPos m : masts.about(x0, z0, x1, z1)) if (noise.hash(m.getX(), m.getZ(), 480) < MASTS) all.add(new Haunt("mast", m.getX(), m.getY(), m.getZ()));
        water(i, j, all);
        green(i, j, all);
        for (Overpass o : crossings.crossings(x0, z0, x1, z1)) {
            if (o.held || o.x < x0 || o.x > x1 || o.z < z0 || o.z > z1 || noise.hash(o.x, o.z, 481) >= BRIDGES) continue;
            int[] under = o.shelter(7.5);
            if (under != null) all.add(new Haunt("bridge", under[0], under[1], under[2]));
        }
        plain(Math.floorDiv(x0, PLAIN), Math.floorDiv(z0, PLAIN), i, j, all);
        all.removeIf(h -> Math.hypot(h.x - start[0], h.z - start[1]) < START || world.older(h.x, h.z, h.kind.equals("plain") ? 140 : 64));
        return List.copyOf(all);
    }

    private int in(int i, int n, int salt, int j, int size) { return i * size + (int) (noise.hash(i * 64L + n, j, salt) * size); }

    private void water(int i, int j, List<Haunt> all) {
        if (noise.hash(i, j, 482) >= WATERS) return;
        for (int n = 0; n < 40; n++) {
            int x = in(i, n, 483, j, BLOCK), z = in(j, n, 484, i, BLOCK);
            Land.Sample s = world.land(2, x, z);
            if (s.bank > -OFF || !(s.water - s.ground > DEEP) || !world.unbuilt(x, z)) continue;
            // The finer map may not agree.
            int face = world.water(x, z);
            if (face - world.surface(x, z) < DEEP) continue;
            all.add(new Haunt("water", x, face, z));
            return;
        }
    }

    private void green(int i, int j, List<Haunt> all) {
        if (noise.hash(i, j, 485) >= GREENS) return;
        for (int n = 0; n < 48; n++) {
            int x = in(i, n, 486, j, BLOCK), z = in(j, n, 487, i, BLOCK);
            if (world.town(x, z) <= 1) continue;
            boolean open = world.green(x, z);
            for (int k = 0; k < 12 && open; k++) {
                double a = k * Math.PI / 3 + (k < 6 ? 0 : 0.5), d = k < 6 ? 5 : 10;
                open = world.green((int) (x + d * Math.cos(a)), (int) (z + d * Math.sin(a)));
            }
            if (!open) continue;
            all.add(new Haunt("green", x, world.surface(x, z), z));
            return;
        }
    }

    /** The flattest of some spots in a square of country, if that is flat enough for legs forty blocks out. */
    private void plain(int pi, int pj, int i, int j, List<Haunt> all) {
        if (noise.hash(pi, pj, 488) >= PLAINS) return;
        double least = LEVEL;
        int[] best = null;
        for (int n = 0; n < 24; n++) {
            int x = in(pi, n, 489, pj, PLAIN), z = in(pj, n, 490, pi, PLAIN);
            double low = 1e9, high = -1e9;
            for (int k = 0; k < 17 && high - low < least; k++) {
                double a = k * Math.PI / 4 + (k < 9 ? 0 : 0.4), d = k == 0 ? 0 : k < 9 ? 45 : 85;
                Land.Sample s = world.land(3, x + d * Math.cos(a), z + d * Math.sin(a));
                if (s.bank < 4) low = -1e9;
                low = Math.min(low, s.ground); high = Math.max(high, s.ground);
            }
            if (high - low >= least || !world.unbuilt(x, z) || !world.wild(x, z, 100)) continue;
            least = high - low;
            best = new int[]{x, z};
        }
        if (best != null && Math.floorDiv(best[0], BLOCK) == i && Math.floorDiv(best[1], BLOCK) == j) all.add(new Haunt("plain", best[0], world.surface(best[0], best[1]), best[1]));
    }
}
