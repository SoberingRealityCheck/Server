package dev.elysium.atlas.orbit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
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
    public static final int END_HEIGHT = 640;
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

    /** The old world's stone: a warm grey that reads against space, dark only in its recesses. */
    private static BlockState state(byte id) {
        if (id >= StationGen.MURAL && id <= StationGen.MURAL_GOLD) return carving(id - StationGen.MURAL);
        return switch (id) {
            case StationGen.TILE -> Blocks.TUFF_BRICKS.defaultBlockState();
            case StationGen.TRIM -> Blocks.POLISHED_TUFF.defaultBlockState();
            case StationGen.BRICK -> Blocks.DEEPSLATE_BRICKS.defaultBlockState();
            case StationGen.RECESS -> Blocks.DEEPSLATE_TILES.defaultBlockState();
            case StationGen.HULL -> Blocks.TUFF.defaultBlockState();
            case StationGen.COLD -> Blocks.SEA_LANTERN.defaultBlockState();
            case StationGen.WARM -> Blocks.SHROOMLIGHT.defaultBlockState();
            case StationGen.CHAIN -> Blocks.IRON_CHAIN.defaultBlockState();
            case StationGen.CHAIN_X -> Blocks.IRON_CHAIN.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
            case StationGen.CHAIN_Z -> Blocks.IRON_CHAIN.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
            case StationGen.VENT -> Lifts.VENT.defaultBlockState();
            case StationGen.BEAM -> Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP);
            case StationGen.STAIR_E, StationGen.STAIR_S, StationGen.STAIR_W, StationGen.STAIR_N ->
                    stair(id - StationGen.STAIR_E, Half.BOTTOM);
            case StationGen.UNDER_E, StationGen.UNDER_S, StationGen.UNDER_W, StationGen.UNDER_N ->
                    stair(id - StationGen.UNDER_E, Half.TOP);
            case StationGen.SLAB_LOW -> Blocks.POLISHED_TUFF_SLAB.defaultBlockState();
            case StationGen.SLAB_HIGH -> Blocks.TUFF_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
            case StationGen.WALL -> Blocks.TUFF_BRICK_WALL.defaultBlockState();
            case StationGen.ROD -> Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.DOWN);
            case StationGen.LAMP -> Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 14);
            case StationGen.LANTERN -> Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
            case StationGen.LANTERN_UP -> Blocks.LANTERN.defaultBlockState();
            // the great window faces south, so its gears turn on a north-south axle
            case StationGen.COG -> create("large_cogwheel", Blocks.CHISELED_TUFF, Direction.Axis.Z);
            case StationGen.TANK -> create("industrial_iron_block", Blocks.POLISHED_TUFF, null);
            case StationGen.GIRDER -> create("metal_girder", Blocks.TUFF_BRICK_WALL, null);
            case StationGen.RUNNER -> Blocks.POLISHED_ANDESITE.defaultBlockState();
            case StationGen.WOOD -> Blocks.DARK_OAK_SLAB.defaultBlockState();
            case StationGen.BARREL -> Blocks.BARREL.defaultBlockState();
            case StationGen.BARS -> Blocks.IRON_BARS.defaultBlockState();
            case StationGen.SHELF -> Blocks.CHISELED_TUFF_BRICKS.defaultBlockState();
            case StationGen.POT -> Blocks.POTTED_DEAD_BUSH.defaultBlockState();
            case StationGen.RUBBLE -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
            default -> Blocks.AIR.defaultBlockState();
        };
    }

    /** A part from Create, set along the given axle if it has one; the fallback where the pack lacks Create. */
    private static BlockState create(String name, Block fallback, Direction.Axis axis) {
        BlockState part = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("create", name))
                .orElse(fallback).defaultBlockState();
        return axis != null && part.hasProperty(BlockStateProperties.AXIS) ? part.setValue(BlockStateProperties.AXIS, axis) : part;
    }

    /** A shape of the carvings' pale stone; the numbering is tools/orbit/mural.py's. */
    private static BlockState carving(int code) {
        if (code == 43) return Blocks.GOLD_BLOCK.defaultBlockState();
        if (code == 0) return Blocks.POLISHED_DIORITE.defaultBlockState();
        if (code < 3) return Blocks.POLISHED_DIORITE_SLAB.defaultBlockState()
                .setValue(SlabBlock.TYPE, code == 1 ? SlabType.BOTTOM : SlabType.TOP);
        int k = code - 3;
        Direction facing = new Direction[]{Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH}[k / 10];
        StairsShape shape = new StairsShape[]{StairsShape.STRAIGHT, StairsShape.INNER_LEFT, StairsShape.INNER_RIGHT,
                StairsShape.OUTER_LEFT, StairsShape.OUTER_RIGHT}[k % 5];
        return Blocks.POLISHED_DIORITE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, facing)
                .setValue(StairBlock.HALF, k / 5 % 2 == 0 ? Half.BOTTOM : Half.TOP).setValue(StairBlock.SHAPE, shape);
    }

    /** side: 0 to 3 for east, south, west, north, the way the tall side of the stair faces. */
    private static BlockState stair(int side, Half half) {
        Direction facing = new Direction[]{Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH}[side];
        return Blocks.TUFF_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, facing).setValue(StairBlock.HALF, half);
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
                    if (id == StationGen.BARS || id == StationGen.WALL) level.getChunk(p).markPosForPostProcessing(p);
                }
            }
        // each vent gets its reach, and whether its floor has to be fought first
        for (StationGen.Lift l : gen.lifts) {
            if (l.x() < x0 || l.x() > x0 + 15 || l.z() < z0 || l.z() > z0 + 15) continue;
            level.setBlock(p.set(l.x(), BASE + l.y(), l.z()), Lifts.VENT.defaultBlockState()
                    .setValue(LiftVent.RISE, l.rise() / 4).setValue(LiftVent.OPEN, !l.sealed()), 2);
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
