package dev.elysium.guide;

import dev.elysium.atlas.flora.Ground;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Reads the country around an animal from the blocks there, so it holds for any terrain and any region. */
final class Habitat {
    private static final int REACH = 15, STEP = 3, UP = 12, DOWN = 10;

    /** Shares of the columns around a place, 0 to 1, and how far it stands above the land about it. */
    private record Country(double trees, double water, double rock, double sand, double snow, double rise) {}

    static boolean any(Entity e, List<String> kinds) {
        Country c = around(e.level(), ground(e));
        return c != null && kinds.stream().anyMatch(k -> is(c, k));
    }

    private static boolean is(Country c, String kind) {
        return switch (kind) {
            case "woods" -> c.trees > 0.3;
            case "edge" -> c.trees > 0.05 && c.trees < 0.65;
            case "open" -> c.trees < 0.1 && c.water < 0.6;
            case "water" -> c.water > 0.03;
            case "rock" -> c.rock > 0.12;
            case "ridge" -> c.rise > 3;
            case "dry" -> c.sand > 0.25 || c.trees < 0.08 && c.water == 0 && c.rock + c.sand > 0.08;
            case "snow" -> c.snow > 0.2;
            default -> false;
        };
    }

    /** The land under a bird on the wing counts as where it is. */
    private static BlockPos ground(Entity e) {
        BlockPos.MutableBlockPos p = e.blockPosition().mutable();
        for (int i = 0; i < 64 && e.level().isLoaded(p) && open(e.level().getBlockState(p)) && e.level().getFluidState(p).isEmpty(); i++) p.move(0, -1, 0);
        return p.above();
    }

    private static boolean open(BlockState s) { return s.isAir() || !s.blocksMotion() || s.is(BlockTags.LEAVES); }

    private static Country around(Level level, BlockPos at) {
        int columns = 0, trees = 0, water = 0, rock = 0, sand = 0, snow = 0, low = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -REACH; dx <= REACH; dx += STEP) for (int dz = -REACH; dz <= REACH; dz += STEP) {
            p.set(at.getX() + dx, at.getY(), at.getZ() + dz);
            if (!level.isLoaded(p)) continue;
            columns++;
            boolean tree = false, wet = false, white = false;
            BlockState floor = Blocks.AIR.defaultBlockState();
            int y = at.getY() + UP;
            for (; y >= at.getY() - DOWN; y--) {
                BlockState s = level.getBlockState(p.setY(y));
                if (s.isAir()) continue;
                if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) { tree = true; continue; }
                if (s.getFluidState().is(FluidTags.WATER)) { wet = true; break; }
                if (s.is(Blocks.SNOW) || s.is(BlockTags.SNOW)) white = true;
                if (s.blocksMotion()) { floor = s; break; }
            }
            if (tree) trees++;
            if (wet) water++;
            if (white) snow++;
            if (floor.is(BlockTags.BASE_STONE_OVERWORLD) || floor.is(BlockTags.STONE_ORE_REPLACEABLES) || floor.is(Blocks.SANDSTONE)
                    || floor.is(Blocks.RED_SANDSTONE) || floor.is(Blocks.GRAVEL) || floor.is(BlockTags.TERRACOTTA)) rock++;
            if (floor.is(BlockTags.SAND) || floor.is(Blocks.COARSE_DIRT) || floor.is(BlockTags.TERRACOTTA)) sand++;
            if (Math.max(Math.abs(dx), Math.abs(dz)) == REACH) low += at.getY() - y - 1;
        }
        if (columns < 40) return null;
        int rim = 4 * (2 * REACH / STEP);
        double rise = (double) low / rim, n = columns;
        Ground earth = Ground.of(level);
        if (earth != null) {
            try { rise = Math.max(rise, earth.shelter(at.getX(), at.getZ()) * -8); } catch (RuntimeException e) { /* that land is still on its way */ }
        }
        return new Country(trees / n, water / n, rock / n, sand / n, snow / n, rise);
    }

    private Habitat() {}
}
