package dev.elysium.atlas.nether;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The roof under the overworld's forests and grassland, and the causeways beneath it. Land is lava down here, so what
 * grew on it hangs: trees grow down out of the roof, as the Nether's own wood and wart. The roof's blocks are {@link HangingSkin}.
 */
final class HangingLand {
    private HangingLand() {}

    private static final int TREES = 9;

    /** Dresses one column; {@code roots} is the forest, else the grassland. Near the edge of the land it comes in patches. */
    static void column(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, boolean roots) {
        NetherLand.Kind kind = roots ? NetherLand.Kind.ROOTS : NetherLand.Kind.FOLD;
        double inside = NetherLand.get().inside(kind, x, z);
        if (inside <= 0 || HangingCities.get().at(x, z) != null) return;
        double patch = 0.75 * NetherLand.noise(x / 9.0, z / 9.0, 153) + 0.25 * NetherLand.hash(x, z, 154), here = inside / 55;
        int ceil = NetherRoof.open(level, p, x, z, 56, HangingRoof.at(x, z));
        if (patch < here) {
            hang(level, p, x, z, ceil, roots, NetherLand.hash(x, z, 156));
            tree(level, p, x, z, roots);
        }
        if (!roots && patch < here) turf(level, p, x, z);
    }

    /** As one noise, but broad drifts bend it, or over wide country its blotches read as a maze. */
    private static double blotch(int x, int z, double size, int salt) {
        double v = 0.45 * NetherLand.noise(x / size, z / size, salt) + 0.4 * NetherLand.noise(x / size / 4.6, z / size / 4.6, salt + 400) + 0.15 * NetherLand.noise(x / 4.0, z / 4.0, salt + 500);
        return 0.5 + 1.55 * (v - 0.5);
    }

    private static void hang(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int ceil, boolean roots, double r) {
        if (level.getBlockState(p.set(x, ceil, z)).isAir() || !level.getBlockState(p.set(x, ceil - 1, z)).isAir()) return;
        if (HangingRoof.bare(x, z) > 0.15 + 0.5 * NetherLand.hash(x, z, 174)) return;
        double clump = NetherLand.noise(x / 15.0, z / 15.0, 157);
        if (r > 0.9985) level.setBlock(p.set(x, ceil, z), Blocks.SHROOMLIGHT.defaultBlockState(), 2);
        else if (clump > 0.6 && r < (clump - 0.6) * 0.5) {                       // curtains of vine, bare between
            int length = 2 + (int) (13 * NetherLand.hash(x, z, 158) * NetherLand.hash(x, z, 159));
            for (int n = 0; n < length; n++) {
                level.setBlock(p.set(x, ceil - 1 - n, z), vine(n == length - 1), 2);
            }
        } else if (r > (roots ? 0.7 : 0.88) && r <= 0.9985) level.setBlock(p.set(x, ceil - 1, z), vine(true), 2);
    }

    /** Whole woods of one kind, strays only along the border; {@code r} is the stray's own chance. */
    static boolean warped(int x, int z, double r, boolean roots) {
        return NetherLand.noise(x / 170.0, z / 170.0, 168) + 0.06 * (r - 0.5) > (roots ? 0.6 : 0.4);
    }

    /** Weeping vine, grown: it stays this long. */
    static BlockState vine(boolean tip) {
        return tip ? Blocks.WEEPING_VINES.defaultBlockState().setValue(GrowingPlantHeadBlock.AGE, 25) : Blocks.WEEPING_VINES_PLANT.defaultBlockState();
    }

