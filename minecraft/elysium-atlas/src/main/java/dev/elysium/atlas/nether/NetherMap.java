package dev.elysium.atlas.nether;

import dev.elysium.atlas.Atlas;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.GZIPInputStream;

/**
 * The Nether is the overworld inverted at 200:1: overworld land is lava, sea and rivers are ground.
 * On an atlas world that comes from a mask in Equal Earth metres (bake/bake_nether.py); city patches in the atlas are
 * ignored, so the Nether follows the plain projection. Another overworld brings its own map: see {@link Overworld}.
 */
public final class NetherMap {
    public static final double SCALE = 200.0;
    /** Nether lava surface (vanilla nether sea_level). */
    public static final int LAVA_Y = 32;
    private static final int OFF_MAP = 255;

    /** An overworld other than the atlas, seen from the Nether. Everything is in Nether blocks: overworld blocks / {@link #SCALE}. */
    public interface Overworld {
        /** Ground weight 0..1 at a Nether block (0.5 is the shore), or -1 off the map. Called from many threads. */
        double ground(int x, int z);
        /** Where the frozen line runs, as bake/bake_nether_lines.py writes it. */
        InputStream lines() throws IOException;
        /** The hanging cities, as bake/bake_nether_cities.py writes them. */
        InputStream cities() throws IOException;
        /** What lies above each part of the Nether, as experiments/earth/bake/bake_nether_land.py writes it, or null. */
        default InputStream land() throws IOException { return null; }
        /**
         * The land above, by cells of {@link HangingRoof#CELL} Nether blocks: 64..255 how far it hangs, 63..0 how deep the sea is,
         * as experiments/earth/bake/bake_nether_relief.py writes it, or -1 without one. Called from many threads.
         */
        default int relief(int cellX, int cellZ) { return -1; }
        /**
         * Terrain of a Nether chunk is about to be filled. An overworld that outlives changes to this mod and its map notes what
         * it is made from, and then answers the two below with what stands in such land, bent to meet it nearby.
         */
        default void filling(int chunkX, int chunkZ) {}
        /** What to add to the height of the floor at a column. */
        default int floorShift(int x, int z) { return 0; }
        /** The first block of the roof at a column, where {@link HangingRoof#made} says {@code made}. */
        default int roof(int x, int z, int made) { return made; }
        /** The roof at a column of land that an earlier version made, or -1. */
        default int oldRoof(int x, int z) { return -1; }
        /** {@link NetherLand#noted} at a column of land that an earlier version made, or -1. */
        default int oldLand(int x, int z) { return -1; }
        /**
         * For a column beside such land that {@link NetherLand#made} would now make of another kind: how near that is, 1 at its edge to 0
         * from {@code far} blocks off, and 0 where nothing changed. {@code share} gets how much of the
         * edge about there was of each kind, by ordinal, which sums to 1, and {@code inside} how far inside its patch each was.
         */
        default double nearOld(int x, int z, int far, double[] share, double[] inside) { return 0; }
        /** Whether an earlier version made any chunk within so many blocks of a place. */
        default boolean old(int x, int z, int reach) { return false; }
        /** The great thing of a kind in a cell of its grid as it was last laid out, in the numbers that were noted, or null. */
        default long[] laid(String kind, int i, int j) { return null; }
        /** Notes what a cell of a kind's grid holds; no numbers for nothing. */
        default void lay(String kind, int i, int j, long[] numbers) {}
    }

    /**
     * Roots, folds and the like are bigger than what one visit makes of them. One that reaches into land of an earlier version
     * stays as it was, whatever the map says now, and a new one keeps out of such land, or its edge would cut it straight.
     * The numbers start with x, z and the reach in blocks.
     */
    static long[] settled(String kind, int i, int j) {
        Overworld w = overworld;
        long[] known = w == null ? null : w.laid(kind, i, j);
        return known != null && known.length > 0 && old((int) known[0], (int) known[1], (int) known[2]) ? known : null;
    }
    static boolean old(int x, int z, int reach) { Overworld w = overworld; return w != null && w.old(x, z, reach); }
    static void lay(String kind, int i, int j, long... numbers) { Overworld w = overworld; if (w != null) w.lay(kind, i, j, numbers); }

    private static volatile NetherMap instance;
    private static volatile Overworld overworld;

    /** Whether this world's Nether mirrors its overworld. */
    public static boolean active() { return overworld != null || Atlas.active(); }

    /** The overworld in use where that is not the atlas, else null. */
    static Overworld overworld() { return overworld; }

