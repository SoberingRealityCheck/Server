package dev.elysium.mounts.client;

import dev.elysium.mounts.ElysiumMounts;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** The animal's own eyes: which way, near the one it was told, it can go on without running into something. */
final class Pilot {
    /** The heading to take, how many blocks that way are clear, how many the way it faces now, and whether a road decided it. */
    record Way(float yaw, float clear, float ahead, boolean road) {}

    private static final int NONE = Integer.MIN_VALUE;
    private static final int SPREAD = 10, SIDES = 8;         // degrees between two looks, and looks to either side
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();

    private Pilot() {}

    static boolean onRoad(AbstractHorse m) {
        return m.level().getBlockState(BlockPos.containing(m.getX(), m.getY() - 0.4, m.getZ())).is(ElysiumMounts.ROAD);
    }

    static Way look(AbstractHorse m, float want, int far) {
        boolean road = onRoad(m);
        float ahead = walk(m, m.getYRot(), far).clear();
        float best = want, bestClear = 0;
        double least = 1e9;
        boolean led = false;
        for (int i = -SIDES; i <= SIDES; i++) {
            float yaw = want + i * SPREAD;
            Path p = walk(m, yaw, far);
            double cost = p.wet() * 0.12                                                    // it swims, but would sooner not
                    + Math.abs(i) * 0.16 + Math.abs(Mth.wrapDegrees(yaw - m.getYRot())) * 0.004 + (far - p.clear()) * 9.0 / far;
            if (road) cost -= p.paved() * 5.0 / far;
            if (cost < least) { least = cost; best = yaw; bestClear = p.clear(); led = road && p.paved() > far / 2; }
        }
        return new Way(best, bestClear, ahead, led);
    }

    private record Path(int clear, int paved, int wet) {}

    /** Goes one way in thought, as far as there is ground under the whole animal and room for it and its rider. */
    private static Path walk(AbstractHorse m, float yaw, int far) {
        double dx = -Mth.sin(yaw * Mth.DEG_TO_RAD), dz = Mth.cos(yaw * Mth.DEG_TO_RAD);
        int up = Mth.floor(m.maxUpStep() + 0.01f), y = Mth.floor(m.getY() + 0.01), paved = 0, wet = 0;
        for (int d = 1; d <= far; d++) {
            double x = m.getX() + dx * d, z = m.getZ() + dz * d;
            int ground = ground(m.level(), x, y, z, up);
            if (ground == NONE || !side(m.level(), x - dz * 0.6, ground, z + dx * 0.6, up) || !side(m.level(), x + dz * 0.6, ground, z - dx * 0.6, up)) return new Path(d - 1, paved, wet);
            y = ground;
            BlockState under = m.level().getBlockState(AT.set(Mth.floor(x), y - 1, Mth.floor(z)));
            if (under.is(ElysiumMounts.ROAD)) paved++;
            else if (under.getFluidState().is(FluidTags.WATER)) wet++;
        }
        return new Path(far, paved, wet);
    }

    /** The first free block above the ground at a place, no more than a step above y and no deeper below it than is safe. */
    private static int ground(Level level, double x, int y, double z, int up) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (!open(level, bx, y + up, bz)) return NONE;
        for (int h = y + up - 1; h >= y - 5; h--) {
            BlockState s = level.getBlockState(AT.set(bx, h, bz));
            if (s.getFluidState().is(FluidTags.LAVA)) return NONE;
            if (s.getFluidState().is(FluidTags.WATER) || !passable(level, s))
                return open(level, bx, h + 1, bz) && open(level, bx, h + 2, bz) && open(level, bx, h + 3, bz) ? h + 1 : NONE;
        }
        return NONE;
    }

    private static boolean side(Level level, double x, int y, double z, int up) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        return open(level, bx, y + 1, bz) && open(level, bx, y + 2, bz) && ground(level, x, y, z, up) != NONE;
    }

    private static boolean open(Level level, int x, int y, int z) { return passable(level, level.getBlockState(AT.set(x, y, z))); }

    private static boolean passable(Level level, BlockState s) {
        // Leaves give way in this pack (Soft Leaves).
        return s.isAir() || s.is(BlockTags.LEAVES) || s.getCollisionShape(level, AT).isEmpty();
    }
}
