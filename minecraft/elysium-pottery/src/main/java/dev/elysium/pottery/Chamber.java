package dev.elysium.pottery;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The room above a firebox, of any shape, found by walking through it. Whole blocks are its walls. Trapdoors, doors, gates and
 * bars are wall too, but open ones let air in. If the walk gets out, the pots stand in an open fire.
 *
 * @param pots each pot in it, and how many steps it is from the fire
 */
record Chamber(boolean closed, int cells, List<BlockPos> openings, Map<BlockPos, Integer> pots) {
    private static final int MOST = 48, OPEN_REACH = 2;

    static Chamber above(Level level, BlockPos firebox) {
        Map<BlockPos, Integer> seen = new HashMap<>(), pots = new HashMap<>();
        List<BlockPos> openings = new ArrayList<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        BlockPos start = firebox.above();
        if (wall(level, start)) return new Chamber(true, 0, openings, pots);
        seen.put(start, 1);
        next.add(start);
        boolean closed = true;
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            int steps = seen.get(at);
            if (level.getBlockEntity(at) instanceof PotEntity p && p.pot() != null) pots.put(at, steps);
            for (Direction d : Direction.values()) {
                BlockPos to = at.relative(d);
                if (to.equals(firebox) || seen.containsKey(to) || openings.contains(to)) continue;
                if (!level.isLoaded(to)) { closed = false; continue; }
                Boolean shutter = shutter(level.getBlockState(to));
                if (shutter != null) { if (shutter) openings.add(to); continue; }
                if (wall(level, to)) continue;
                if (seen.size() >= MOST) { closed = false; break; }
                seen.put(to, steps + 1);
                next.add(to);
            }
            if (!closed) break;
        }
        if (closed) return new Chamber(true, seen.size(), openings, pots);
        pots.clear();                                                                       // only what stands right by the fire
        for (BlockPos at : BlockPos.betweenClosed(firebox.offset(-1, 0, -1), firebox.offset(1, OPEN_REACH, 1)))
            if (level.getBlockEntity(at) instanceof PotEntity p && p.pot() != null) pots.put(at.immutable(), Math.max(1, at.distManhattan(firebox)));
        return new Chamber(false, 8, List.of(start), pots);
    }

    private static boolean wall(Level level, BlockPos at) { return level.getBlockState(at).isCollisionShapeFullBlock(level, at); }

    /** Null for what isn't one; otherwise whether air gets through. */
    private static Boolean shutter(BlockState s) {
        if (s.getBlock() instanceof IronBarsBlock) return true;
        if (s.getBlock() instanceof TrapDoorBlock || s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock) return s.getValue(BlockStateProperties.OPEN);
        return null;
    }

    /** How starved of air the fire is. */
    float smoke() {
        if (!closed) return .72f;
        return switch (openings.size()) { case 0 -> .92f; case 1 -> .5f; case 2 -> .2f; default -> .06f; };
    }
}
