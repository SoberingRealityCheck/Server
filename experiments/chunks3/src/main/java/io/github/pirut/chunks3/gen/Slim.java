package io.github.pirut.chunks3.gen;

import java.util.List;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Something too thin for the voxels of a far column: an upright post, or a blade that turns about a level axle. The far
 * view draws it at its true width, and never thinner than a pixel, so it neither swells to a voxel nor flickers out.
 * It is only seen: it gives no cover and hides nothing.
 *
 * @param x where it stands from the column's corner, in blocks; a blade's root
 * @param y its foot, or a blade's root, in blocks
 * @param code a post's width in quarters of a block, or {@link #BLADE}
 * @param shape a post's height in sixteenths of a block, or a blade's yaw (6 bits), turn (7) and length in blocks (7)
 */
public record Slim(int x, int y, int z, int code, int shape, BlockState state) {
    public static final int BLADE = 63, YAWS = 64, TURNS = 128, INTS = 4;

    /** Takes what stands in a box, at true positions. */
    public interface Out { void add(Slim slim); }

    public static Slim post(int x, int y, int z, double width, double height, BlockState state) {
        return new Slim(x, y, z, Math.clamp(Math.round(width * 4), 1, BLADE - 1), Math.clamp(Math.round(height * 16), 1, 0xFFFFF), state);
    }

    /**
     * @param yaw which way the axle points, from +x towards +z, in radians
     * @param turn how far the blade is turned up from level, which is the way (-sin yaw, cos yaw)
     */
    public static Slim blade(int x, int y, int z, double yaw, double turn, double length, BlockState state) {
        return new Slim(x, y, z, BLADE, steps(yaw, YAWS) | steps(turn, TURNS) << 6 | Math.clamp(Math.round(length), 1, 127) << 13, state);
    }
    private static int steps(double angle, int of) { return Math.floorMod(Math.round(angle / (2 * Math.PI) * of), of); }

    /** The highest it reaches, in blocks. */
    public int top() { return y + (code == BLADE ? shape >>> 13 : (shape + 15) / 16); }

    /** As sent: {@link #INTS} ints each. */
    static int[] pack(List<Slim> all, int x0, int z0) {
        int[] out = new int[all.size() * INTS];
        int at = 0;
        for (Slim s : all) {
            out[at++] = s.x - x0 | s.z - z0 << 16;
            out[at++] = s.y;
            out[at++] = s.code << 20 | s.shape;
            out[at++] = Block.getId(s.state);
        }
        return out;
    }

    public static Slim read(int[] packed, int index) {
        int at = index * INTS;
        return new Slim(packed[at] & 0xFFFF, packed[at + 1], packed[at] >>> 16, packed[at + 2] >>> 20, packed[at + 2] & 0xFFFFF, Block.stateById(packed[at + 3]));
    }

    /** The highest any of them reaches, or {@link Integer#MIN_VALUE}. */
    public static int top(int[] packed) {
        int top = Integer.MIN_VALUE;
        for (int i = 0; i < packed.length / INTS; i++) top = Math.max(top, read(packed, i).top());
        return top;
    }
}
