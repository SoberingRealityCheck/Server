package dev.elysium.earth.compat;

import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeKey;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The cubes round a place, gathered on the thread that owns them so that another thread can read them. A cubic level answers
 * only its own thread; every other one is told that nothing is loaded. What the gathered cubes hold may still change while it
 * is read, as with vanilla's chunks. Light is reckoned from the open sky alone.
 */
public final class Surroundings {
    private final Map<Long, Cube> cubes = new HashMap<>();
    private final Map<Long, int[]> tops = new HashMap<>();

    private Surroundings() {}

    /** Null in an ordinary level, or when asked from a thread that may not look. */
    public static Surroundings gather(Level level, BlockPos centre, int radius) {
        CubeWorld world = Limits.ON ? CubicLevel.of(level) : null;
        if (world == null || !world.isOwnerThread()) return null;
        Surroundings found = new Surroundings();
        for (int x = centre.getX() - radius >> 4; x <= centre.getX() + radius >> 4; x++) {
            for (int z = centre.getZ() - radius >> 4; z <= centre.getZ() + radius >> 4; z++) {
                int[] column = world.columnTops(x, z);
                if (column != null) found.tops.put(CubeKey.column(x, z), column);
                for (int y = centre.getY() - radius >> 4; y <= centre.getY() + radius >> 4; y++) {
                    long key = CubeKey.pack(x, y, z);
                    Cube cube = world.cube(key);
                    if (cube != null) found.cubes.put(key, cube);
                }
            }
        }
        return found;
    }

    public BlockState getBlockState(BlockPos pos) {
        Cube cube = cubes.get(CubeKey.ofBlock(pos));
        return cube == null ? CubeWorld.UNLOADED : cube.get(pos.getX(), pos.getY(), pos.getZ());
    }

    /** The first height with nothing but open sky from there up. */
    public int height(int x, int z) {
        int[] column = tops.get(CubeKey.column(x >> 4, z >> 4));
        return column == null ? CubeWorld.MIN_Y : column[(z & 15) << 4 | (x & 15)] + 1;
    }

    public boolean canSeeSky(BlockPos pos) { return pos.getY() >= height(pos.getX(), pos.getZ()); }
}
