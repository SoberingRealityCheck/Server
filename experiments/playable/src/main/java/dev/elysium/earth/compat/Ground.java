package dev.elysium.earth.compat;

import dev.elysium.earth.Land;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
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

    /** The Y an ordinary world would have as far above or below its ground; the same Y in one. */
    public static double ordinaryY(Level level, double x, double y, double z) {
        CubeWorld cubes = CubicLevel.at(level, Mth.floor(x), Mth.floor(z));
        return cubes instanceof ServerCubeWorld server ? y - Land.or(server.generator(), () -> server.generator().surfaceY(Mth.floor(x), Mth.floor(z)), Mth.floor(y)) + ORDINARY : y;
    }
}
