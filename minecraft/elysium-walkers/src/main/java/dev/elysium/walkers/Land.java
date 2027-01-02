package dev.elysium.walkers;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * What a walker feels of the solid shapes around it, whatever they are made of: where there is a top to stand on with room over it, and
 * whether a space is free. Soft things, which a walker pushes through, don't count.
 */
final class Land {
    /** How much room a foot needs over the ground it stands on. */
    private static final double HEAD = 0.9;

    private final ServerLevel level;
    /** Ships and other walkers near enough to step on. */
    List<ServerSubLevel> decks = List.of();
    private final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

    Land(ServerLevel level) { this.level = level; }

    /** Height of the ground a sole would rest on around {@code near}, or NaN if there is none within reach. {@code firm}: there must be ground under the middle too. A foot that already stands may rest on an edge. */
    double ground(double sole, double x, double z, double near, double up, double down, boolean firm) {
        double best = Double.NaN;
        // The middle and, all round, a little more than the sole, as the shin over it is a whole block thick.
        double wide = Math.max(sole, 0.5) + 0.2;
        for (int i = 0; i < 9; i++) {
            double way = i * Math.PI / 4, out = i == 0 ? 0 : i % 2 == 0 ? wide : 1.25 * wide;
            double y = top(x + out * Math.cos(way), z + out * Math.sin(way), near + up, near - down);
            if (firm && i == 0 && Double.isNaN(y) && sole < 0.6) return Double.NaN;
            if (!Double.isNaN(y) && !(y <= best)) best = y;
        }
        return best;
    }

    /** The highest solid top at or under {@code high}, of the land or of a deck, or NaN. */
    double top(double x, double z, double high, double low) {
        double best = land(x, z, high, low);
        for (ServerSubLevel d : decks) { double y = top(d, x, z, high, low); if (!Double.isNaN(y) && !(y <= best)) best = y; }
        return best;
    }

    double top(ServerSubLevel deck, double x, double z, double high, double low) {
        if (deck.isRemoved()) return Double.NaN;
        boolean clear = false;
        for (double y = high; y >= low; y -= 0.25) {
            Vector3d in = deck.logicalPose().transformPositionInverse(new Vector3d(x, y, z), new Vector3d());
            BlockPos at = BlockPos.containing(in.x, in.y, in.z);
            BlockState state = level.getBlockState(at);
            VoxelShape shape = state.isAir() ? null : state.getCollisionShape(level, at);
            if (shape == null || shape.isEmpty() || in.y - at.getY() > shape.max(Direction.Axis.Y)) { clear = true; continue; }
            if (clear) return deck.logicalPose().transformPosition(new Vector3d(in.x, at.getY() + shape.max(Direction.Axis.Y), in.z), in).y;
        }
        return Double.NaN;
    }

    private double land(double x, double z, double high, double low) {
        p.set(Mth.floor(x), Mth.floor(high + HEAD), Mth.floor(z));
        if (!level.isLoaded(p)) return Double.NaN;
        double dx = x - p.getX(), dz = z - p.getZ(), roof = high + HEAD + 1;
        for (int y = p.getY(); y >= Mth.floor(low) - 1; y--) {
            p.setY(y);
            BlockState state = level.getBlockState(p);
            if (state.isAir() || Soft.is(state)) continue;
            VoxelShape shape = state.getCollisionShape(level, p);
            if (shape.isEmpty()) continue;
            double t = shape.max(Direction.Axis.Y, dx, dz);
            if (t == Double.NEGATIVE_INFINITY) continue;
            // Inside a wall or a trunk there is no top to stand on, however many blocks it is made of.
            if (y + t <= high && roof - y - t >= HEAD) return y + t < low ? Double.NaN : y + t;
            roof = y + Math.max(0, shape.min(Direction.Axis.Y, dx, dz));
        }
        return Double.NaN;
    }

    /** Whether anything solid is in this block. */
    boolean solid(int x, int y, int z) {
        p.set(x, y, z);
        BlockState state = level.getBlockState(p);
        return !state.isAir() && !Soft.is(state) && !state.getCollisionShape(level, p).isEmpty();
    }

    /** Whether nothing solid is in this box. */
    boolean free(double x0, double y0, double z0, double x1, double y1, double z1) {
        for (int x = Mth.floor(x0); x <= Mth.floor(x1); x++) for (int z = Mth.floor(z0); z <= Mth.floor(z1); z++) for (int y = Mth.floor(y0) - 1; y <= Mth.floor(y1); y++) {
            p.set(x, y, z);
            BlockState state = level.getBlockState(p);
            if (state.isAir() || Soft.is(state)) continue;
            if (state.isCollisionShapeFullBlock(level, p)) { if (y + 1 > y0) return false; continue; }
            VoxelShape shape = state.getCollisionShape(level, p);
            if (shape.isEmpty()) continue;
            for (AABB b : shape.toAabbs()) if (b.minX + x < x1 && b.maxX + x > x0 && b.minY + y < y1 && b.maxY + y > y0 && b.minZ + z < z1 && b.maxZ + z > z0) return false;
        }
        return true;
    }

    /** Whether a bar this thick fits between two points. */
    boolean free(Vector3dc a, Vector3dc b, double r) {
        int n = (int) Math.ceil(a.distance(b) / 0.8);
        for (int i = 0; i <= n; i++) {
            double t = n == 0 ? 0 : (double) i / n, x = Mth.lerp(t, a.x(), b.x()), y = Mth.lerp(t, a.y(), b.y()), z = Mth.lerp(t, a.z(), b.z());
            if (!free(x - r, y - r, z - r, x + r, y + r, z + r)) return false;
        }
        return true;
    }
}
