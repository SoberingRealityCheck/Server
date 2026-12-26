package dev.elysium.atlas.site;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.Atlas;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

/**
 * elysium_atlas:sites. Places the part of each superstructure that falls in this chunk, in the last generation step.
 * A "pad" site first levels its circle to the ground it stands on. A river site keeps the terrain, only clearing
 * trees from the columns it builds on, and carries its lowest blocks down to solid ground.
 */
public final class SiteFeature extends Feature<NoneFeatureConfiguration> {
    public SiteFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final ResourceKey<LootTable> SHIP_LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("elysium_atlas", "chests/ship"));

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!Atlas.active()) return false;
        WorldGenLevel level = ctx.level();
        int bx0 = ctx.origin().getX() & ~15, bz0 = ctx.origin().getZ() & ~15, bx1 = bx0 + 15, bz1 = bz0 + 15;
        boolean any = false;
        for (Sites.Site s : Sites.of(Atlas.get())) {
            if (!s.touches(bx0, bz0, bx1, bz1)) continue;
            any = true;
            Sites.Shape shape = Sites.shape(s.template(), level.holderLookup(Registries.BLOCK));
            BoundingBox box = new BoundingBox(bx0, level.getMinY(), bz0, bx1, level.getMaxY(), bz1);
            BlockPos pos = new BlockPos(s.x0(), s.y0(), s.z0());
            if (s.channel()) footings(level, s, shape, bx0, bz0);
            else level(level, s, bx0, bz0);
            if (shape.dense() != null) {
                volume(level, s, shape.dense(), bx0, bz0);
                continue;
            }
            StructurePlaceSettings settings = new StructurePlaceSettings().setBoundingBox(box).setIgnoreEntities(true)
                    .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
            shape.template().placeInWorld(level, pos, pos, settings, RandomSource.create(s.id().hashCode()), 2);
            if (s.template().equals(Sites.STATION)) StationSpawners.place(level, s, box);
        }
        return any;
    }

    /** Writes the part of a dense volume inside this chunk. No shape updates: what it holds is already consistent. */
    private static void volume(WorldGenLevel level, Sites.Site s, Sites.Dense v, int bx0, int bz0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int y1 = Math.min(v.sy(), level.getMaxY() + 1 - s.y0()), y0 = Math.max(0, level.getMinY() - s.y0());
        for (int z = Math.max(bz0, s.z0()); z <= Math.min(bz0 + 15, s.z0() + v.sz() - 1); z++)
            for (int x = Math.max(bx0, s.x0()); x <= Math.min(bx0 + 15, s.x0() + v.sx() - 1); x++)
                for (int y = y0; y < y1; y++) {
                    BlockState state = v.at(x - s.x0(), y, z - s.z0());
                    if (state == null) continue;
                    level.setBlock(p.set(x, s.y0() + y, z), state, 2);
                    // seeded by position and world, so the same ship holds different things in another world
                    if (state.is(Blocks.CHEST))
                        RandomizableContainer.setBlockEntityLootTable(level,
                                RandomSource.create(level.getSeed() ^ p.asLong()), p.immutable(), SHIP_LOOT);
                }
    }

    private static void level(WorldGenLevel level, Sites.Site s, int bx0, int bz0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // The station's box is mostly its four high arms, so its pad is smaller than the box and keeps grass.
        boolean station = s.template().equals(Sites.STATION);
        double r = station ? 44 : Math.min(s.sx(), s.sz()) / 2.0;
        for (int z = bz0; z <= bz0 + 15; z++)
            for (int x = bx0; x <= bx0 + 15; x++) {
                if (Math.hypot(x - s.centreX(), z - s.centreZ()) > r) continue;
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                for (int y = s.baseY() + 1; y <= top; y++) level.setBlock(p.set(x, y, z), AIR, 2);
                int solid = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
                for (int y = solid + 1; y < s.baseY(); y++) level.setBlock(p.set(x, y, z), Blocks.DIRT.defaultBlockState(), 2);
                level.setBlock(p.set(x, s.baseY(), z), (station ? Blocks.GRASS_BLOCK : Blocks.COARSE_DIRT).defaultBlockState(), 2);
            }
    }

    /** Clear trees from every column the template builds in, and carry its bottom layer down to solid ground. */
    private static void footings(WorldGenLevel level, Sites.Site s, Sites.Shape shape, int bx0, int bz0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = Math.max(bz0, s.z0()); z <= Math.min(bz0 + 15, s.z0() + s.sz() - 1); z++)
            for (int x = Math.max(bx0, s.x0()); x <= Math.min(bx0 + 15, s.x0() + s.sx() - 1); x++) {
                int k = (x - s.x0()) + (z - s.z0()) * s.sx();
                if (!shape.built()[k]) continue;
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                for (int y = s.baseY() + 1; y <= top; y++) {
                    BlockState above = level.getBlockState(p.set(x, y, z));
                    if (above.is(BlockTags.LOGS) || above.is(BlockTags.LEAVES)) level.setBlock(p, AIR, 2);
                }
                BlockState foot = shape.foot()[k];
                if (foot == null) continue;
                for (int y = s.y0() - 1; y > level.getMinY(); y--) {
                    BlockState under = level.getBlockState(p.set(x, y, z));
                    if (!under.isAir() && under.getFluidState().isEmpty() && !under.canBeReplaced()) break;
                    level.setBlock(p, foot, 2);
                }
            }
    }
}