    /** This column's part of the trees that hang about it, each drawn from its own foot in the roof. */
    private static void tree(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, boolean roots) {
        for (int j = Math.floorDiv(z - 5, TREES); j <= Math.floorDiv(z + 5, TREES); j++)
            for (int i = Math.floorDiv(x - 5, TREES); i <= Math.floorDiv(x + 5, TREES); i++) {
                int tx = i * TREES + (int) (TREES * NetherLand.hash(i, j, 161)), tz = j * TREES + (int) (TREES * NetherLand.hash(i, j, 162));
                double wood = NetherLand.noise(tx / 62.0, tz / 62.0, 163);           // woods, and clearings between them
                if (NetherLand.hash(i, j, 164) > (roots ? 2.6 * (wood - 0.25) : 2.2 * (wood - 0.55)) * (1 - 1.4 * HangingRoof.bare(tx, tz))) continue;
                if (NetherLand.get().inside(roots ? NetherLand.Kind.ROOTS : NetherLand.Kind.FOLD, tx, tz) < 55 || HangingCities.get().at(tx, tz) != null) continue;
                int foot = HangingRoof.at(tx, tz) - 1;
                double size = NetherLand.hash(i, j, 165);
                int tall = roots ? 5 + (int) (8 * size) : 4 + (int) (5 * size);
                double lx = (NetherLand.hash(i, j, 166) - 0.5) * 0.25 * tall, lz = (NetherLand.hash(i, j, 167) - 0.5) * 0.25 * tall;
                boolean warped = warped(tx, tz, NetherLand.hash(i, j, 168), roots);
                BlockState log = roots ? GreatRootsBlocks.ROOT.defaultBlockState()
                        : (warped ? Blocks.WARPED_STEM : Blocks.CRIMSON_STEM).defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
                BlockState leaf = (warped ? Blocks.WARPED_WART_BLOCK : Blocks.NETHER_WART_BLOCK).defaultBlockState();
                double crown = roots ? 2.0 + 1.3 * size : 1.7 + 1.0 * size;
                // the roof may be higher here than the land wanted it: the trunk goes on up to it
                if (Math.hypot(x - tx, z - tz) < 0.71)
                    for (int y = foot + 1; y <= NetherRoof.TOP && level.getBlockState(p.set(x, y, z)).isAir(); y++) level.setBlock(p, log, 2);
                for (int n = -1; n <= tall + 2; n++) {
                    double t = Math.max(0, n) / (double) tall, dx = x - tx - lx * t * t, dz = z - tz - lz * t * t, d = Math.hypot(dx, dz);
                    int y = foot - n;
                    p.set(x, y, z);
                    if (n < tall && d < 0.71) {
                        BlockState there = level.getBlockState(p);
                        if (there.isAir() || there.is(leaf.getBlock()) || there.is(Blocks.WEEPING_VINES) || there.is(Blocks.WEEPING_VINES_PLANT)) level.setBlock(p, log, 2);
                    } else if (n > tall * 0.18) {
                        // a fir upside down: tiers that narrow to a point, which is the lowest part here
                        double left = 1 - (n - tall * 0.18) / (tall * 0.82 + 2.5), tier = 0.72 + 0.28 * Math.floorMod(-n, 3) / 2.0;
                        double wide = crown * Math.pow(Math.max(0, left), 0.8) * tier + 0.3 + 1.1 * (NetherLand.hash(x * 7 + y, z, 169) - 0.5);
                        if (d < wide && level.getBlockState(p).isAir())
                            level.setBlock(p, NetherLand.hash(x - 5 * y, z + 3 * y, 172) < 0.012 ? Blocks.SHROOMLIGHT.defaultBlockState() : leaf, 2);
                    }
                }
            }
    }

    /** Grass on the causeways, where the land above has it. */
    private static void turf(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z) {
        NetherMap map = NetherMap.get();
        double g = map.ground(x, z);
        if (g < 0.55 || IceLine.get().nearest(x, z) != null) return;
        int y = (int) Math.ceil(map.floor(x, z, g)) - 1;
        if (y < NetherMap.LAVA_Y || !level.getBlockState(p.set(x, y + 1, z)).isAir()) return;
        BlockState there = level.getBlockState(p.set(x, y, z));
        if (there.isAir() || NetherRoof.KEEP.contains(there.getBlock()) || !there.getFluidState().isEmpty()) return;
        double lush = blotch(x, z, 14, 170), r = NetherLand.hash(x, z, 171);
        Block top = lush > 0.68 ? Blocks.MOSS_BLOCK : lush > 0.28 ? Blocks.GRASS_BLOCK : Blocks.COARSE_DIRT;
        level.setBlock(p, top.defaultBlockState(), 2);
        for (int d = 1; d <= 2; d++) NetherRoof.set(level, p.set(x, y - d, z), Blocks.DIRT.defaultBlockState());
        if (top == Blocks.GRASS_BLOCK && r < 0.3 * lush) level.setBlock(p.set(x, y + 1, z), (r < 0.02 ? Blocks.CORNFLOWER : r < 0.05 ? Blocks.FERN : Blocks.SHORT_GRASS).defaultBlockState(), 2);
    }
}
