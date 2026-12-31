package dev.elysium.timber;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The world round the cut log, as TreeShape sees it. */
final class WorldCells implements TreeShape.Cells {
    private static final Direction[] FACES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final Map<Block, Boolean> BUILT = new ConcurrentHashMap<>();

    private final ServerLevel level;
    private final BlockPos cut;
    private final PlacedLogs placed;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    WorldCells(ServerLevel level, BlockPos cut) {
        this.level = level;
        this.cut = cut;
        this.placed = PlacedLogs.of(level);
    }

    @Override
    public int at(int x, int y, int z) {
        at.setWithOffset(cut, x, y, z);
        if (!level.isLoaded(at)) return TreeShape.NONE;
        BlockState state = level.getBlockState(at);
        if (state.isAir()) return TreeShape.NONE;
        if (state.is(BlockTags.LOGS)) return placed.has(at) ? TreeShape.BUILT : wood(state);
        if (state.is(BlockTags.LEAVES)) {
            return natural(state) ? TreeShape.leaf(state.getValue(LeavesBlock.DISTANCE)) : TreeShape.NONE;
        }
        if (BUILT.computeIfAbsent(state.getBlock(), b -> built(b.defaultBlockState()))) return TreeShape.BUILT;
        return state.blocksMotion() ? TreeShape.SOLID : TreeShape.NONE;
    }

    /** Leaves that would wither without their tree; those that players place do not. */
    static boolean natural(BlockState state) {
        return state.hasProperty(LeavesBlock.DISTANCE) && !state.getValueOrElse(LeavesBlock.PERSISTENT, true);
    }

    private static int wood(BlockState state) {
        if (state.hasProperty(PipeBlock.UP) && state.hasProperty(PipeBlock.DOWN) && state.hasProperty(PipeBlock.NORTH)) {
            int arms = 0;
            for (int i = 0; i < 6; i++) if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(FACES[i]))) arms |= 1 << i;
            return TreeShape.thin(arms);
        }
        return TreeShape.full(state.hasProperty(BlockStateProperties.AXIS) ? state.getValue(BlockStateProperties.AXIS).ordinal() : 1);
    }

    private static boolean built(BlockState state) {
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS) || state.is(BlockTags.WALLS)
                || state.is(BlockTags.FENCES) || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.WOOL)) return true;
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return name.contains("brick") || name.contains("glass") || name.contains("planks") || name.contains("polished") || name.contains("concrete");
    }
}
