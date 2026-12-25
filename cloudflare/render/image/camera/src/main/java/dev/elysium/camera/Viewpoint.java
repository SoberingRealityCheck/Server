package dev.elysium.camera;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Finds a place to stand near a shot's x,z that shows the region instead of a tree trunk.
 * Tries a grid of dry spots and 16 directions, and scores each by what a fan of rays hits:
 * something within 5 blocks is bad, scenery 10 to 64 blocks away is best, open sky is nearly as good.
 */
final class Viewpoint {
    private static final int STEP = 6, YAWS = 16, REACH = 64;
    private static final float[] PITCHES = {-6, 3, 12, 22};

    static double pick(ClientLevel level, ElysiumCamera.Shot s, ElysiumCamera.Shot avoid) {
        double bx = s.x, bz = s.z, best = -1e9;
        float byaw = s.yaw != null ? s.yaw : 180;
        int centre = ground(level, (int) Math.floor(s.x), (int) Math.floor(s.z));
        for (int dx = -s.pick; dx <= s.pick; dx += STEP) for (int dz = -s.pick; dz <= s.pick; dz += STEP) {
            if (dx * dx + dz * dz > s.pick * s.pick) continue;
            int x = (int) Math.floor(s.x) + dx, z = (int) Math.floor(s.z) + dz;
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            if (avoid != null && Math.hypot(x - avoid.x, z - avoid.z) < 20) continue;
            int g = ground(level, x, z);
            if (!level.getBlockState(new BlockPos(x, g - 1, z)).getFluidState().isEmpty()) continue;
            double y = g + (s.dy != null ? s.dy : 1) + 1.62;
            if (solid(level, x, (int) Math.floor(y), z)) continue;
            // A distant view needs open sky overhead, not just a gap between trunks under the crowns.
            if (s.open && level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > g) continue;
            for (int i = 0; i < YAWS; i++) {
                float yaw = i * 360f / YAWS;
                double score = s.high * Math.max(-20, Math.min(20, g - centre)) / 20.0;
                int n = 0; double sum = 0;
                for (float pitch : PITCHES) for (int k = -3; k <= 3; k++, n++) sum += value(cast(level, x + 0.5, y, z + 0.5, yaw + k * 11f, pitch), s.open);
                score += sum / n;
                if (score > best) { best = score; bx = x + 0.5; bz = z + 0.5; byaw = yaw; }
            }
        }
        s.x = bx; s.z = bz; s.yaw = byaw; s.picked = true;
        return best;
    }

    /** With `open` (distant views) only long rays score well, so a crown 15 blocks away no longer counts as scenery. */
    private static double value(double d, boolean open) {
        if (open) return d < 12 ? -2 : d < 30 ? 0 : d / REACH;
        if (d < 5) return -2;
        if (d < 10) return 0.1;
        return d >= REACH ? 0.85 : 0.5 + d / REACH / 2;
    }

    private static double cast(ClientLevel level, double x, double y, double z, float yaw, float pitch) {
        double a = Math.toRadians(yaw), p = Math.toRadians(pitch), c = Math.cos(p);
        double dx = -Math.sin(a) * c, dy = -Math.sin(p), dz = Math.cos(a) * c;
        for (double d = 1; d < REACH; d += d < 12 ? 0.7 : 1.5)
            if (solid(level, (int) Math.floor(x + dx * d), (int) Math.floor(y + dy * d), (int) Math.floor(z + dz * d))) return d;
        return REACH;
    }

    private static boolean solid(ClientLevel level, int x, int y, int z) {
        BlockState b = level.getBlockState(new BlockPos(x, y, z));
        return !b.isAir() && (b.is(BlockTags.LEAVES) || b.is(BlockTags.LOGS) || b.blocksMotion() || !b.getFluidState().isEmpty());
    }

    /** First free Y above the soil under x,z, looking through trees. */
    static int ground(ClientLevel level, int x, int z) {
        int g = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        while (g > level.getMinY() + 1) {
            BlockState b = level.getBlockState(new BlockPos(x, g - 1, z));
            if (b.isAir() || b.is(BlockTags.LEAVES) || b.is(BlockTags.LOGS)) g--; else break;
        }
        return g;
    }
}
