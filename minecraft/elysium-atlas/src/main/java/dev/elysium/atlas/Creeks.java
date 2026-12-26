package dev.elysium.atlas;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * Optional small streams (bake/bake_creeks.py, ATLAS/creeks/). Unlike rivers ({@link Water}), which shape the
 * density field and so cannot be narrower than its 4-block cells, a creek is cut block by block after surface
 * rules, so it can be one block wide. The bake stores where the water runs and its level, which never rises
 * downstream.
 */
public final class Creeks {
    static final int TILE = 1024, SEG = 8;      // x0 z0 x1 z1 halfWidth0 halfWidth1 level0 level1 (upstream first)
    private static final int PACKED = 0x324B4345;       // "ECK2"; as in bake_creeks.py
    private static final int MAX_CUT = 8;               // blocks of bank a creek may cut through
    private static final int MAX_FALL = 4;              // tallest step filled with falling water
    private static final int MAX_BANK = 16;             // tallest wall raised to hold water on a slope
    private static final int MAX_SAG = 3;               // blocks the ground may dip below the baked level
    private static final int VALLEY_REACH = 20;         // as in bake_creeks.py
    private static final float[] NONE = new float[0];

    private final Path dir;
    /** Terrain noise is off this far past a creek's edge and fully back CALM_RAMP further on. */
    private static final float CALM_FLAT = 3, CALM_RAMP = 18;

    private final ConcurrentHashMap<Long, float[]> tiles = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, float[]> calms = new ConcurrentHashMap<>();

    /** Height a valley side reaches above the water at its far edge; 0 = no valleys (file creeks/valleys). */
    private final float valleys;

    Creeks(Path dir) {
        this.dir = dir;
        float v = 0;
        Path f = dir.resolve("valleys");
        try {
            if (Files.exists(f)) v = Float.parseFloat(Files.readString(f).trim());
        } catch (IOException | NumberFormatException e) {
            Atlas.LOG.error("Creek valley setting {} unreadable, shaping no valleys", f, e);
        }
        valleys = v;
    }

    /**
     * 0 on a creek and just beside it, 1 well away: how much of the generator's own terrain noise a column may have.
     * The creek's water level was baked from the atlas ground, so noise left on here lifts hillsides over the line.
     */
    double calm(int x, int z) {
        long k = (long) (x >> 4) << 32 ^ ((z >> 4) & 0xffffffffL);
        float[] c = calms.get(k);
        if (c == null) {
            if (calms.size() > 16384) calms.clear();
            calms.put(k, c = calmChunk(x & ~15, z & ~15));
        }
        return c.length == 0 ? 1 : c[(z & 15) << 4 | (x & 15)];
    }

