package dev.elysium.atlas;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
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
    private static final int TILE = 1024, SEG = 8;      // x0 z0 x1 z1 halfWidth0 halfWidth1 level0 level1 (upstream first)
    private static final int MAX_CUT = 8;               // blocks of bank a creek may cut through
    private static final int MAX_SAG = 3;               // blocks the ground may dip below the baked level
    private static final float[] NONE = new float[0];

    private final Path dir;
    private final ConcurrentHashMap<Long, float[]> tiles = new ConcurrentHashMap<>();

    Creeks(Path dir) { this.dir = dir; }

    private float[] tile(int tx, int tz) {
        return tiles.computeIfAbsent((long) tx << 32 ^ (tz & 0xffffffffL), k -> {
            Path f = dir.resolve(tx + "_" + tz + ".bin.gz");
            if (!Files.exists(f)) return NONE;
            try (InputStream in = new GZIPInputStream(Files.newInputStream(f))) {
                ByteBuffer b = ByteBuffer.wrap(new DataInputStream(in).readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
                float[] s = new float[b.remaining() / 4];
                b.asFloatBuffer().get(s);
                return s;
            } catch (IOException e) {
                Atlas.LOG.error("Creek tile {} unreadable, treating as dry", f, e);
                return NONE;
            }
        });
    }

    /** Cuts the creeks crossing one chunk. */
    public void carve(ChunkAccess chunk) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        float[] seg = tile(Math.floorDiv(x0, TILE), Math.floorDiv(z0, TILE));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int[] water = null, depth = null, bank = null;
        for (int o = 0; o < seg.length; o += SEG) {
            float ax = seg[o], az = seg[o + 1], bx = seg[o + 2], bz = seg[o + 3];
            float reach = Math.max(seg[o + 4], seg[o + 5]) + 1.5f;
            if (Math.max(ax, bx) + reach < x0 || Math.min(ax, bx) - reach > x0 + 16
                    || Math.max(az, bz) + reach < z0 || Math.min(az, bz) - reach > z0 + 16) continue;
            if (water == null) {
                water = new int[256]; depth = new int[256]; bank = new int[256];
                java.util.Arrays.fill(water, Integer.MAX_VALUE);
                java.util.Arrays.fill(bank, Integer.MIN_VALUE);
            }
            float la = seg[o + 6], lb = seg[o + 7];
            double dx = bx - ax, dz = bz - az, len2 = dx * dx + dz * dz;
            for (int i = 0; i < 256; i++) {
                double x = x0 + (i & 15) + 0.5, z = z0 + (i >> 4) + 0.5;
                double t = len2 > 0 ? Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / len2)) : 0;
                double d = Math.hypot(x - ax - t * dx, z - az - t * dz);
                double hw = seg[o + 4] + t * (seg[o + 5] - seg[o + 4]);
                int level = (int) Math.round(la + t * (lb - la));
                if (d <= hw) {
                    water[i] = Math.min(water[i], level);
                    depth[i] = Math.max(depth[i], hw >= 2 ? 2 : 1);
                } else if (d <= hw + 1.5) bank[i] = Math.max(bank[i], level);
            }
        }
        if (water == null) return;
        BlockState wet = Blocks.WATER.defaultBlockState(), bed = Blocks.GRAVEL.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (int i = 0; i < 256; i++) {
            if (water[i] == Integer.MAX_VALUE && bank[i] == Integer.MIN_VALUE) continue;
            int x = i & 15, z = i >> 4;
            int g = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            p.set(x0 + x, g + 1, z0 + z);
            if (!chunk.getFluidState(p).isEmpty()) continue;          // already a river, lake or sea
            if (water[i] != Integer.MAX_VALUE) {
                int top = Math.min(water[i], g);                      // never above the ground it replaces
                if (g - top > MAX_CUT || water[i] - g > MAX_SAG) continue;   // a ridge, or a deep hollow
                for (int y = g; y > top; y--) chunk.setBlockState(p.setY(y), air, 0);
                for (int y = top; y > top - depth[i]; y--) chunk.setBlockState(p.setY(y), wet, 0);
                chunk.setBlockState(p.setY(top - depth[i]), bed, 0);
            } else if (g < bank[i] && bank[i] - g <= 3) {             // hold the water where the ground drops away
                BlockState soil = chunk.getBlockState(p.setY(g));
                for (int y = g + 1; y <= bank[i]; y++) chunk.setBlockState(p.setY(y), soil, 0);
            }
        }
    }
}
