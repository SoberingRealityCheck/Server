package dev.elysium.atlas.nether;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The roof under the overworld's forests and grassland, and the causeways beneath it. Land is lava down here, so what
 * grew on it hangs: turf and roots for a ceiling, and trees that grow down out of it.
 */
final class HangingLand {
    private HangingLand() {}

    private static final int TREES = 9;

    /** Height the roof is dug out to: broad vaults, with lower country between them. */
    static int sky(int x, int z) {
        double broad = NetherLand.noise(x / 150.0, z / 150.0, 150), mid = NetherLand.noise(x / 46.0, z / 46.0, 151), small = NetherLand.noise(x / 13.0, z / 13.0, 152);
        return (int) Math.round(76 + 36 * broad + 11 * mid + 4 * small);
    }

    /** Dresses one column; {@code roots} is the forest, else the grassland. Near the edge of the land it comes in patches. */
    static void column(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, boolean roots) {
        NetherLand.Kind kind = roots ? NetherLand.Kind.ROOTS : NetherLand.Kind.FOLD;
        double inside = NetherLand.get().inside(kind, x, z);
        if (inside <= 0 || HangingCities.get().at(x, z) != null) return;
        double patch = 0.75 * NetherLand.noise(x / 9.0, z / 9.0, 153) + 0.25 * NetherLand.hash(x, z, 154), here = inside / 55;
        double t = Math.min(1, inside / 70);
        int ceil = NetherRoof.open(level, p, x, z, 56, (int) Math.round(66 + (sky(x, z) - 66) * t * t * (3 - 2 * t)));
        if (patch < here) {
            double damp = NetherLand.noise(x / 17.0, z / 17.0, 155), r = NetherLand.hash(x, z, 156);
            Block skin = roots ? damp > 0.58 ? GreatRootsBlocks.ROOT : damp > 0.3 ? Blocks.ROOTED_DIRT : Blocks.MOSS_BLOCK
                    : damp > 0.66 ? Blocks.ROOTED_DIRT : damp > 0.3 || r < 0.3 ? Blocks.MOSS_BLOCK : Blocks.DIRT;
            NetherRoof.skin(level, p, x, z, ceil, 5, skin.defaultBlockState());
            hang(level, p, x, z, ceil, roots, r);
            tree(level, p, x, z, roots);
        }
        if (!roots && patch < here) turf(level, p, x, z);
    }

    private static void hang(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int ceil, boolean roots, double r) {
        if (level.getBlockState(p.set(x, ceil, z)).isAir() || !level.getBlockState(p.set(x, ceil - 1, z)).isAir()) return;
        double clump = NetherLand.noise(x / 15.0, z / 15.0, 157);
        if (r > 0.9985) level.setBlock(p.set(x, ceil, z), Blocks.SHROOMLIGHT.defaultBlockState(), 2);
        else if (clump > 0.6 && r < (clump - 0.6) * 0.5) {                       // curtains of vine, bare between
            int length = 2 + (int) (13 * NetherLand.hash(x, z, 158) * NetherLand.hash(x, z, 159));
            for (int n = 0; n < length; n++) {
                boolean lit = NetherLand.hash(x + n, z - n, 160) < 0.25;
                level.setBlock(p.set(x, ceil - 1 - n, z), (n == length - 1 ? Blocks.CAVE_VINES.defaultBlockState().setValue(GrowingPlantHeadBlock.AGE, 25)
                        : Blocks.CAVE_VINES_PLANT.defaultBlockState()).setValue(BlockStateProperties.BERRIES, lit), 2);
            }
        } else if (r > (roots ? 0.7 : 0.88) && r <= 0.9985) level.setBlock(p.set(x, ceil - 1, z), Blocks.HANGING_ROOTS.defaultBlockState(), 2);
    }

