package dev.elysium.moments;

import dev.elysium.atlas.flora.Ground;
import dev.elysium.guide.ElysiumGuide;
import dev.elysium.guide.Progress;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** The lie of the land around a moment. Everything asked of the generator can be on its way still; then the answer is "no". */
final class Country {
    /** Marks animals placed here, for other mods that count or thin out wildlife. */
    static final String TAG = "elysium_moment";

    static int region(Level level, double x, double z) {
        Ground g = Ground.of(level);
        try {
            return g == null ? 0 : g.ecoregion((int) Math.floor(x), (int) Math.floor(z));
        } catch (RuntimeException late) {
            return 0;
        }
    }

    /** Whether a player's Field Guide has this animal in this region's chapter. */
    static boolean recorded(ServerPlayer player, String animal, int region) {
        Progress progress = ((AttachmentTarget) player).getAttached(ElysiumGuide.PROGRESS);
        return progress != null && progress.species().keySet().stream().anyMatch(id -> id.startsWith("elysium_fauna:" + animal + "/") && id.endsWith("/" + region));
    }

    /** Dry, walkable ground, no steeper than a slope. */
    static boolean dry(Level level, int x, int z, double slope) {
        Ground g = Ground.of(level);
        try {
            return g != null && !g.wet(x, z) && g.slope(x, z) <= slope;
        } catch (RuntimeException late) {
            return false;
        }
    }

    static boolean wet(Level level, int x, int z) {
        Ground g = Ground.of(level);
        try {
            return g != null && g.wet(x, z);
        } catch (RuntimeException late) {
            return false;
        }
    }

    /** Height above the sea, or NaN. */
    static double height(Level level, int x, int z) {
        Ground g = Ground.of(level);
        try {
            return g == null ? Double.NaN : g.elevation(x, z);
        } catch (RuntimeException late) {
            return Double.NaN;
        }
    }

    /** The first free block over the ground or water of a column, near the height expected; null if it is not loaded or has none. */
    static BlockPos top(Level level, int x, int z, double near) {
        if (Double.isNaN(near)) return null;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, (int) near + 12, z);
        if (!level.isLoaded(p)) return null;
        for (int y = p.getY(); y > near - 16; y--) {
            p.setY(y);
            if (!level.isLoaded(p)) return null;
            BlockState s = level.getBlockState(p);
            if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) continue;
            if (s.blocksMotion() || !s.getFluidState().isEmpty()) return p.above().immutable();
        }
        return null;
    }

    /** Room for a large animal to stand: solid ground, and no tree or wall in the way. */
    static BlockPos stand(ServerLevel level, int x, int z) {
        BlockPos p = top(level, x, z, height(level, x, z));
        if (p == null || !level.isPositionEntityTicking(p) || !level.getFluidState(p.below()).isEmpty()) return null;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 1; dy <= 2; dy++)
            if (level.getBlockState(p.offset(dx, dy, dz)).blocksMotion()) return null;
        return p;
    }

    /** The share of columns within reach that have a tree over them. */
    static double trees(Level level, BlockPos at, int reach) {
        int trees = 0, all = 0;
        for (int dx = -reach; dx <= reach; dx += 5) for (int dz = -reach; dz <= reach; dz += 5) {
            all++;
            for (int dy = 1; dy <= 9; dy += 2) {
                BlockState s = level.getBlockState(at.offset(dx, dy, dz));
                if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) { trees++; break; }
            }
        }
        return trees / (double) all;
    }

    private Country() {}
}
