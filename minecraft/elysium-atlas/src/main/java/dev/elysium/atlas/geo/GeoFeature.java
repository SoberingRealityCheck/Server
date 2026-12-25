package dev.elysium.atlas.geo;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** elysium_atlas:geo. Shapes and paints this chunk's part of the places in {@link Geo}, in the last generation step. */
public final class GeoFeature extends Feature<NoneFeatureConfiguration> {
    public GeoFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    /** Furthest the flattening may move the ground, in blocks. */
    private static final int MOVE = 8;

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!Atlas.active()) return false;
        Atlas atlas = Atlas.get();
        WorldGenLevel level = ctx.level();
        int bx0 = ctx.origin().getX() & ~15, bz0 = ctx.origin().getZ() & ~15;
        Geo.Places places = Geo.of(atlas);
        boolean any = false;
        for (Geo.Canyon c : places.canyons())
            if (bx0 + 15 >= c.x0() && bx0 <= c.x1() && bz0 + 15 >= c.z0() && bz0 <= c.z1()) { canyon(level, atlas, c, bx0, bz0); any = true; }
        for (Geo.Ellipse e : places.basins())
            if (e.near(bx0, bz0, e.rx() / 2)) { basin(level, atlas, e, bx0, bz0); any = true; }
        for (Geo.Ellipse e : places.terraces())
            if (e.near(bx0, bz0, e.rx() / 2)) { terraces(level, atlas, e, bx0, bz0); any = true; }
        for (Geo.Pool p : places.pools()) {
            int reach = (int) Math.ceil(p.r() * 1.7) + 2;
            if (bx0 + 15 >= p.x() - reach && bx0 <= p.x() + reach && bz0 + 15 >= p.z() - reach && bz0 <= p.z() + reach) { pool(level, atlas, p, bx0, bz0); any = true; }
        }
        for (Geo.Geyser g : places.geysers())
            if (g.x() >= bx0 - 4 && g.x() <= bx0 + 19 && g.z() >= bz0 - 4 && g.z() <= bz0 + 19) { geyser(level, atlas, g, bx0, bz0); any = true; }
        return any;
    }

    // ---- basin ground ------------------------------------------------------------------------------------------------
    private static void basin(WorldGenLevel level, Atlas atlas, Geo.Ellipse e, int bx0, int bz0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = bz0; z <= bz0 + 15; z++)
            for (int x = bx0; x <= bx0 + 15; x++) {
                double d = e.at(x, z);
                if (d >= 1.25 || atlas.channelEdge(x, z) < 1.5) continue;
                int ground = ground(level, x, z, p);
                if (d < 1) {
                    ground = settle(level, x, z, ground, (int) Math.floor(atlas.height(x, z)), Blocks.CALCITE.defaultBlockState(), p);
                    clearAbove(level, x, z, ground, p);
                }
                if (!level.getFluidState(p.set(x, ground + 1, z)).isEmpty()) continue;
                double fleck = Geo.hash(x, z, 21), patch = Geo.noise(x, z, 7, 22), streak = Geo.noise(x, z, 13, 23);
                Block b;
                if (e.mud()) b = patch < 0.45 ? Blocks.MUD : patch < 0.6 ? Blocks.PACKED_MUD : fleck < 0.5 ? Blocks.COARSE_DIRT : Blocks.CALCITE;
                else if (d > 0.85) {                              // ragged edge: bare soil and crust, then the meadow
                    if (fleck > (1.25 - d) / 0.4) continue;
                    b = patch < 0.5 ? Blocks.COARSE_DIRT : Blocks.CALCITE;
                } else if (Math.abs(streak - 0.5) < 0.035) b = fleck < 0.5 ? Blocks.TERRACOTTA : Blocks.DYED_TERRACOTTA.brown();   // runoff channels
                else if (Math.abs(streak - 0.5) < 0.065) b = fleck < 0.5 ? Blocks.DYED_TERRACOTTA.orange() : Blocks.DYED_TERRACOTTA.yellow();
                else b = patch < 0.48 ? Blocks.DIORITE : patch > 0.76 ? Blocks.DYED_TERRACOTTA.white() : fleck < 0.12 ? Blocks.ANDESITE : fleck < 0.45 ? Blocks.DIORITE : Blocks.CALCITE;
                level.setBlock(p.set(x, ground, z), b.defaultBlockState(), 2);
                // bleached dead trunks, killed where the hot ground spread
                if (d > 0.55 && d < 0.95 && Geo.hash(x, z, 24) < 0.006) {
                    int h = 2 + (int) (Geo.hash(x, z, 25) * 6);
                    for (int y = 1; y <= h; y++) level.setBlock(p.set(x, ground + y, z), Blocks.ACACIA_WOOD.defaultBlockState(), 2);
                }
            }
    }

    // ---- hot pools ---------------------------------------------------------------------------------------------------
    private static void pool(WorldGenLevel level, Atlas atlas, Geo.Pool pool, int bx0, int bz0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int surface = (int) Math.floor(atlas.height(pool.x(), pool.z()));
        boolean big = pool.r() >= 5;
        int reach = (int) Math.ceil(pool.r() * 1.7) + 2;
        for (int z = Math.max(bz0, pool.z() - reach); z <= Math.min(bz0 + 15, pool.z() + reach); z++)
            for (int x = Math.max(bx0, pool.x() - reach); x <= Math.min(bx0 + 15, pool.x() + reach); x++) {
                double dist = Math.hypot(x - pool.x(), z - pool.z()) + (Geo.noise(x, z, 4, 31) - 0.5) * Math.min(3, pool.r() * 0.5);
                double f = dist / pool.r();
                if (f <= 1) {
                    int depth = 1 + (int) Math.round((big ? 4 : 2) * Math.max(0, 1 - f * f));
                    int ground = ground(level, x, z, p);
                    for (int y = surface + 1; y <= Math.max(ground, surface) + 3; y++) level.setBlock(p.set(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                    for (int y = surface - depth + 1; y <= surface; y++) level.setBlock(p.set(x, y, z), Blocks.WATER.defaultBlockState(), 2);
                    for (int y = surface - depth - 2; y <= surface - depth; y++) level.setBlock(p.set(x, y, z), bed(f, big).defaultBlockState(), 2);
                } else if (dist <= pool.r() + 1.6) {             // rim: holds the water in
                    int ground = ground(level, x, z, p);
                    for (int y = Math.min(ground, surface - 4); y <= surface; y++)
                        if (y > ground || y > surface - 2) level.setBlock(p.set(x, y, z), (big ? Blocks.DYED_TERRACOTTA.orange() : Geo.hash(x, z, 32) < 0.5 ? Blocks.CALCITE : Blocks.DIORITE).defaultBlockState(), 2);
                    clearAbove(level, x, z, Math.max(ground, surface), p);
                } else if (big && dist <= pool.r() * 1.65) {     // bacterial mats fanning out from the large springs
                    double a = Math.atan2(z - pool.z(), x - pool.x());
                    double finger = Geo.noise((int) (a * pool.r() * 1.6), 0, 4, 33);
                    if ((dist / pool.r() - 1) / 0.65 > finger) continue;
                    int ground = ground(level, x, z, p);
                    level.setBlock(p.set(x, ground, z), (Geo.hash(x, z, 34) < 0.6 ? Blocks.DYED_TERRACOTTA.orange() : finger > 0.6 ? Blocks.DYED_TERRACOTTA.yellow() : Blocks.DYED_TERRACOTTA.brown()).defaultBlockState(), 2);
                }
            }
        if (pool.steams() && pool.x() >= bx0 && pool.x() <= bx0 + 15 && pool.z() >= bz0 && pool.z() <= bz0 + 15) {
            int depth = 1 + (big ? 4 : 2);
            level.setBlock(p.set(pool.x(), surface - depth, pool.z()), Vents.VENT.defaultBlockState(), 2);
        }
    }

    /** Pool bed by distance from the middle: deep blue, pale blue, green, yellow, orange. */
    private static Block bed(double f, boolean big) {
        if (!big) return f < 0.45 ? Blocks.CONCRETE.lightBlue() : f < 0.75 ? Blocks.CALCITE : Blocks.DYED_TERRACOTTA.yellow();
        return f < 0.45 ? Blocks.CONCRETE.blue() : f < 0.62 ? Blocks.CONCRETE.lightBlue() : f < 0.76 ? Blocks.DYED_TERRACOTTA.lime() : f < 0.89 ? Blocks.CONCRETE.yellow() : Blocks.CONCRETE.orange();
    }

    // ---- travertine terraces -----------------------------------------------------------------------------------------
    private static int tread(Atlas atlas, int x, int z) {
        return (int) Math.floor((atlas.height(x, z) + (Geo.noise(x, z, 6, 41) - 0.5) * 2.5) / 3.0) * 3;
    }

    private static void terraces(WorldGenLevel level, Atlas atlas, Geo.Ellipse e, int bx0, int bz0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = bz0; z <= bz0 + 15; z++)
            for (int x = bx0; x <= bx0 + 15; x++) {
                if (e.at(x, z) >= 1 || atlas.channelEdge(x, z) < 1.5) continue;
                int want = tread(atlas, x, z);
                int ground = settle(level, x, z, ground(level, x, z, p), want, Blocks.CALCITE.defaultBlockState(), p);
                clearAbove(level, x, z, ground, p);
                double streak = Geo.noise(x * 3, z, 9, 42), fleck = Geo.hash(x, z, 43);
                Block face = streak < 0.3 ? Blocks.DYED_TERRACOTTA.orange() : streak < 0.45 ? Blocks.DYED_TERRACOTTA.yellow() : streak < 0.75 ? Blocks.CALCITE : Blocks.DYED_TERRACOTTA.white();
                int lowest = Math.min(Math.min(tread(atlas, x + 1, z), tread(atlas, x - 1, z)), Math.min(tread(atlas, x, z + 1), tread(atlas, x, z - 1)));
                for (int y = Math.max(ground - 4, Math.min(lowest, ground)); y <= ground; y++) level.setBlock(p.set(x, y, z), face.defaultBlockState(), 2);
                if (lowest < ground) continue;                     // the lip of a step stays dry and holds the pool behind it
                if (Geo.noise(x, z, 8, 44) > 0.6) {
                    level.setBlock(p.set(x, ground, z), Blocks.WATER.defaultBlockState(), 2);
                    level.setBlock(p.set(x, ground - 1, z), (fleck < 0.7 ? Blocks.CALCITE : Blocks.DYED_TERRACOTTA.yellow()).defaultBlockState(), 2);
                    if (fleck < 0.01) level.setBlock(p, Vents.VENT.defaultBlockState(), 2);
                }
            }
    }

    // ---- geyser cones ------------------------------------------------------------------------------------------------
    private static void geyser(WorldGenLevel level, Atlas atlas, Geo.Geyser g, int bx0, int bz0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int base = (int) Math.floor(atlas.height(g.x(), g.z()));
        for (int z = Math.max(bz0, g.z() - 4); z <= Math.min(bz0 + 15, g.z() + 4); z++)
            for (int x = Math.max(bx0, g.x() - 4); x <= Math.min(bx0 + 15, g.x() + 4); x++) {
                double d = Math.hypot(x - g.x(), z - g.z()) + Geo.hash(x, z, 51) * 0.8;
                if (d > 4.2) continue;
                int top = base + (d < 1.8 ? 2 : d < 3 ? 1 : 0);
                int ground = settle(level, x, z, ground(level, x, z, p), top, Blocks.CALCITE.defaultBlockState(), p);
                clearAbove(level, x, z, ground, p);
                level.setBlock(p.set(x, ground, z), (Geo.hash(x, z, 52) < 0.6 ? Blocks.CALCITE : Blocks.DIORITE).defaultBlockState(), 2);
                if (x == g.x() && z == g.z())
                    level.setBlock(p, Vents.VENT.defaultBlockState().setValue(VentBlock.GEYSER, VentBlock.Geyser.of(g.everySeconds(), g.height())), 2);
            }
    }

    // ---- canyon walls ------------------------------------------------------------------------------------------------
    private static final Block[] STRATA = {Blocks.DYED_TERRACOTTA.yellow(), Blocks.DYED_TERRACOTTA.white(), Blocks.SMOOTH_SANDSTONE, Blocks.DYED_TERRACOTTA.orange(),
            Blocks.DYED_TERRACOTTA.yellow(), Blocks.CALCITE, Blocks.SANDSTONE, Blocks.TERRACOTTA};

    /** Rise of the canyon wall per block out from the river: opens the atlas's narrow notch into a V. */
    private static final double WALL = 0.85;

    private static void canyon(WorldGenLevel level, Atlas atlas, Geo.Canyon c, int bx0, int bz0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = bz0; z <= bz0 + 15; z++)
            for (int x = bx0; x <= bx0 + 15; x++) {
                double[] near = c.nearest(x, z);
                if (near[0] > c.half() || atlas.channelEdge(x, z) < 1) continue;
                int ground = ground(level, x, z, p);
                // gullies and buttresses: the wall line wanders in and out
                double out = Math.max(0, near[0] - 4 + (Geo.noise(x, z, 9, 61) - 0.5) * 8);
                int want = (int) Math.floor(near[1] + 1 + out * WALL);
                int cut = ground - want;
                double h = atlas.height(x, z), slope = 0;
                for (int[] o : new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) slope = Math.max(slope, Math.abs(atlas.height(x + o[0], z + o[1]) - h));
                boolean face = slope >= 1.6 || near[0] < 11;              // natural steep ground and the river banks
                if (cut < -2 && !face) continue;                          // already below the wall line
                if (!level.getFluidState(p.set(x, ground + 1, z)).isEmpty()) continue;
                if (cut > 0) {
                    clearAbove(level, x, z, want, p);
                    ground = want;
                }
                if (!face && (cut == 0 || cut < 0 && Geo.hash(x, z, 64) < 0.5)) continue;
                clearAbove(level, x, z, ground, p);
                int shift = (int) (Geo.noise(x, z, 17, 62) * 9);
                for (int y = ground; y > ground - 6; y--) {
                    BlockState old = level.getBlockState(p.set(x, y, z));
                    if (old.isAir() || !old.getFluidState().isEmpty()) continue;
                    int band = Math.floorMod((y + shift) / 3 + (Geo.noise(x * 2, z * 2, 9, 63) > 0.66 ? 3 : 0), STRATA.length);
                    level.setBlock(p, STRATA[band].defaultBlockState(), 2);
                }
            }
    }

    // ---- shared ------------------------------------------------------------------------------------------------------
    /** Y of the highest natural ground block: below plants, trunks, crowns and water. */
    private static int ground(WorldGenLevel level, int x, int z, BlockPos.MutableBlockPos p) {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
        for (; y > level.getMinY(); y--) {
            BlockState s = level.getBlockState(p.set(x, y, z));
            if (!s.isAir() && !s.canBeReplaced() && s.getFluidState().isEmpty() && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES)
                    && !s.getCollisionShape(level, p).isEmpty()) break;
        }
        return y;
    }

    /** Fill or cut the column to `want` (at most MOVE blocks); returns the new ground Y. */
    private static int settle(WorldGenLevel level, int x, int z, int ground, int want, BlockState fill, BlockPos.MutableBlockPos p) {
        int y1 = Math.max(ground - MOVE, Math.min(ground + MOVE, want));
        for (int y = ground; y > y1; y--) level.setBlock(p.set(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        for (int y = ground + 1; y <= y1; y++) level.setBlock(p.set(x, y, z), fill, 2);
        return y1;
    }

    private static void clearAbove(WorldGenLevel level, int x, int z, int ground, BlockPos.MutableBlockPos p) {
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        for (int y = ground + 1; y <= top; y++) level.setBlock(p.set(x, y, z), Blocks.AIR.defaultBlockState(), 2);
    }
}
