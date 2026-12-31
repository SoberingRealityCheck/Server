package dev.elysium.earth.gen;

import static dev.elysium.earth.gen.Masonry.AIR;

import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * A house of the after age, built on crucks: middle, floor, half length and half width, whether it lies along x, which end
 * is round, eaves over the floor, how whole it is, 0 to 1, the side its door is on, and what was done there.
 */
record Cottage(int x, int z, int floor, int length, int half, boolean alongX, int round, int eaves, double whole, int door, Trade trade) {
    Cottage as(Trade other) { return new Cottage(x, z, floor, length, half, alongX, round, eaves, whole, door, other); }

    /** Blocks outside the walls; negative within. */
    double outside(double px, double pz) { return alongX ? off(px - x - 0.5, pz - z - 0.5) : off(pz - z - 0.5, px - x - 0.5); }

    /** The same, from places along and across the ridge. */
    private double off(double u, double w) {
        double end = u * round - (length - half);
        return end > 0 ? Math.hypot(end, w) - half : Math.max(Math.abs(w) - half, -u * round - length);
    }

    /** The ground about some houses: level with each one's floor, easing out to what it was. */
    static double level(List<Cottage> houses, double px, double pz, double height) {
        double off = 6, floor = 0;
        for (Cottage o : houses) { double d = o.outside(px, pz); if (d < off) { off = d; floor = o.floor; } }
        if (off >= 6) return height;
        double k = Math.clamp((off - 1.5) / 4.5, 0, 1);
        return floor * (1 - k) + height * k;
    }

    /** Whether someone lives in it. */
    boolean kept(Ruin of) { return of.lived && whole >= 1; }

    private static BlockState pane(boolean alongX) {
        BlockState pane = Blocks.GLASS_PANE.defaultBlockState();
        return alongX ? pane.setValue(net.minecraft.world.level.block.IronBarsBlock.EAST, true).setValue(net.minecraft.world.level.block.IronBarsBlock.WEST, true)
                : pane.setValue(net.minecraft.world.level.block.IronBarsBlock.NORTH, true).setValue(net.minecraft.world.level.block.IronBarsBlock.SOUTH, true);
    }

