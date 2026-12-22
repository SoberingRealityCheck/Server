package dev.elysium.atlas.city;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.util.RandomSource;

/**
 * elysium_atlas:city. Builds one chunk of a baked city plan, every step a function of world position only, so
 * chunks join without seams in any generation order:
 *   1. shape the ground: streets, yards and lots to the plan's ground (fill below, clear above; water below sea level)
 *   2. surface: weathered street paving, rubble yards, plants
 *   3. ruins: each lot's decayed template, clipped to this chunk; drowned lots flooded to sea level
 *   4. subway: tunnels, stations and stairwells carved last, so they cut through basements
 * Placed in the city biomes' surface_structures step.
 */
public final class CityFeature extends Feature<NoneFeatureConfiguration> {
    public CityFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState(),
            STONE = Blocks.STONE.defaultBlockState(), DIRT = Blocks.DIRT.defaultBlockState();

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!Atlas.active()) return false;
        City c = Atlas.get().city;
        if (c == null) return false;
        WorldGenLevel level = ctx.level();
        int bx0 = ctx.origin().getX() & ~15, bz0 = ctx.origin().getZ() & ~15, bx1 = bx0 + 15, bz1 = bz0 + 15;
        City.Tile tile = c.tile(bx0, bz0);
        if (tile == null) return false;
        int sea = c.seaLevelY;
        int[] lotBase = new int[256];
        java.util.Arrays.fill(lotBase, Integer.MIN_VALUE);
        var lots = tile.lots.stream().filter(l -> l.touches(bx0, bz0, bx1, bz1)).toList();
        for (City.Lot l : lots)
            for (int z = Math.max(l.z0(), bz0); z <= Math.min(l.z1(), bz1); z++)
                for (int x = Math.max(l.x0(), bx0); x <= Math.min(l.x1(), bx1); x++)
                    lotBase[(z - bz0) * 16 + (x - bx0)] = l.baseY();
        boolean any = false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // 1-2. ground and surface
        for (int z = bz0; z <= bz1; z++) {
            for (int x = bx0; x <= bx1; x++) {
                int k = c.kind(x, z), g = c.ground(x, z);
                if (g == Integer.MIN_VALUE || k == City.NONE || k == City.PARK) continue;
                any = true;
                int lb = lotBase[(z - bz0) * 16 + (x - bx0)];
                int top = lb != Integer.MIN_VALUE ? lb - 1 : g;          // last solid block
                int solid = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
                int surf = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                for (int y = top + 1; y <= Math.max(surf, sea - 1) + 1; y++)
                    level.setBlock(p.set(x, y, z), y < sea ? WATER : AIR, 2);
                for (int y = Math.min(solid + 1, top - 6); y < top; y++)
                    level.setBlock(p.set(x, y, z), y < top - 3 ? STONE : DIRT, 2);
                level.setBlock(p.set(x, top, z), surface(k, x, z, top < sea - 1, lb != Integer.MIN_VALUE), 2);
                if (lb == Integer.MIN_VALUE && top >= sea) plant(level, p, k, x, top + 1, z);
            }
        }
        // 3. ruins
        var blocks = level.holderLookup(Registries.BLOCK);
        BoundingBox chunkBox = new BoundingBox(bx0, level.getMinY(), bz0, bx1, level.getMaxY(), bz1);
        for (City.Lot l : lots) {
            City.Template t = c.templates.get(l.template());
            StructureTemplate st = c.template(l.template(), blocks);
            Rotation rot = Rotation.values()[l.rotation() & 3];
            StructurePlaceSettings s = new StructurePlaceSettings().setRotation(rot).setMirror(Mirror.NONE)
                    .setBoundingBox(chunkBox).setIgnoreEntities(true).setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
            BoundingBox at0 = st.getBoundingBox(s, BlockPos.ZERO);
            BlockPos pos = new BlockPos(l.x0() - at0.minX(), l.baseY() - t.groundY(), l.z0() - at0.minZ());
            st.placeInWorld(level, pos, pos, s, RandomSource.create(l.seed()), 2);
            any = true;
            if (l.drowned()) {
                for (int z = Math.max(l.z0(), bz0); z <= Math.min(l.z1(), bz1); z++)
                    for (int x = Math.max(l.x0(), bx0); x <= Math.min(l.x1(), bx1); x++)
                        for (int y = l.baseY() - t.groundY(); y < sea; y++) {
                            BlockState b = level.getBlockState(p.set(x, y, z));
                            if (b.isAir()) level.setBlock(p, WATER, 2);
                            else if (b.hasProperty(BlockStateProperties.WATERLOGGED) && !b.getValue(BlockStateProperties.WATERLOGGED))
                                level.setBlock(p, b.setValue(BlockStateProperties.WATERLOGGED, true), 2);
                        }
            }
        }
        // 4. subway
        for (int z = bz0; z <= bz1; z++) {
            for (int x = bx0; x <= bx1; x++) {
                int s = c.sub(x, z);
                if (s == 0) continue;
                any = true;
                int type = s & 15, f = c.subFloor(x, z), g = c.ground(x, z);
                boolean wet = g != Integer.MIN_VALUE && g < sea;
                if (type == City.SUB_STAIR) {
                    Direction up = switch ((s >> 4) & 3) { case 0 -> Direction.NORTH; case 1 -> Direction.EAST; case 2 -> Direction.SOUTH; default -> Direction.WEST; };
                    int top = Math.max(g == Integer.MIN_VALUE ? f + 4 : g, f + 3);
                    level.setBlock(p.set(x, f - 1, z), Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, up)
                            .setValue(StairBlock.WATERLOGGED, wet && f - 1 < sea), 2);
                    for (int y = f; y <= top; y++) level.setBlock(p.set(x, y, z), wet && y < sea ? WATER : AIR, 2);
                    walls(level, c, p, x, z, f - 1, top, wet, sea);
                    continue;
                }
                int h = type == City.SUB_STATION ? 6 : 5;
                level.setBlock(p.set(x, f - 1, z), floor(type, x, z), 2);
                for (int y = f; y < f + h; y++) level.setBlock(p.set(x, y, z), wet && y < sea ? WATER : AIR, 2);
                level.setBlock(p.set(x, f + h, z), wall(x, f + h, z), 2);
                walls(level, c, p, x, z, f - 1, f + h, wet, sea);
                if (type == City.SUB_STATION && !wet && hash(x, f, z, 77) < 0.0015)
                    chest(level, p.set(x, f, z), x, f, z);
            }
        }
        return any;
    }

    /** Line the sides of a carved subway column where the neighbour is not carved. */
    private static void walls(WorldGenLevel level, City c, BlockPos.MutableBlockPos p, int x, int z, int y0, int y1, boolean wet, int sea) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int nx = x + d.getStepX(), nz = z + d.getStepZ();
            if (c.sub(nx, nz) != 0) continue;
            for (int y = y0; y <= y1; y++) {
                p.set(nx, y, nz);
                BlockState b = level.getBlockState(p);
                if (!b.isAir() && b.getFluidState().isEmpty() && !b.is(Blocks.DIRT) && !b.is(Blocks.GRAVEL) && !b.is(Blocks.SAND)) continue;
                level.setBlock(p, wall(nx, y, nz), 2);
            }
        }
    }

    private static double hash(int x, int y, int z, int salt) {
        long h = x * 3129871L ^ z * 116129781L ^ y * 0x9E3779B97F4A7C15L ^ salt * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ (h >>> 33)) * 0xff51afd7ed558ccdL; h = (h ^ (h >>> 33)) * 0xc4ceb9fe1a85ec53L; h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Smooth 2-D value noise in [0, 1), cell size s blocks: weathering comes in patches, not speckle. */
    private static double patch(int x, int z, int s, int salt) {
        int ix = Math.floorDiv(x, s), iz = Math.floorDiv(z, s);
        double fx = (x - ix * s) / (double) s, fz = (z - iz * s) / (double) s;
        fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
        double a = hash(ix, 0, iz, salt), b = hash(ix + 1, 0, iz, salt), c = hash(ix, 0, iz + 1, salt), d = hash(ix + 1, 0, iz + 1, salt);
        return (a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + d * fx) * fz;
    }

    private static BlockState surface(int kind, int x, int z, boolean underwater, boolean lot) {
        double r = hash(x, 0, z, 1), w = patch(x, z, 6, 2);
        if (underwater) return r < 0.35 ? Blocks.MUD.defaultBlockState() : r < 0.6 ? Blocks.GRAVEL.defaultBlockState()
                : r < 0.8 ? Blocks.CLAY.defaultBlockState() : Blocks.ANDESITE.defaultBlockState();
        if (lot) return Blocks.STONE.defaultBlockState();
        if (kind == City.ROAD || kind == City.BROADWAY) {
            if (w > 0.62) return r < 0.6 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState();
            if (w > 0.5) return r < 0.5 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.GRAVEL.defaultBlockState();
            return r < 0.35 ? Blocks.TUFF.defaultBlockState() : r < 0.6 ? Blocks.ANDESITE.defaultBlockState()
                    : r < 0.75 ? Blocks.COBBLESTONE.defaultBlockState() : r < 0.88 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
                    : Blocks.GRAVEL.defaultBlockState();
        }
        // yard: rubble ground going back to green
        if (w > 0.45) return r < 0.8 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.ROOTED_DIRT.defaultBlockState();
        return r < 0.3 ? Blocks.COARSE_DIRT.defaultBlockState() : r < 0.5 ? Blocks.GRAVEL.defaultBlockState()
                : r < 0.7 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : r < 0.85 ? Blocks.COBBLESTONE.defaultBlockState()
                : Blocks.MOSS_BLOCK.defaultBlockState();
    }

    private static void plant(WorldGenLevel level, BlockPos.MutableBlockPos p, int kind, int x, int y, int z) {
        BlockState under = level.getBlockState(p.set(x, y - 1, z));
        double r = hash(x, y, z, 3);
        if (under.is(Blocks.GRASS_BLOCK) || under.is(Blocks.MOSS_BLOCK)) {
            BlockState b = r < 0.35 ? Blocks.SHORT_GRASS.defaultBlockState() : r < 0.45 ? Blocks.FERN.defaultBlockState()
                    : r < 0.5 ? Blocks.MOSS_CARPET.defaultBlockState() : r < 0.52 ? Blocks.BUSH.defaultBlockState() : null;
            if (b != null) level.setBlock(p.set(x, y, z), b, 2);
        } else if (kind == City.YARD && r < 0.06) {
            // rubble mound stub
            level.setBlock(p.set(x, y, z), r < 0.03 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState(), 2);
        }
    }

    private static BlockState floor(int type, int x, int z) {
        double r = hash(x, 1, z, 5);
        if (type == City.SUB_STATION) return r < 0.7 ? Blocks.POLISHED_ANDESITE.defaultBlockState() : Blocks.ANDESITE.defaultBlockState();
        return r < 0.5 ? Blocks.GRAVEL.defaultBlockState() : r < 0.8 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
    }

    private static BlockState wall(int x, int y, int z) {
        double r = hash(x, y, z, 6), w = patch(x + y * 7, z - y * 5, 5, 7);
        if (w > 0.6) return r < 0.6 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState();
        return r < 0.55 ? Blocks.STONE_BRICKS.defaultBlockState() : r < 0.85 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
                : Blocks.DEEPSLATE_TILES.defaultBlockState();
    }

    private static void chest(WorldGenLevel level, BlockPos pos, int x, int y, int z) {
        level.setBlock(pos, net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("oxidized_copper_chest")).defaultBlockState(), 2);
        if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity be)
            be.setLootTable(net.minecraft.resources.ResourceKey.create(Registries.LOOT_TABLE,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("elysium", "chests/ruin_basement")), (long) (hash(x, y, z, 8) * Long.MAX_VALUE));
    }
}
