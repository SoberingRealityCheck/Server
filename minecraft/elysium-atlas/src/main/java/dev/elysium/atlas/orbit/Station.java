package dev.elysium.atlas.orbit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.Vec3;

/**
 * {@link StationGen} in the End: where it stands, and writing it into the world a chunk at a time.
 *
 * It stands on the End's axis, so the game's own exit portal comes down on the deck's plinth and the dragon
 * fight happens there. The End's islands are cleared for {@link #CLEAR} blocks around: under the station
 * there is only the Earth.
 */
public final class Station {
    private Station() {}

    /** World y of the generator's y 0. */
    public static final int BASE = 120;
    public static final int DECK = BASE + StationGen.DECK;
    /** The build height the End needs for it. */
    public static final int END_HEIGHT = 512;
    private static final int CLEAR = 700;

    private static long seed;
    private static StationGen built;

    public static synchronized StationGen of(long worldSeed) {
        if (built == null || seed != worldSeed) {
            built = StationGen.build(worldSeed);
            seed = worldSeed;
        }
        return built;
    }

    /** An End made before the station, with the old build height, is left alone. */
    public static boolean fits(Level level) {
        return level.dimension() == Level.END && level.getMaxY() >= END_HEIGHT - 1;
    }

    /** True inside the box the station fills, which the dragon may not chew. */
    public static boolean contains(double x, double y, double z) {
        return Math.abs(x) <= StationGen.C && Math.abs(z) <= StationGen.C && y >= BASE && y < BASE + StationGen.H;
    }

    /** Where the warp beam sets a player down, facing the station's door. */
    public static Vec3 arrival(long worldSeed) {
        int[] a = of(worldSeed).arrival;
        return new Vec3(a[0] + 0.5, BASE + StationGen.GALLERY + 1, a[1] + 0.5);
    }

    public static float arrivalYaw() { return 90f; }

    private static BlockState state(byte id) {
        return switch (id) {
            case StationGen.TILE -> Blocks.DEEPSLATE_TILES.defaultBlockState();
            case StationGen.TRIM -> Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            case StationGen.BRICK -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
            case StationGen.RECESS -> Blocks.BLACKSTONE.defaultBlockState();
            case StationGen.HULL -> Blocks.SMOOTH_BASALT.defaultBlockState();
            case StationGen.COLD -> Blocks.SEA_LANTERN.defaultBlockState();
            case StationGen.WARM -> Blocks.SHROOMLIGHT.defaultBlockState();
            case StationGen.CHAIN -> Blocks.IRON_CHAIN.defaultBlockState();
            case StationGen.BEAM -> Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP);
            case StationGen.STAIR_E -> stair(Direction.EAST);
            case StationGen.STAIR_S -> stair(Direction.SOUTH);
            case StationGen.STAIR_W -> stair(Direction.WEST);
            case StationGen.STAIR_N -> stair(Direction.NORTH);
            case StationGen.RUNNER -> Blocks.POLISHED_ANDESITE.defaultBlockState();
            case StationGen.WOOD -> Blocks.DARK_OAK_SLAB.defaultBlockState();
            case StationGen.BARREL -> Blocks.BARREL.defaultBlockState();
            case StationGen.BARS -> Blocks.IRON_BARS.defaultBlockState();
            case StationGen.SHELF -> Blocks.BOOKSHELF.defaultBlockState();
            case StationGen.POT -> Blocks.POTTED_DEAD_BUSH.defaultBlockState();
            case StationGen.RUBBLE -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            default -> Blocks.AIR.defaultBlockState();
        };
    }

    private static BlockState stair(Direction up) {
        return Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, up);
    }

    /**
     * Stands in for the End's own decoration near the axis. Returns false for chunks too far out to be ours.
     */
    public static boolean decorate(WorldGenLevel level, ChunkAccess chunk) {
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        if (Math.hypot(x0 + 8, z0 + 8) > CLEAR) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // the central island goes: walk only the sections that hold something
        var sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            if (sections[i].hasOnlyAir()) continue;
            int y0 = chunk.getSectionYFromSectionIndex(i) << 4;
            for (int y = y0; y < y0 + 16; y++)
                for (int x = x0; x < x0 + 16; x++)
                    for (int z = z0; z < z0 + 16; z++)
                        if (!level.getBlockState(p.set(x, y, z)).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        }
        if (x0 > StationGen.C || z0 > StationGen.C || x0 + 15 < -StationGen.C || z0 + 15 < -StationGen.C) return true;

        StationGen gen = of(level.getSeed());
        for (int x = x0; x < x0 + 16; x++)
            for (int z = z0; z < z0 + 16; z++) {
                // the beam carries on down into the void
                if (x == 0 && z == 0)
                    for (int y = 1; y < BASE; y++) level.setBlock(p.set(x, y, z), state(StationGen.BEAM), 2);
                for (int y = 0; y < StationGen.H; y++) {
                    byte id = gen.get(x + StationGen.C, y, z + StationGen.C);
                    if (id == StationGen.AIR) continue;
                    level.setBlock(p.set(x, BASE + y, z), state(id), 2);
                    if (id == StationGen.BARS) level.getChunk(p).markPosForPostProcessing(p);
                }
            }
        for (int[] c : gen.crystals) {
            if (c[0] < x0 || c[0] > x0 + 15 || c[2] < z0 || c[2] > z0 + 15) continue;
            level.setBlock(p.set(c[0], BASE + c[1] - 1, c[2]), Blocks.BEDROCK.defaultBlockState(), 2);
            EndCrystal crystal = EntityTypes.END_CRYSTAL.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
            if (crystal == null) continue;
            crystal.snapTo(c[0] + 0.5, BASE + c[1], c[2] + 0.5, 0, 0);
            crystal.setShowBottom(false);
            level.addFreshEntity(crystal);
        }
        return true;
    }
}
