package dev.elysium.earth.compat;

import dev.elysium.earth.Land;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;

/** What mods that ask a level for its height or sea level should hear in a cubic one, where the answers are the empty carrier's. */
public final class Limits {
    /** -Delysium.compat=false leaves the other mods as they are, to see what they do without. */
    public static final boolean ON = !"false".equals(System.getProperty("elysium.compat"));

    private Limits() {}

    public static boolean cubic(Object level) { return of(level) != null; }

    private static CubeWorld of(Object level) {
        if (level instanceof Level plain) return CubicLevel.of(plain);
        return level instanceof ServerLevelAccessor view ? CubicLevel.of(view.getLevel()) : null;
    }

    /**
     * The sea level a spawn rule should use at a place: just over the water there, or over the ground where it is dry.
     * Lakes and rivers lie at any height on a real map.
     */
    public static int seaLevel(LevelAccessor level, BlockPos pos, int vanilla) {
        if (!(of(level) instanceof ServerCubeWorld cubes)) return vanilla;
        var ground = cubes.generator();
        return Land.or(ground, () -> Math.max(ground.surfaceY(pos.getX(), pos.getZ()), ground.waterY(pos.getX(), pos.getZ())) + 1, pos.getY());
    }

    /** A height saved in 12 bits of a packed position, put back within reach of the creature that saved it. */
    public static BlockPos unwrap(BlockPos saved, double near) {
        return saved == null ? null : saved.above((int) Math.round((near - saved.getY()) / 4096) * 4096);
    }

    /** Makes sure the blocks round a place can be read now. Does nothing in an ordinary level. */
    public static void load(Level level, BlockPos pos) {
        if (of(level) instanceof ServerCubeWorld cubes && CubeWorld.inRange(pos.getY())) cubes.loadAround(pos);
    }
}
