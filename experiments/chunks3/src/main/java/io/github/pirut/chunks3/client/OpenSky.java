package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeKey;
import io.github.pirut.chunks3.platform.ClientPlatform;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The sky tops the client lights its cubes by: the server's, but reaching down through crowns that have lost their leaves
 * for the winter, which would otherwise shade the ground like full ones. Only what is drawn: the server's light, and so
 * where monsters spawn, stays as it is. Without a mod that knows bare leaves they are the server's own. Client thread only.
 */
final class OpenSky {
    /** Told of a column whose heights are no longer what cubes were lit by. */
    interface Changed { void column(int cubeX, int cubeZ, int[] old, int[] now); }

    /** Ticks in which every column is looked at once more, as the season sheds leaves without a block changing. */
    private static final int ROUND = 400;
    /** Columns worked out again in one tick at most, as a dense wood takes 0.1 ms each. One a cube is lit by meanwhile is worked out then. */
    private static final int PER_TICK = 8;

    private final ClientCubeWorld world;
    private final Changed changed;
    /** By cube column. An array is never written again once here, as mesher threads read it. */
    private final Long2ObjectOpenHashMap<int[]> columns = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet stale = new LongOpenHashSet();
    private final LongArrayList round = new LongArrayList();
    /** The last answer about leaves, as most of a crown asks the same. */
    @Nullable private BlockState askedState;
    @Nullable private Holder<Biome> askedBiome;
    private float answer;

    OpenSky(ClientCubeWorld world, Changed changed) { this.world = world; this.changed = changed; }

    void stale(int cubeX, int cubeZ) {
        long key = CubeKey.column(cubeX, cubeZ);
        if (columns.containsKey(key)) stale.add(key);
    }

    /** The heights of a column, or null while the server has not sent its tops. */
    @Nullable int[] column(int cubeX, int cubeZ) {
        long key = CubeKey.column(cubeX, cubeZ);
        int[] known = columns.get(key);
        return known == null || stale.contains(key) ? work(cubeX, cubeZ, key, known) : known;
    }

    void tick(int ticks) {
        askedState = null; // the season may have moved on
        int step = ticks % ROUND;
        if (step == 0) { round.clear(); round.addAll(columns.keySet()); }
        for (int i = step; i < round.size(); i += ROUND) if (columns.containsKey(round.getLong(i))) stale.add(round.getLong(i));
        for (int n = 0; n < PER_TICK && !stale.isEmpty(); n++) {
            long key = stale.iterator().nextLong();
            work(CubeKey.columnX(key), CubeKey.columnZ(key), key, columns.get(key));
        }
    }

    @Nullable private int[] work(int cubeX, int cubeZ, long key, @Nullable int[] known) {
        stale.remove(key);
        int[] tops = world.columnTops(cubeX, cubeZ);
        if (tops == null) { columns.remove(key); return null; }
        int[] now = tops.clone();
        boolean loaded = false;
        for (int i = 0; i < 256; i++) {
            Cube cube = world.cube(CubeKey.pack(cubeX, tops[i] >> 4, cubeZ));
            if (cube == null) continue;
            loaded = true;
            now[i] = through(cube, i & 15, tops[i], i >> 4);
        }
        if (known != null && Arrays.equals(known, now)) now = known;
        // Out of reach: worked out again when a cube there is next lit.
        if (loaded) columns.put(key, now); else columns.remove(key);
        if (known != null && known != now) changed.column(cubeX, cubeZ, known, now);
        return now;
    }

    /** The highest block at or below {@code y} that stops the sky and is not a leaf block the sky is seen through. */
    private int through(Cube cube, int x, int y, int z) {
        for (int cy = cube.y; ; y--) {
            if (y >> 4 != cy) {
                cube = world.cube(CubeKey.pack(cube.x, cy = y >> 4, cube.z));
                if (cube == null) return y;
            }
            BlockState state = cube.section.getBlockState(x, y & 15, z);
            if (state.isAir() || state.propagatesSkylightDown()) continue;
            if (!(state.getBlock() instanceof LeavesBlock)) return y;
            float open = open(state, cube.section.getNoiseBiome(x >> 2, (y & 15) >> 2, z >> 2));
            if (open <= 0 || open < 1 && (Mth.getSeed((cube.x << 4) + x, y, (cube.z << 4) + z) >>> 20 & 1023) >= open * 1024) return y;
        }
    }

    private float open(BlockState state, Holder<Biome> biome) {
        if (state != askedState || biome != askedBiome) {
            answer = ClientPlatform.INSTANCE.skyThrough(state, biome);
            askedState = state;
            askedBiome = biome;
        }
        return answer;
    }
}
