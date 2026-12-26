package dev.elysium.atlas.nether;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.BlockUtil;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The small station every new Nether portal stands on. It is built at the exact target column, so the trip
 * back lands close to where the traveller left. Over lava it is an island; on ground it is a paved disc.
 */
public final class Station {
    private static final int RADIUS = 7, HEADROOM = 7;

    private Station() {}

    public static BlockUtil.FoundRectangle build(ServerLevel level, BlockPos target, Direction.Axis axis) { return build(level, target, axis, true); }

    /** With {@code lit} false the frame stands empty, for a traveller to light. */
    static BlockUtil.FoundRectangle build(WorldGenLevel level, BlockPos target, Direction.Axis axis, boolean lit) {
        int cx = target.getX(), cz = target.getZ();
        NetherMap map = NetherMap.get();
        double g = map.ground(cx, cz);
        // deck = y of the floor blocks; never lower than one block clear of the lava
        int deck = Math.max(NetherMap.LAVA_Y + 1, g < 0 ? NetherMap.LAVA_Y + 8 : (int) Math.floor(map.floor(cx, cz, g)));
        Direction along = Direction.get(Direction.AxisDirection.POSITIVE, axis);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                double r = Math.sqrt(dx * dx + dz * dz);
                if (r > RADIUS + 0.4) continue;
                BlockState top = r > RADIUS - 1 ? Blocks.BLACKSTONE.defaultBlockState()
                        : (dx == 0 || dz == 0) ? Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState()
                        : ((dx * 7 + dz * 13) & 7) == 0 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
                        : Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
                level.setBlock(p.set(cx + dx, deck, cz + dz), top, 2);
                // tapering underside that reaches into the lava
                int depth = (int) Math.round((RADIUS + 1 - r) * 1.3);
                for (int d = 1; d <= depth; d++)
                    level.setBlock(p.set(cx + dx, deck - d, cz + dz), (d < 3 ? Blocks.BLACKSTONE : Blocks.BASALT).defaultBlockState(), 2);
                for (int y = 1; y <= HEADROOM; y++)
                    level.setBlock(p.set(cx + dx, deck + y, cz + dz), Blocks.AIR.defaultBlockState(), 2);
            }
        }
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                level.setBlock(p.set(cx + sx * 4, deck + 1, cz + sz * 4), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState(), 3);
                level.setBlock(p.set(cx + sx * 4, deck + 2, cz + sz * 4), Blocks.SOUL_LANTERN.defaultBlockState(), 3);
            }
        }
        // frame: 4 wide, 5 tall, inner 2 x 3, its sill level with the deck
        BlockPos base = new BlockPos(cx, deck, cz);
        for (int w = -1; w <= 2; w++)
            for (int y = 0; y <= 4; y++)
                if (w == -1 || w == 2 || y == 0 || y == 4)
                    level.setBlock(p.setWithOffset(base, along.getStepX() * w, y, along.getStepZ() * w), Blocks.OBSIDIAN.defaultBlockState(), 3);
        BlockState portal = Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, axis);
        if (lit) for (int w = 0; w <= 1; w++)
            for (int y = 1; y <= 3; y++)
                level.setBlock(p.setWithOffset(base, along.getStepX() * w, y, along.getStepZ() * w), portal, 18);
        return new BlockUtil.FoundRectangle(base.above(), 2, 3);
    }
}
