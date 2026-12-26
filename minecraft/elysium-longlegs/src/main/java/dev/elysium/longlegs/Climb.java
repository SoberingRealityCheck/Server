package dev.elysium.longlegs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;

/**
 * A way for something that climbs: any open cell with something solid within a leg's length of it, floor, wall,
 * ceiling or cable alike. Plain A* over blocks, cut off early; if the goal can't be had it goes as near as it can.
 */
final class Climb {
    private static final int HOLD = 5, LOOKS = 5000;
    /** A little greed: the far side of a wall is found in far fewer looks. */
    private static final double GREED = 1.3;

    private record Node(long at, int gone, double guess) {}

    static boolean holds(Level level, BlockPos p) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.values()) {
            for (int i = 1; i <= HOLD; i++) {
                if (!Longlegs.open(level, q.setWithOffset(p, d.getStepX() * i, d.getStepY() * i, d.getStepZ() * i))) return true;
            }
        }
        // Or round a lip: something solid corner to corner, to get over the top of a wall.
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            if (!Longlegs.open(level, q.setWithOffset(p, x, y, z))) return true;
        }
        return false;
    }

    static List<BlockPos> way(Level level, BlockPos from, BlockPos to) {
        PriorityQueue<Node> queue = new PriorityQueue<>((a, b) -> Double.compare(a.guess, b.guess));
        HashMap<Long, Long> came = new HashMap<>();
        queue.add(new Node(from.asLong(), 0, Math.sqrt(from.distSqr(to))));
        came.put(from.asLong(), from.asLong());
        long best = from.asLong();
        double nearest = from.distSqr(to);
        for (int looks = 0; looks < LOOKS && !queue.isEmpty(); looks++) {
            Node node = queue.poll();
            BlockPos p = BlockPos.of(node.at);
            double d2 = p.distSqr(to);
            if (d2 < nearest) {
                nearest = d2;
                best = node.at;
            }
            if (d2 < 1.5) break;
            for (Direction d : Direction.values()) {
                BlockPos next = p.relative(d);
                if (came.containsKey(next.asLong()) || !level.isLoaded(next) || !Longlegs.open(level, next) || !holds(level, next)) continue;
                came.put(next.asLong(), node.at);
                queue.add(new Node(next.asLong(), node.gone + 1, node.gone + 1 + GREED * Math.sqrt(next.distSqr(to))));
            }
        }
        List<BlockPos> way = new ArrayList<>();
        for (long at = best; at != from.asLong(); at = came.get(at)) way.add(BlockPos.of(at));
        Collections.reverse(way);
        return way;
    }
}
