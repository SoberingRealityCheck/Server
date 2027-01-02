package dev.elysium.mounts.client;

import dev.elysium.mounts.Deck;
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
    /**
     * The heading to take, how many blocks that way are clear, how many the way it faces now and whether a drop ends those,
     * whether a road decided it, and how much the ground goes up and down on the way.
     */
    record Way(float yaw, float clear, float ahead, boolean drop, boolean road, int rough) {}

    private static final int NONE = Integer.MIN_VALUE, DROP = NONE + 1;
    private static final int SPREAD = 10;                    // degrees between two looks
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();

    /** The ship it is on, if any, and how high its feet are in the row of blocks they are in: a deck lies at any height. */
    private static Deck deck;
    private static double lift;

    private Pilot() {}

    static boolean onRoad(AbstractHorse m) {
        return Deck.see(m.level(), Deck.under(m), m.getX(), m.getY() - 0.4, m.getZ(), AT).is(ElysiumMounts.ROAD);
    }

    private static void board(AbstractHorse m) {
        deck = Deck.under(m);
        lift = deck == null ? 0.5 : m.getY() - Mth.floor(m.getY() + 0.01) + 0.55;
    }

    private static BlockState see(Level level, double x, int y, double z) { return Deck.see(level, deck, x, y + lift, z, AT); }

    static Way look(AbstractHorse m, float want, int far, int sides) {
        board(m);
        boolean road = onRoad(m);
        Path ahead = walk(m, m.getYRot(), far);
        int rough = 0;
        boolean wave = dev.elysium.mounts.Prayers.has(m, dev.elysium.mounts.Prayers.WAVE_RIDER);
        float best = want, bestClear = 0;
        double least = 1e9;
        boolean led = false;
        for (int i = -sides; i <= sides; i++) {
            float yaw = want + i * SPREAD;
            Path p = walk(m, yaw, far);
            double cost = p.wet() * (wave ? 0 : 0.12)                                                    // it swims, but would sooner not
                    + Math.abs(i) * 0.16 + Math.abs(Mth.wrapDegrees(yaw - m.getYRot())) * 0.004 + (far - p.clear()) * 9.0 / far + p.rough() * 0.05;
            if (road) cost -= p.paved() * 5.0 / far;
            if (cost < least) { least = cost; best = yaw; bestClear = p.clear(); rough = p.rough(); led = road && p.paved() > far / 2; }
        }
        return new Way(best, bestClear, ahead.clear(), ahead.drop(), led, rough);
    }

    private record Path(int clear, int paved, int wet, int rough, boolean drop) {}

    /** Goes one way in thought, as far as there is ground under the whole animal and room for it and its rider. */
    private static Path walk(AbstractHorse m, float yaw, int far) {
        double dx = -Mth.sin(yaw * Mth.DEG_TO_RAD), dz = Mth.cos(yaw * Mth.DEG_TO_RAD);
        int up = Mth.floor(m.maxUpStep() + 0.01f), y = Mth.floor(m.getY() + 0.01), paved = 0, wet = 0, rough = 0;
        for (int d = 1; d <= far; d++) {
            double x = m.getX() + dx * d, z = m.getZ() + dz * d;
            int ground = ground(m.level(), x, y, z, up);
            if (ground > DROP) {
                int left = side(m.level(), x - dz * 0.6, ground, z + dx * 0.6, up), right = side(m.level(), x + dz * 0.6, ground, z - dx * 0.6, up);
                if (left == NONE || right == NONE) ground = NONE;
                else if (left == DROP || right == DROP) ground = DROP;
            }
            if (ground <= DROP) return new Path(d - 1, paved, wet, rough, ground == DROP);
            rough += Math.abs(ground - y);
            y = ground;
            BlockState under = see(m.level(), x, y - 1, z);
            if (under.is(ElysiumMounts.ROAD)) paved++;
            else if (under.getFluidState().is(FluidTags.WATER)) wet++;
        }
        return new Path(far, paved, wet, rough, false);
    }

    /** The first free block above the ground at a place, no more than a step above y and no deeper below it than is safe. */
    private static int ground(Level level, double x, int y, double z, int up) {
        if (!open(level, x, y + up, z)) return NONE;
        for (int h = y + up - 1; h >= y - 5; h--) {
            BlockState s = see(level, x, h, z);
            if (s.getFluidState().is(FluidTags.LAVA)) return DROP;
            if (s.getFluidState().is(FluidTags.WATER) || !passable(level, s))
                return open(level, x, h + 1, z) && open(level, x, h + 2, z) && open(level, x, h + 3, z) ? h + 1 : NONE;
        }
        return DROP;
    }

    private static int side(Level level, double x, int y, double z, int up) {
        return open(level, x, y + 1, z) && open(level, x, y + 2, z) ? ground(level, x, y, z, up) : NONE;
    }

    /** How far it is to a fence, a wall or the like that it can leap, with ground to come down on behind. -1 if there is none. */
    static double hurdle(AbstractHorse m, double far) {
        board(m);
        double dx = -Mth.sin(m.getYRot() * Mth.DEG_TO_RAD), dz = Mth.cos(m.getYRot() * Mth.DEG_TO_RAD);
        int y = Mth.floor(m.getY() + 0.01);
        Level level = m.level();
        for (double d = 0.6; d <= far; d += 0.25) {
            double x = m.getX() + dx * d, z = m.getZ() + dz * d;
            BlockState s = see(level, x, y, z);
            if (passable(level, s)) { if (!open(level, x, y + 1, z)) return -1; continue; }
            double top = s.getCollisionShape(level, AT).max(net.minecraft.core.Direction.Axis.Y);
            if (top <= m.maxUpStep()) return -1;                                       // no more than a step: it walks over
            for (int h = 1; h <= 4; h++) if (!open(level, x, y + h, z)) return -1;
            for (double b = d + 1.2; b <= d + 3.3; b++) if (ground(level, m.getX() + dx * b, y, m.getZ() + dz * b, 1) <= DROP) return -1;
            return d;
        }
        return -1;
    }

    private static boolean open(Level level, double x, int y, double z) { return passable(level, see(level, x, y, z)); }

    private static boolean passable(Level level, BlockState s) {
        // Leaves give way in this pack (Soft Leaves).
        return s.isAir() || s.is(BlockTags.LEAVES) || s.getCollisionShape(level, AT).isEmpty();
    }
}