    /** This column's part of the trees that hang about it, each drawn from its own foot in the roof. */
    private static void tree(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, boolean roots) {
        for (int j = Math.floorDiv(z - 5, TREES); j <= Math.floorDiv(z + 5, TREES); j++)
            for (int i = Math.floorDiv(x - 5, TREES); i <= Math.floorDiv(x + 5, TREES); i++) {
                int tx = i * TREES + (int) (TREES * NetherLand.hash(i, j, 161)), tz = j * TREES + (int) (TREES * NetherLand.hash(i, j, 162));
                double wood = NetherLand.noise(tx / 62.0, tz / 62.0, 163);           // woods, and clearings between them
                if (NetherLand.hash(i, j, 164) > (roots ? 2.6 * (wood - 0.25) : 2.2 * (wood - 0.55))) continue;
                if (NetherLand.get().inside(roots ? NetherLand.Kind.ROOTS : NetherLand.Kind.FOLD, tx, tz) < 55 || HangingCities.get().at(tx, tz) != null) continue;
                int foot = sky(tx, tz) - 1;
                double size = NetherLand.hash(i, j, 165);
                int tall = roots ? 6 + (int) (11 * size) : 4 + (int) (5 * size);
                double lx = (NetherLand.hash(i, j, 166) - 0.5) * 0.25 * tall, lz = (NetherLand.hash(i, j, 167) - 0.5) * 0.25 * tall;
                boolean birch = NetherLand.hash(i, j, 168) < (roots ? 0.12 : 0.35);
                BlockState log = (birch ? Blocks.BIRCH_LOG : roots ? Blocks.DARK_OAK_LOG : Blocks.OAK_LOG).defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
                BlockState leaf = (birch ? Blocks.BIRCH_LEAVES : roots ? Blocks.DARK_OAK_LEAVES : Blocks.OAK_LEAVES).defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
                double crown = roots ? 2.6 + 2.0 * size : 2.0 + 1.3 * size;
                // the roof may be higher here than the land wanted it: the trunk goes on up to it
                if (Math.hypot(x - tx, z - tz) < 0.71)
                    for (int y = foot + 1; y <= NetherRoof.TOP && level.getBlockState(p.set(x, y, z)).isAir(); y++) level.setBlock(p, log, 2);
                for (int n = -1; n <= tall + 2; n++) {
                    double t = Math.max(0, n) / (double) tall, dx = x - tx - lx * t * t, dz = z - tz - lz * t * t, d = Math.hypot(dx, dz);
                    int y = foot - n;
                    p.set(x, y, z);
                    if (n < tall && d < 0.71) {
                        BlockState there = level.getBlockState(p);
                        if (there.isAir() || there.is(leaf.getBlock()) || there.is(Blocks.HANGING_ROOTS) || there.is(Blocks.CAVE_VINES) || there.is(Blocks.CAVE_VINES_PLANT)) level.setBlock(p, log, 2);
                    } else if (n > tall * 0.4) {
                        // widest a third of the way from the top, which is the lowest part here
                        double at = (n - tall * 0.72) / (tall * 0.42 + 1), wide = crown * Math.sqrt(Math.max(0, 1 - at * at)) + 0.9 * (NetherLand.hash(x * 7 + y, z, 169) - 0.5);
                        if (d < wide && level.getBlockState(p).isAir()) level.setBlock(p, leaf, 2);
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
        double lush = NetherLand.noise(x / 14.0, z / 14.0, 170), r = NetherLand.hash(x, z, 171);
        Block top = lush > 0.68 ? Blocks.MOSS_BLOCK : lush > 0.28 ? Blocks.GRASS_BLOCK : Blocks.COARSE_DIRT;
        level.setBlock(p, top.defaultBlockState(), 2);
        for (int d = 1; d <= 2; d++) NetherRoof.set(level, p.set(x, y - d, z), Blocks.DIRT.defaultBlockState());
        if (top == Blocks.GRASS_BLOCK && r < 0.3 * lush) level.setBlock(p.set(x, y + 1, z), (r < 0.02 ? Blocks.CORNFLOWER : r < 0.05 ? Blocks.FERN : Blocks.SHORT_GRASS).defaultBlockState(), 2);
    }
}
