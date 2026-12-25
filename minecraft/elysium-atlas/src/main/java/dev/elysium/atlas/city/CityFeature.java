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
        boolean any = false;
        for (City c : Atlas.get().cities) any |= place(ctx, c);
        return any;
    }

    private boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx, City c) {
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
                if (g == Integer.MIN_VALUE || k == City.NONE || k >= City.BRIDGE) continue;
                any = true;
                int lb = lotBase[(z - bz0) * 16 + (x - bx0)];
                int top = lb != Integer.MIN_VALUE ? lb - 1 : g;          // last solid block
                int solid = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
                int surf = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                for (int y = top + 1; y <= Math.max(surf, sea - 1) + 1; y++)
                    level.setBlock(p.set(x, y, z), y < sea ? WATER : AIR, 2);
                for (int y = Math.min(solid + 1, top - 6); y < top; y++)
                    level.setBlock(p.set(x, y, z), y < top - 3 ? STONE : DIRT, 2);
                level.setBlock(p.set(x, top, z), surface(c, k, x, z, top < sea - 1), 2);
                // lot rectangles are wider than the ruins on them: what a template does not cover stays open ground,
                // so it is paved and planted like any other (the template overwrites its own footprint)
                if (top >= sea) plant(level, p, k == City.LOT ? City.YARD : k, x, top + 1, z);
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
            City.clip(st, chunkBox, pos, rot).placeInWorld(level, pos, pos, s, RandomSource.create(l.seed()), 2);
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
                if (s == 0 || c.kind(x, z) == City.BRIDGE || c.kind(x, z) == City.RIVER) continue;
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
        // 5. bridges
        for (int z = bz0; z <= bz1; z++)
            for (int x = bx0; x <= bx1; x++)
                switch (c.kind(x, z)) {
                    case City.BRIDGE -> {
                        if ((c.sub(x, z) & City.BR_RIVER) != 0) river(level, p, x, z, c.subFloor(x, z), 4);
                        bridge(level, p, x, z, c.ground(x, z), c.sub(x, z));
                        any = true;
                    }
                    case City.RIVER -> { river(level, p, x, z, c.ground(x, z), c.sub(x, z)); any = true; }
                    case City.PIER -> { pier(level, p, x, z, sea); any = true; }
                    case City.SEAWALL -> { seawall(level, p, x, z, c.ground(x, z), sea); any = true; }
                    default -> { }
                }
        return any;
    }

    /** One column of city river or lake: water surface at y = surface over a mud or gravel bed; depth 0 is a stone sill. */
    private static void river(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int surface, int depth) {
        int solid = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        int bed = surface - depth;
        for (int y = surface + 1; y <= Math.max(top, surface + 4); y++) level.setBlock(p.set(x, y, z), AIR, 2);
        for (int y = Math.min(solid + 1, bed - 4); y < bed; y++) level.setBlock(p.set(x, y, z), STONE, 2);
        double r = hash(x, 0, z, 40);
        level.setBlock(p.set(x, bed, z), depth == 0 ? Blocks.STONE_BRICKS.defaultBlockState() : r < 0.45 ? Blocks.MUD.defaultBlockState()
                : r < 0.75 ? Blocks.GRAVEL.defaultBlockState() : r < 0.9 ? Blocks.CLAY.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState(), 2);
        for (int y = bed + 1; y <= surface; y++) level.setBlock(p.set(x, y, z), WATER, 2);
    }

    /**
     * One column of a ruined bridge: deck at d (surface) over a girder layer, railings on the edges, piers down to
     * the river bed, towers (stone: solid with a gateway arch over the roadway; steel: two legs with cross beams),
     * and collapsed spans where only a few bent bars hang.
     */
    private static void bridge(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int d, int f) {
        boolean stone = (f & City.BR_STONE) != 0, edge = (f & City.BR_EDGE) != 0;
        if ((f & City.BR_GAP) != 0 && (f & (City.BR_PIER | City.BR_TOWER)) == 0) {
            if (hash(x, d, z, 20) < 0.06) level.setBlock(p.set(x, d - 1, z), Blocks.IRON_BARS.defaultBlockState(), 2);
            return;
        }
        int bed = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        if ((f & City.BR_TOWER) != 0) {
            int h = stone ? 38 : 48, top = d + h - (int) (patch(x, z, 3, 21) * 8);
            for (int y = bed; y <= top; y++) {
                boolean open = stone ? (!edge && y > d && y <= d + 14 + (int) (3 * Math.sin(Math.PI * patch(x, z, 4, 22))))
                                     : (!edge && y > d && !(y >= d + 16 && y <= d + 17) && y < top - 2);
                if (y == d) { level.setBlock(p.set(x, y, z), deck(x, z, stone), 2); continue; }
                level.setBlock(p.set(x, y, z), open ? AIR : structure(x, y, z, stone), 2);
            }
            return;
        }
        if ((f & City.BR_PIER) != 0)
            for (int y = bed; y < d - 1; y++) level.setBlock(p.set(x, y, z), structure(x, y, z, stone), 2);
        level.setBlock(p.set(x, d - 1, z), stone ? structure(x, d - 1, z, true)
                : hash(x, 1, z, 23) < 0.8 ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : Blocks.DEEPSLATE_TILES.defaultBlockState(), 2);
        level.setBlock(p.set(x, d, z), deck(x, z, stone), 2);
        for (int y = d + 1; y <= d + 4; y++) level.setBlock(p.set(x, y, z), AIR, 2);
        if (edge && hash(x, d, z, 24) < 0.75)
            level.setBlock(p.set(x, d + 1, z), stone ? Blocks.STONE_BRICK_WALL.defaultBlockState() : Blocks.IRON_BARS.defaultBlockState(), 2);
        else if (!edge) plant(level, p, City.ROAD, x, d + 1, z);
    }

    private static final BlockState WEATHERED_COPPER = net.minecraft.core.registries.BuiltInRegistries.BLOCK
            .getValue(net.minecraft.resources.Identifier.withDefaultNamespace("weathered_copper")).defaultBlockState();

    /** Old pier at the pre-rise waterline, now half sunk: planks awash or just above the surface, gaps, pilings. */
    private static void pier(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int sea) {
        int bed = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        boolean piling = Math.floorMod(x, 5) == 0 && Math.floorMod(z, 5) == 0;
        if (piling) {
            int top = sea + (hash(x, 0, z, 30) < 0.4 ? 2 : 0);
            for (int y = bed; y <= top; y++)
                level.setBlock(p.set(x, y, z), hash(x, y, z, 31) < 0.7 ? Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState() : Blocks.SPRUCE_LOG.defaultBlockState(), 2);
            return;
        }
        double w = patch(x, z, 7, 32), r = hash(x, 1, z, 33);
        if (r < 0.15 || w < 0.25) return;                      // missing planks, collapsed bays
        int y = w > 0.55 ? sea : sea - 1;                      // dry above the surface, or awash under it
        BlockState b = r < 0.5 ? Blocks.SPRUCE_PLANKS.defaultBlockState() : r < 0.75 ? Blocks.DARK_OAK_PLANKS.defaultBlockState()
                : r < 0.9 ? Blocks.SPRUCE_SLAB.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState();
        if (y < sea && b.hasProperty(BlockStateProperties.WATERLOGGED)) b = b.setValue(BlockStateProperties.WATERLOGGED, true);
        level.setBlock(p.set(x, y, z), b, 2);
        if (y >= sea && r > 0.97) level.setBlock(p.set(x, y + 1, z), Blocks.BARREL.defaultBlockState(), 2);
    }

    /** Stone quay wall from the river bed to the quay, a broken parapet on top. */
    private static void seawall(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z, int g, int sea) {
        int bed = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        for (int y = Math.min(bed, g); y <= g; y++) {
            double r = hash(x, y, z, 34), w = patch(x + y * 5, z, 4, 35);
            BlockState b = y < sea && w > 0.5 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState()
                    : r < 0.55 ? Blocks.STONE_BRICKS.defaultBlockState() : r < 0.8 ? Blocks.ANDESITE.defaultBlockState()
                    : Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
            level.setBlock(p.set(x, y, z), b, 2);
        }
        if (hash(x, g, z, 36) < 0.55) level.setBlock(p.set(x, g + 1, z), Blocks.STONE_BRICK_WALL.defaultBlockState(), 2);
        for (int y = g + 2; y <= g + 4; y++) level.setBlock(p.set(x, y, z), AIR, 2);
    }

    private static BlockState deck(int x, int z, boolean stone) {
        double r = hash(x, 2, z, 25), w = patch(x, z, 5, 26);
        if (w > 0.7) return r < 0.6 ? Blocks.MOSS_BLOCK.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
        if (stone) return r < 0.5 ? Blocks.STONE_BRICKS.defaultBlockState() : r < 0.8 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState() : Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
        return r < 0.45 ? Blocks.ANDESITE.defaultBlockState() : r < 0.75 ? Blocks.TUFF.defaultBlockState()
                : r < 0.9 ? Blocks.GRAVEL.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
    }

    private static BlockState structure(int x, int y, int z, boolean stone) {
        double r = hash(x, y, z, 27), w = patch(x + y * 3, z - y * 2, 4, 28);
        if (stone) return w > 0.65 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState()
                : r < 0.7 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
        return w > 0.7 ? WEATHERED_COPPER
                : r < 0.6 ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : r < 0.85 ? Blocks.DEEPSLATE_TILES.defaultBlockState()
                : Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
    }

    /** Line the sides of a carved subway column where the neighbour is not carved. */
    private static void walls(WorldGenLevel level, City c, BlockPos.MutableBlockPos p, int x, int z, int y0, int y1, boolean wet, int sea) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int nx = x + d.getStepX(), nz = z + d.getStepZ();
            if (c.sub(nx, nz) != 0 && c.kind(nx, nz) != City.BRIDGE && c.kind(nx, nz) != City.RIVER) continue;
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

    private static final BlockState[] ASPHALT = {Blocks.TUFF.defaultBlockState(), Blocks.TUFF.defaultBlockState(),
            Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.DEEPSLATE.defaultBlockState(), Blocks.SMOOTH_BASALT.defaultBlockState(),
            Blocks.ANDESITE.defaultBlockState()};
    private static final BlockState[] SIDEWALK = {Blocks.SMOOTH_STONE.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(),
            Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), Blocks.POLISHED_ANDESITE.defaultBlockState()};

    /** Cells of the same street kind from (x, z) to the first other kind along +-axis, up to max (both ways summed). */
    private static int run(City c, int x, int z, int dx, int dz, int max) {
        int k = c.kind(x, z), n = 1;
        for (int i = 1; i <= max && c.kind(x + dx * i, z + dz * i) == k; i++) n++;
        for (int i = 1; i <= max && c.kind(x - dx * i, z - dz * i) == k; i++) n++;
        return n;
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Distance (1 = touching) from a street cell to the nearest non-street cell, up to max + 1. */
    private static int edgeDist(City c, int x, int z, int max) {
        for (int d = 1; d <= max; d++)
            for (int[] v : SIDES) {
                int k = c.kind(x + v[0] * d, z + v[1] * d);
                if (k != City.ROAD && k != City.BROADWAY) return d;
            }
        return max + 1;
    }

    /**
     * Street and yard surfaces. Streets: sidewalks (2 cells) and a kerb on streets 8+ wide, asphalt between. Wear is
     * neglect (a neighbourhood-scale field, so whole districts are greener or barer, never untouched), plus the places
     * soil collects first: gutters along the kerb, sidewalk joints and a crack network across the asphalt.
     */
    private static BlockState surface(City c, int kind, int x, int z, boolean underwater) {
        double r = hash(x, 0, z, 1), w = patch(x, z, 6, 2);
        if (underwater) return r < 0.35 ? Blocks.MUD.defaultBlockState() : r < 0.6 ? Blocks.GRAVEL.defaultBlockState()
                : r < 0.8 ? Blocks.CLAY.defaultBlockState() : Blocks.ANDESITE.defaultBlockState();
        if (kind == City.PARK) {
            // overgrown park: grass and leaf-litter ground, old paths as gravel lines that the grass is closing over
            boolean path = (Math.floorMod(x + (int) (patch(z, x, 23, 31) * 9), 29) < 2 || Math.floorMod(z + (int) (patch(x, z, 23, 32) * 9), 37) < 2)
                    && patch(x, z, 9, 33) < 0.6;
            if (path) return r < 0.55 ? Blocks.GRAVEL.defaultBlockState() : r < 0.8 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
            return r < 0.82 ? Blocks.GRASS_BLOCK.defaultBlockState() : r < 0.92 ? Blocks.PODZOL.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
        }
        if (kind == City.ROAD || kind == City.BROADWAY) {
            double neglect = 0.65 * patch(x, z, 48, 11) + 0.35 * patch(x, z, 13, 12);      // 0..1, districts and stretches
            int width = Math.min(run(c, x, z, 1, 0, 10), run(c, x, z, 0, 1, 10));
            int d = edgeDist(c, x, z, 4);
            boolean walks = width >= 8;
            boolean sidewalk = walks && d <= 2, kerb = walks && d == 3, gutter = walks ? d == 3 || d == 4 : d == 1;
            // crack network: wandering lines across the paving, more of them where neglect is high
            boolean crack = (Math.floorMod(x + (int) (patch(z, x, 17, 13) * 6), 9) == 0 || Math.floorMod(z + (int) (patch(x, z, 17, 14) * 6), 11) == 0)
                    && patch(x, z, 5, 15) < 0.35 + 0.5 * neglect;
            double green = 0.04 + 0.7 * Math.max(0, neglect - 0.3) + (gutter ? 0.25 : 0) + (crack ? 0.35 : 0) + (sidewalk && (x + z) % 3 == 0 ? 0.08 : 0);
            // clumps, not speckle: a fine patch field against the green share, with a little per-block edge noise
            if (patch(x, z, 3, 18) * 0.85 + r * 0.15 < green * (0.6 + 0.8 * w)) {
                double q = hash(x, 0, z, 16);
                return q < 0.55 ? Blocks.GRASS_BLOCK.defaultBlockState() : q < 0.75 ? Blocks.MOSS_BLOCK.defaultBlockState()
                        : q < 0.9 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.ROOTED_DIRT.defaultBlockState();
            }
            double q = hash(x, 0, z, 17);
            if ((crack && q < 0.6) || patch(x, z, 3, 21) < 0.12 * neglect) return q < 0.5 ? Blocks.GRAVEL.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
            if (sidewalk) return SIDEWALK[Math.min(SIDEWALK.length - 1, (int) ((patch(x, z, 3, 20) * 0.7 + q * 0.3) * SIDEWALK.length))];
            if (kerb) return q < 0.7 ? Blocks.STONE.defaultBlockState() : Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
            // asphalt in worn slabs: one material per few blocks, darker where it is still intact
            double slab = patch(x, z, 4, 19) * 0.8 + q * 0.2;
            return ASPHALT[Math.min(ASPHALT.length - 1, (int) (slab * ASPHALT.length))];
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
        } else if (kind == City.YARD && r < 0.06) {   // (parks: their biome adds trees and flowers)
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
