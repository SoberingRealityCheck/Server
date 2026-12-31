package dev.elysium.heat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** How far out over lava a place is. */
final class OpenLava {
    /** Blocks to the nearest cool place, and how strong the heat is when that is the nearest. */
    private static final int[] RINGS = {6, 12, 18, 24};
    private static final double[] STRENGTH = {0, 0.3, 0.6, 0.85};
    private static final int AROUND = 12, DEEP = 80;

    private OpenLava() {}

    /** 0 near anything that isn't lava, 1 with nothing else for {@code RINGS}' last. */
    static double exposure(ServerLevel level, BlockPos at) {
        if (!lava(level, at.getX(), at.getY(), at.getZ())) return 0;
        for (int r = 0; r < RINGS.length; r++)
            for (int k = 0; k < AROUND; k++) {
                double a = 2 * Math.PI * (k + 0.5 * (r & 1)) / AROUND;
                if (!lava(level, at.getX() + (int) Math.round(RINGS[r] * Math.cos(a)), at.getY(), at.getZ() + (int) Math.round(RINGS[r] * Math.sin(a)))) return STRENGTH[r];
            }
        return 1;
    }

    /** Whether the first thing under a point is lava. Land that isn't loaded counts as cool. */
    private static boolean lava(ServerLevel level, int x, int y, int z) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
        for (int low = Math.max(level.getMinY(), y - DEEP); p.getY() >= low; p.move(0, -1, 0)) {
            BlockState b = chunk.getBlockState(p);
            // fire, vines and the like give no shelter
            if (!b.getFluidState().isEmpty()) return b.getFluidState().is(FluidTags.LAVA);
            if (b.blocksMotion()) return false;
        }
        return false;
    }
}