    private float[] calmChunk(int x0, int z0) {
        float[] seg = tile(Math.floorDiv(x0, TILE), Math.floorDiv(z0, TILE));
        float[] d = null;                     // distance past the water's edge
        for (int o = 0; o < seg.length; o += SEG) {
            float ax = seg[o], az = seg[o + 1], bx = seg[o + 2], bz = seg[o + 3];
            float reach = Math.max(seg[o + 4], seg[o + 5]) + CALM_FLAT + CALM_RAMP;
            if (Math.max(ax, bx) + reach < x0 || Math.min(ax, bx) - reach > x0 + 16
                    || Math.max(az, bz) + reach < z0 || Math.min(az, bz) - reach > z0 + 16) continue;
            if (d == null) {
                d = new float[256];
                java.util.Arrays.fill(d, Float.MAX_VALUE);
            }
            double dx = bx - ax, dz = bz - az, len2 = dx * dx + dz * dz;
            for (int i = 0; i < 256; i++) {
                double x = x0 + (i & 15) + 0.5, z = z0 + (i >> 4) + 0.5;
                double t = len2 > 0 ? Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / len2)) : 0;
                double out = Math.hypot(x - ax - t * dx, z - az - t * dz) - (seg[o + 4] + t * (seg[o + 5] - seg[o + 4]));
                d[i] = (float) Math.min(d[i], out);
            }
        }
        if (d == null) return NONE;
        for (int i = 0; i < 256; i++) {
            float t = Math.max(0, Math.min(1, (d[i] - CALM_FLAT) / CALM_RAMP));
            d[i] = t * t * (3 - 2 * t);
        }
        return d;
    }

    /** Decodes bake_creeks.py's encode(): 8 columns of zigzag int32 in byte planes, mostly steps between segments. */
    static float[] unpack(ByteBuffer b) {
        int n = b.getInt(4);
        int[][] c = new int[SEG][n];
        for (int col = 0; col < SEG; col++) {
            int at = 8 + col * 4 * n;
            for (int i = 0; i < n; i++) {
                int v = (b.get(at + i) & 255) | (b.get(at + n + i) & 255) << 8
                        | (b.get(at + 2 * n + i) & 255) << 16 | (b.get(at + 3 * n + i) & 255) << 24;
                c[col][i] = v >>> 1 ^ -(v & 1);
            }
        }
        float[] s = new float[n * SEG];
        int x = 0, z = 0, hw = 0, level = 0;                 // where the segment before ended
        for (int i = 0, o = 0; i < n; i++, o += SEG) {
            x += c[0][i]; z += c[1][i]; hw += c[4][i]; level += c[6][i];
            s[o] = x / 4f; s[o + 1] = z / 4f; s[o + 4] = hw / 16f; s[o + 6] = level;
            x += c[2][i]; z += c[3][i]; hw += c[5][i]; level += c[7][i];
            s[o + 2] = x / 4f; s[o + 3] = z / 4f; s[o + 5] = hw / 16f; s[o + 7] = level;
        }
        return s;
    }

    float[] tile(int tx, int tz) {
        return tiles.computeIfAbsent((long) tx << 32 ^ (tz & 0xffffffffL), k -> {
            Path f = dir.resolve(tx + "_" + tz + ".bin.gz");
            if (!Files.exists(f)) return NONE;
            try (InputStream in = new GZIPInputStream(Files.newInputStream(f))) {
                ByteBuffer b = ByteBuffer.wrap(new DataInputStream(in).readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
                if (b.remaining() >= 8 && b.getInt(0) == PACKED) return unpack(b);
                float[] s = new float[b.remaining() / 4];   // atlases baked before the packed form
                b.asFloatBuffer().get(s);
                return s;
            } catch (IOException e) {
                Atlas.LOG.error("Creek tile {} unreadable, treating as dry", f, e);
                return NONE;
            }
        });
    }

    /** Half width from which a creek holds its valley through a massif; smaller ones stop where a mountain stands. */
    static final float MAIN = 3.4f;
    /** How far a massif raised this spot, or null when no region has massifs. */
    java.util.function.ToDoubleBiFunction<Integer, Integer> raised;

    /** Cuts the creeks crossing one chunk. */
    public void carve(ChunkAccess chunk) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        float[] seg = tile(Math.floorDiv(x0, TILE), Math.floorDiv(z0, TILE));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int[] water = null, depth = null, bank = null, cap = null, keep = null;
        int[] levels = null;                  // of the chunk and one column beyond it, for the falls
        float around = valleys > 0 ? VALLEY_REACH : 0;
        for (int o = 0; o < seg.length; o += SEG) {
            float ax = seg[o], az = seg[o + 1], bx = seg[o + 2], bz = seg[o + 3];
            float reach = Math.max(seg[o + 4], seg[o + 5]) + 1.5f + around;
            if (Math.max(ax, bx) + reach < x0 || Math.min(ax, bx) - reach > x0 + 16
                    || Math.max(az, bz) + reach < z0 || Math.min(az, bz) - reach > z0 + 16) continue;
            if (raised != null && Math.max(seg[o + 4], seg[o + 5]) < MAIN
                    && raised.applyAsDouble((int) ((ax + bx) / 2), (int) ((az + bz) / 2)) > 4) continue;
            if (water == null) {
                water = new int[256]; depth = new int[256]; bank = new int[256]; cap = new int[256];
                java.util.Arrays.fill(cap, Integer.MAX_VALUE);
                keep = new int[256];
                java.util.Arrays.fill(keep, Integer.MIN_VALUE);
                java.util.Arrays.fill(water, Integer.MAX_VALUE);
                java.util.Arrays.fill(bank, Integer.MIN_VALUE);
                levels = new int[324];
                java.util.Arrays.fill(levels, Integer.MAX_VALUE);
            }
            float la = seg[o + 6], lb = seg[o + 7];
            double dx = bx - ax, dz = bz - az, len2 = dx * dx + dz * dz;
            for (int a = 0; a < 324; a++) {
                int cx = a % 18 - 1, cz = a / 18 - 1;
                int i = cx < 0 || cx > 15 || cz < 0 || cz > 15 ? -1 : cz << 4 | cx;
                double x = x0 + cx + 0.5, z = z0 + cz + 0.5;
                double t = len2 > 0 ? Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / len2)) : 0;
                double d = Math.hypot(x - ax - t * dx, z - az - t * dz);
                double hw = seg[o + 4] + t * (seg[o + 5] - seg[o + 4]);
                int level = (int) Math.round(la + t * (lb - la));
                boolean open = d <= hw || boatRoom(x - ax, z - az, dx, dz);
                if (open) levels[a] = Math.min(levels[a], level);
                if (i < 0) continue;
                if (open) {
                    water[i] = Math.min(water[i], level);
                    depth[i] = Math.max(depth[i], hw >= 2 ? 2 : 1);
                } else if (d <= hw + 1.5) bank[i] = Math.max(bank[i], level);
                if (d <= hw + 4) keep[i] = Math.max(keep[i], level);      // a higher creek keeps its side
                if (valleys > 0 && d < hw + VALLEY_REACH) {
                    // a U-shaped side: flat beside the water, steeper further out; bigger creeks open wider
                    double e = Math.max(0, d - hw - 1) / (VALLEY_REACH * (0.5 + 0.5 * hw / 3.5));
                    if (e < 1) cap[i] = Math.min(cap[i], (int) Math.round(level + 1 + valleys * e * e));
                }
            }
        }
        if (water == null) return;
        if (valleys > 0) {
            for (int i = 0; i < 256; i++) cap[i] = Math.max(cap[i], keep[i]);
            shape(chunk, cap, water);
        }
        BlockState wet = Blocks.WATER.defaultBlockState(), bed = Blocks.GRAVEL.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (int i = 0; i < 256; i++) {
            if (water[i] == Integer.MAX_VALUE && bank[i] == Integer.MIN_VALUE) continue;
            int x = i & 15, z = i >> 4;
            int g = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            p.set(x0 + x, g + 1, z0 + z);
            if (!chunk.getFluidState(p).isEmpty()) continue;          // already a river, lake or sea
            if (water[i] != Integer.MAX_VALUE) {
                if (g - water[i] > MAX_CUT || water[i] - g > MAX_SAG) continue;   // a ridge, or a deep hollow
                // Where the ground dips a little the water still stands at its level, so the surface has no steps.
                int top = water[i], floor = Math.min(g, top - depth[i]);
                for (int y = g; y > top; y--) chunk.setBlockState(p.setY(y), air, 0);
                for (int y = top; y > floor; y--) chunk.setBlockState(p.setY(y), wet, 0);
                chunk.setBlockState(p.setY(floor), bed, 0);
                fall(chunk, p, levels, (z + 1) * 18 + x + 1, top);
            } else if (g < bank[i] && bank[i] - g <= MAX_BANK) {      // hold the water where the ground drops away
                BlockState soil = chunk.getBlockState(p.setY(g));
                for (int y = g + 1; y <= bank[i]; y++)
                    chunk.setBlockState(p.setY(y), y > bank[i] - 2 ? soil : Blocks.STONE.defaultBlockState(), 0);
            }
        }
    }

    /**
     * Whether a column centre at (x, z) from a segment's start is within one block of the segment in both x and z. Those
     * columns make an unbroken chain of 2 by 2 open water, which a boat (1.375 wide) needs: the round channel alone is a
     * staircase two wide where a creek runs at an angle, and a boat cannot pass its steps.
     */
    private static boolean boatRoom(double x, double z, double dx, double dz) {
        // the largest of |x - t dx| and |z - t dz| is convex and piecewise linear in t: its least value is at a corner
        double[] corners = {0, 1, x / dx, z / dz, (x - z) / (dx - dz), (x + z) / (dx + dz)};
        for (double t : corners) {
            double c = t >= 0 && t <= 1 ? t : t > 1 ? 1 : 0;      // also takes care of 0 / 0
            if (Math.max(Math.abs(x - c * dx), Math.abs(z - c * dz)) <= 1.0) return true;
        }
        return false;
    }

    /**
     * Where the water next to a column stands higher, pours it down: the flowing blocks the game itself would settle
     * into if the higher source spread sideways, so they stay put when something nearby updates them.
     */
    private static void fall(ChunkAccess chunk, BlockPos.MutableBlockPos p, int[] around, int a, int top) {
        int high = top;
        for (int n : new int[]{a - 1, a + 1, a - 18, a + 18}) {
            if (around[n] != Integer.MAX_VALUE && around[n] - top <= MAX_FALL) high = Math.max(high, around[n]);
        }
        for (int y = top + 1; y <= high; y++) {
            if (!chunk.getBlockState(p.setY(y)).isAir()) return;
            chunk.setBlockState(p, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, y == high ? 1 : 8), 0);
        }
    }
    /** Lowers the ground to the valley profile, keeping its two top blocks on the new surface. */
    private static void shape(ChunkAccess chunk, int[] cap, int[] water) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        boolean[] fluid = new boolean[256];
        for (int i = 0; i < 256; i++) {
            p.set(x0 + (i & 15), chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, i & 15, i >> 4) + 1, z0 + (i >> 4));
            fluid[i] = !chunk.getFluidState(p).isEmpty();
        }
        for (int i = 0; i < 256; i++) {
            if (cap[i] == Integer.MAX_VALUE || water[i] != Integer.MAX_VALUE || nearFluid(fluid, i & 15, i >> 4)) continue;
            int x = i & 15, z = i >> 4;
            int g = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            if (g <= cap[i] || besideAtlasWater(x0 + x, g, z0 + z, cap[i])) continue;
            BlockState surface = chunk.getBlockState(p.set(x0 + x, g, z0 + z)), under = chunk.getBlockState(p.setY(g - 1));
            for (int y = g; y > cap[i]; y--) chunk.setBlockState(p.setY(y), Blocks.AIR.defaultBlockState(), 0);
            if (!chunk.getBlockState(p.setY(cap[i])).isAir()) chunk.setBlockState(p, surface, 0);
            if (!chunk.getBlockState(p.setY(cap[i] - 1)).isAir()) chunk.setBlockState(p, under, 0);
        }
    }

    /**
     * Whether lowering this column to {@code floor} could let out a river, stream or lake of the atlas: a higher channel
     * within about 48 blocks, or water within about 8. Asked of the atlas rather than of the chunk, so that the answer does
     * not stop at chunk borders.
     */
    private static boolean besideAtlasWater(int x, int g, int z, int floor) {
        Water w = Atlas.get().water;
        if (w == null) return false;
        // Water standing on a slope spreads well past its own channel, so look about 48 blocks out.
        for (int dx = -24; dx <= 24; dx += 24)
            for (int dz = -24; dz <= 24; dz += 24)
                if (w.channelAbove(x + dx + 0.5, z + dz + 0.5, floor, 24)) return true;
        for (int dx = -8; dx <= 8; dx += 8)
            for (int dz = -8; dz <= 8; dz += 8)
                if (w.column(x + dx + 0.5, z + dz + 0.5, g).fluid() != Water.NO_FLUID) return true;
        return false;
    }

    /** Rivers and lakes keep their banks: nothing within 3 blocks of water is lowered (as far as this chunk shows). */
    private static boolean nearFluid(boolean[] fluid, int x, int z) {
        for (int dz = Math.max(0, z - 3); dz <= Math.min(15, z + 3); dz++)
            for (int dx = Math.max(0, x - 3); dx <= Math.min(15, x + 3); dx++)
                if (fluid[dz << 4 | dx]) return true;
        return false;
    }
}
