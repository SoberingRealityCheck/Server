package dev.elysium.earthtest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** A way on foot, found block by block and then rounded off, that a camera can be led along at an even pace. */
final class TourPath {
    interface Footing { boolean stands(int x, int y, int z); }

    private static final int[][] STEPS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private final List<Vec3> points;
    private final double[] along;

    TourPath(List<Vec3> points) {
        this.points = points;
        along = new double[points.size()];
        for (int i = 1; i < along.length; i++) along[i] = along[i - 1] + points.get(i).distanceTo(points.get(i - 1));
    }

    double length() { return along[along.length - 1]; }

    Vec3 at(double distance) {
        int i = Arrays.binarySearch(along, distance);
        if (i >= 0) return points.get(i);
        i = -i - 1;
        if (i == 0) return points.getFirst();
        if (i >= along.length) return points.getLast();
        return points.get(i - 1).lerp(points.get(i), (distance - along[i - 1]) / (along[i] - along[i - 1]));
    }

    TourPath upTo(double distance) {
        List<Vec3> kept = new ArrayList<>();
        for (int i = 0; i < along.length && along[i] < distance; i++) kept.add(points.get(i));
        kept.add(at(distance));
        return new TourPath(kept);
    }

    TourPath from(double distance) {
        List<Vec3> kept = new ArrayList<>();
        kept.add(at(distance));
        for (int i = 0; i < along.length; i++) if (along[i] > distance) kept.add(points.get(i));
        return new TourPath(kept);
    }

    /** The standing place nearest to a column, level with a place if there is one, or null. */
    static BlockPos near(Footing on, int x, int y, int z, int reach) {
        for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) for (int r = 0; r <= reach; r++)
            for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++)
                if (Math.max(Math.abs(i), Math.abs(j)) == r && on.stands(x + i, y + dy, z + j)) return new BlockPos(x + i, y + dy, z + j);
        return null;
    }

    /** The shortest way that keeps off the walls where it can, or null. */
    static TourPath find(Footing on, BlockPos from, BlockPos to, int most) {
        record Open(BlockPos at, double guess) {}
        Map<BlockPos, BlockPos> back = new HashMap<>();
        Map<BlockPos, Double> cost = new HashMap<>();
        PriorityQueue<Open> queue = new PriorityQueue<>((a, b) -> Double.compare(a.guess, b.guess));
        cost.put(from, 0.0);
        queue.add(new Open(from, 0));
        while (!queue.isEmpty() && cost.size() < most) {
            BlockPos p = queue.poll().at;
            if (p.equals(to)) return rounded(back, to);
            for (int[] s : STEPS) for (int dy = -1; dy <= 1; dy++) {
                BlockPos q = p.offset(s[0], dy, s[1]);
                if (!on.stands(q.getX(), q.getY(), q.getZ())) continue;
                if (s[0] != 0 && s[1] != 0 && (dy != 0 || !on.stands(p.getX() + s[0], p.getY(), p.getZ()) || !on.stands(p.getX(), p.getY(), p.getZ() + s[1]))) continue;
                double c = cost.get(p) + Math.hypot(s[0], s[1]) + (dy == 0 ? 0 : 0.5);
                for (int[] n : STEPS) if (!on.stands(q.getX() + n[0], q.getY(), q.getZ() + n[1])) c += 0.25;
                if (c >= cost.getOrDefault(q, Double.MAX_VALUE)) continue;
                cost.put(q, c);
                back.put(q, p);
                queue.add(new Open(q, c + Math.sqrt(q.distSqr(to))));
            }
        }
        return null;
    }

    private static TourPath rounded(Map<BlockPos, BlockPos> back, BlockPos to) {
        List<Vec3> way = new ArrayList<>();
        for (BlockPos p = to; p != null; p = back.get(p)) way.add(0, Vec3.atBottomCenterOf(p));
        for (int pass = 0; pass < 4; pass++) {
            List<Vec3> next = new ArrayList<>(way);
            for (int i = 1; i < way.size() - 1; i++) next.set(i, way.get(i - 1).add(way.get(i).scale(2)).add(way.get(i + 1)).scale(0.25));
            way = next;
        }
        return new TourPath(way);
    }
}
