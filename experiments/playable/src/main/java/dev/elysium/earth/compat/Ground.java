package dev.elysium.earth.compat;

import dev.elysium.earth.Land;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.CubeGenerator;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** Where the ground is, for data made for an ordinary world with its ground at Y 63. */
public final class Ground {
    private static final int ORDINARY = 63;
    /** No ordinary world, ours at 15 m a block included, reaches this. */
    public static final int ORDINARY_TOP = 1000;

    /** A datapack's range of heights. */
    public interface Heights {
        /** Whether it is of real heights, in metres above the sea. */
        boolean elysium$real();
    }

    private Ground() {}

    /**
     * The Y an ordinary world would have as far above or below its ground, or below its water; the same Y in one.
     * Measured from the bed of a sea, everything swimming in it counted as above ground.
     */
    public static double ordinaryY(Level level, double x, double y, double z) {
        CubeWorld cubes = CubicLevel.at(level, Mth.floor(x), Mth.floor(z));
        if (!(cubes instanceof ServerCubeWorld server)) return y;
        CubeGenerator land = server.generator();
        int blockX = Mth.floor(x), blockZ = Mth.floor(z), waterY = Land.or(land, () -> land.waterY(blockX, blockZ), Integer.MIN_VALUE);
        int top = Land.or(land, () -> land.surfaceY(blockX, blockZ), Mth.floor(y));
        // Ordinary water ends a block lower than the ground beside it.
        return y - Math.max(top, waterY == Integer.MIN_VALUE ? top : waterY + 1) + ORDINARY;
    }
}