    void build(Ruin of, Masonry pile, RandomSource r) {
        boolean kept = kept(of);
        BlockState[] wood = of.decay.dust() > 0.45 ? new BlockState[]{Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), Blocks.SPRUCE_PLANKS.defaultBlockState()} : new BlockState[]{Blocks.DARK_OAK_LOG.defaultBlockState(), Blocks.DARK_OAK_PLANKS.defaultBlockState()};
        BlockState infill = of.decay.dust() > 0.45 ? Blocks.PACKED_MUD.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
        int frame = 3 + r.nextInt(2), ridge = eaves + (int) (half * 1.5) + 1;
        long own = r.nextLong();
        boolean burnt = r.nextDouble() < 0.15 + 0.4 * of.gloom && !kept;
        for (int i = -length - 1; i <= length + 1; i++) for (int j = -half - 2; j <= half + 2; j++) {
            int px = alongX ? x + i : x + j, pz = alongX ? z + j : z + i;
            double off = off(i, j), end = i * round - (length - half), across = end > 0 ? Math.hypot(end, j) : Math.abs(j);
            double stands = ridge * (whole * 1.5 - 0.15 + 0.75 * (of.noise.even(px, pz, 8, 710) - 0.35)) + of.noise.at(px, pz, 2, 711);
            boolean gable = i * round <= -length + 1 && i * round >= -length, cruck = Math.floorMod(i + length, frame) == 0 && end <= 0;
            int ground = Math.min(of.dug(px, pz), floor);
            double slope = eaves + (half + 0.5 - across) * 1.5;
            for (int k = ground - floor - 2; k <= ridge + 3; k++) {
                int y = floor + k;
                BlockState state = null;
                if (off <= 0 && off > -1.01 && !gable) {
                    if (k <= eaves) {
                        // Stone below, timber and plaster above.
                        boolean stoneTo = k <= 2 || end > 0, stud = Math.floorMod(i + length, 2) == 0;
                        state = stoneTo ? of.wall(px, y, pz, 4) : cruck || k == eaves ? wood[0] : stud && k == 3 ? wood[1] : infill;
                        if (k >= 2 && k <= 3 && !cruck && end <= 0 && Math.floorMod(i + length, frame) == frame / 2) state = kept ? pane(alongX) : AIR;
                    }
                } else if (gable && Math.abs(j) <= half + 1) {
                    // Gables climb in steps past the roof.
                    double top = eaves + 2 + Math.floor((half + 1 - Math.abs(j)) / 1.5) * 2.2;
                    if (k <= top) state = k > top - 1 ? of.trim(px, y, pz) : of.wall(px, y, pz, 4);
                    if (k > eaves && k < eaves + 3 && Math.abs(j) < 1) state = kept ? pane(!alongX) : AIR;
                }
                // The crucks curve from the walls' feet to the ridge, and stand longest.
                if (cruck && !gable && off <= -1 && k > 0) {
                    double t = k / (double) (ridge - 0.5), curve = (half - 0.8) * Math.pow(Math.max(0, 1 - Math.pow(t, 2.1)), 0.75);
                    if (t <= 1 && Math.abs(Math.abs(j) - curve) < 0.95 && (whole > 0.25 || of.noise.hash(own + i, j > 0 ? 1 : 0, 712) < 0.6 || k < ridge / 2)) { pile.put(px, y, pz, burnt ? Blocks.POLISHED_BASALT.defaultBlockState() : wood[0]); continue; }
                }
                if (off <= 1 && !gable && k >= eaves && Math.abs(k - slope) < 0.8 && k <= ridge && (kept || of.noise.even(px, pz, 6, 713) < whole * 1.1 - 0.25)) { pile.put(px, y, pz, burnt && of.noise.hash(px, pz, 714) < 0.5 ? Blocks.BLACKSTONE.defaultBlockState() : wood[1]); continue; }
                if (state != null && (k <= stands || k <= 0)) pile.put(px, y, pz, state);
            }
        }
        // The door, on the street's side, and the hearth in the round end with its chimney.
        for (int j = half - 1; j <= half + 1; j++) for (int i = 0; i <= 1; i++) for (int k = 1; k <= 3; k++) {
            int px = alongX ? x + i : x + j * door, pz = alongX ? z + j * door : z + i;
            if (pile.get(px, floor + k, pz) != null && j <= half) pile.put(px, floor + k, pz, AIR);
        }
        if (kept) {
            Direction inward = alongX ? door > 0 ? Direction.NORTH : Direction.SOUTH : door > 0 ? Direction.WEST : Direction.EAST;
            for (int i = 0; i <= 1; i++) {
                int px = alongX ? x + i : x + half * door, pz = alongX ? z + half * door : z + i;
                boolean left = (i == 1) == (inward.getCounterClockWise() == (alongX ? Direction.EAST : Direction.SOUTH));
                BlockState leafOf = (of.decay.dust() > 0.45 ? Blocks.SPRUCE_DOOR : Blocks.DARK_OAK_DOOR).defaultBlockState().setValue(DoorBlock.FACING, inward).setValue(DoorBlock.HINGE, left ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT);
                pile.put(px, floor + 1, pz, leafOf.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                pile.put(px, floor + 2, pz, leafOf.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                pile.put(px, floor + 3, pz, wood[1]);
                pile.put(px, floor, pz, of.trim(px, floor, pz));
            }
        }
        int e = round * length, chimney = ridge + 3 - (whole < 0.4 ? r.nextInt(ridge) : 0);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) for (int k = -2; k <= chimney - Math.abs(i) - Math.abs(j); k++) {
            int px = alongX ? x + e + i : x + j, pz = alongX ? z + j : z + e + i;
            boolean flue = i == -round && j == 0 && k > 0 && k < 3;
            pile.put(px, floor + k, pz, flue ? AIR : k == chimney - 1 ? of.trim(px, floor + k, pz) : of.wall(px, floor + k, pz, 5));
        }
        // Smoke, from a fire down in the chimney's mouth: how one finds the place.
        if (kept) for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            int px = alongX ? x + e + i : x + j, pz = alongX ? z + j : z + e + i;
            if (i == 0 && j == 0) pile.put(px, floor + chimney, pz, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.SIGNAL_FIRE, r.nextInt(3) == 0));
            else if (i == 0 || j == 0) { pile.put(px, floor + chimney - 1, pz, of.wall(px, floor + chimney - 1, pz, 5)); pile.put(px, floor + chimney, pz, of.trim(px, floor + chimney, pz)); }
        }
    }
}