    /** A chunk of a dimension with these settings is about to be filled (NoiseBasedChunkGeneratorMixin). */
    public static void filling(net.minecraft.world.level.levelgen.NoiseGeneratorSettings settings, int chunkX, int chunkZ) {
        Overworld w = overworld;
        if (w != null && settings.defaultBlock().is(net.minecraft.world.level.block.Blocks.NETHERRACK)) w.filling(chunkX, chunkZ);
    }

    /** Before levels load: the overworld to mirror, or null for the atlas. Forgets what the last world's map gave. */
    public static void use(Overworld world) {
        overworld = world;
        instance = null;
        IceLine.clear();
        NetherLand.clear();
        HangingCities.clear();
        HangingRoof.clear();
        HangingRoof.forgetCities();
        for (Runnable forget : java.util.List.<Runnable>of(AlphaIslands.get()::clear, SporeFields.get()::clear,
                FoldedGrounds.get()::clear, GreatRoots.get()::clear, SlagFields.get()::clear, SlagFeature::clear, SporeFieldFeature::clear)) forget.run();
    }

    private final int width, height;
    private final double cell, xMin, yMax, metresPerNetherBlock;
    private final byte[] mask;
    private final Overworld world;

    private NetherMap(Overworld world) {
        this.world = world;
        width = height = 0; cell = xMin = yMax = metresPerNetherBlock = 0; mask = null;
    }

    private NetherMap() {
        world = null;
        try (InputStream in = NetherMap.class.getResourceAsStream("/data/elysium_atlas/nether/mask.bin.gz");
             DataInputStream d = new DataInputStream(new GZIPInputStream(in, 1 << 16))) {
            byte[] head = new byte[40];
            d.readFully(head);
            ByteBuffer h = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
            if (h.getInt(0) != 0x48544e45 || h.getShort(4) != 1) throw new IOException("bad nether mask");
            width = h.getInt(8); height = h.getInt(12);
            cell = h.getDouble(16); xMin = h.getDouble(24); yMax = h.getDouble(32);
            mask = new byte[width * height];
            d.readFully(mask);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        metresPerNetherBlock = SCALE * Atlas.get().metresPerBlock;
    }

    public static NetherMap get() {
        NetherMap m = instance;
        if (m == null) {
            synchronized (NetherMap.class) {
                m = instance;
                if (m == null) {
                    Overworld w = overworld;
                    instance = m = w != null ? new NetherMap(w) : new NetherMap();
                }
            }
        }
        return m;
    }

    private int raw(int i, int j) {
        if (i < 0 || j < 0 || i >= width || j >= height) return OFF_MAP;
        return mask[j * width + i] & 0xff;
    }

    /** Ground weight 0..1 at a Nether block (0.5 is the shore), or -1 off the map. */
    public double ground(int x, int z) {
        if (world != null) return world.ground(x, z);
        double u = ((x + 0.5) * metresPerNetherBlock - xMin) / cell - 0.5;
        double v = (yMax + (z + 0.5) * metresPerNetherBlock) / cell - 0.5;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        if (raw((int) Math.round(u), (int) Math.round(v)) == OFF_MAP) return -1;
        double fx = u - i, fz = v - j;
        double a = raw(i, j), b = raw(i + 1, j), c = raw(i, j + 1), d = raw(i + 1, j + 1);
        if (a == OFF_MAP) a = 240; if (b == OFF_MAP) b = 240; if (c == OFF_MAP) c = 240; if (d == OFF_MAP) d = 240;
        return ((a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + d * fx) * fz) / 240.0;
    }

    /** Top of the ground (exclusive) at a Nether block; below LAVA_Y it is the bed of the lava. */
    public double floor(int x, int z, double ground) {
        return made(x, z, ground) + (world == null ? 0 : world.floorShift(x, z));
    }

    /** {@link #floor} as it would be had nobody been anywhere yet. */
    public double made(int x, int z, double ground) {
        double h = LAVA_Y - 0.5 + (ground - 0.5) * 16.0;              // shore: 24.5 offshore .. 39.5 inland
        double inland = Math.max(0, ground - 0.8) * 5.0;               // 0 at the shore, 1 well inland
        return h + inland * (6.0 * noise(x / 48.0, z / 48.0) + 2.0 * noise(x / 13.0 + 71, z / 13.0 + 19) - 2.0);
    }

    /** Value noise in 0..1. */
    private static double noise(double x, double z) {
        int i = (int) Math.floor(x), j = (int) Math.floor(z);
        double fx = x - i, fz = z - j;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        return (hash(i, j) * (1 - fx) + hash(i + 1, j) * fx) * (1 - fz) + (hash(i, j + 1) * (1 - fx) + hash(i + 1, j + 1) * fx) * fz;
    }

    private static double hash(int i, int j) {
        long h = i * 0x9E3779B97F4A7C15L ^ j * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h >>> 11) * 0x1.0p-53;
    }
}
