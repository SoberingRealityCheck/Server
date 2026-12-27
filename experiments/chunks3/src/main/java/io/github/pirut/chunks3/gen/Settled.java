package io.github.pirut.chunks3.gen;

import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SnowyBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The last step of a cube: takes out what would drop at the first block update beside it, such as a flower on a tree
 * trunk, the upper half of tall grass whose lower half another plant took, or a torch whose wall was carved away. Trees,
 * plants, structures and ruins are each written over the others, so none of them can see to this itself.
 *
 * <p>A block at the edge of its cube may rest on the next one, so that one is looked at as it was before its own
 * settling, and what rests on something loose is loose too. The answer therefore does not depend on which cube is made first.
 */
final class Settled implements LevelReader {
    /** A cube as drawn, before settling. */
    interface Drawn { LevelChunkSection cube(int cx, int cy, int cz); }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    /** Whether a state needs anything about it, found by asking whether it would stay in empty air. */
    private static final ConcurrentHashMap<BlockState, Boolean> NEEDY = new ConcurrentHashMap<>();

    private final ServerLevel level;
    private final SurfaceGenerator gen;
    private final Drawn drawn;
    private final int cx, cy, cz;
    private final LevelChunkSection own;
    private final LevelChunkSection[] beside = new LevelChunkSection[27];
    private final Long2BooleanOpenHashMap known = new Long2BooleanOpenHashMap();
    private int light;

    private Settled(ServerLevel level, SurfaceGenerator gen, Drawn drawn, LevelChunkSection own, int cx, int cy, int cz) {
        this.level = level; this.gen = gen; this.drawn = drawn; this.own = own;
        this.cx = cx; this.cy = cy; this.cz = cz;
    }

    /** Whether a cube holds anything that could come loose. */
    static boolean concerns(ServerLevel level, LevelChunkSection section) {
        return section.maybeHas(state -> sand(state) || state.getBlock() instanceof LeavesBlock || needy(level, state));
    }

    private static boolean sand(BlockState state) { return state.is(Blocks.SAND) || state.is(Blocks.RED_SAND); }

    private static boolean needy(ServerLevel level, BlockState state) {
        if (state.isAir()) return false;
        Boolean known = NEEDY.get(state);
        if (known != null) return known;
        boolean needy;
        try {
            Settled nothing = new Settled(level, null, null, null, 0, 0, 0);
            needy = state.getBlock() instanceof DoublePlantBlock || state.getBlock() instanceof CarpetBlock || !state.canSurvive(nothing, BlockPos.ZERO);
        } catch (RuntimeException asksMore) {
            needy = false;
        }
        NEEDY.put(state, needy);
        return needy;
    }

    /** Settles {@code section}, whose drawn form {@code drawn} may be asked for and must not be the same object. */
    static void settle(ServerLevel level, SurfaceGenerator gen, Drawn drawn, LevelChunkSection drawnHere, LevelChunkSection section, int cx, int cy, int cz) {
        Settled at = new Settled(level, gen, drawn, drawnHere, cx, cy, cz);
        for (int i = 0; i < 4096; i++) {
            int lx = i & 15, lz = i >> 4 & 15, ly = i >> 8;
            BlockState state = drawnHere.getBlockState(lx, ly, lz);
            boolean sand = sand(state), leaves = state.getBlock() instanceof LeavesBlock;
            if (!sand && !leaves && (state.isAir() || !needy(level, state))) continue;
            int x = (cx << 4) + lx, y = (cy << 4) + ly, z = (cz << 4) + lz;
            if (sand) {
                // As vanilla does: a roof of sand over a cave would come down, so its underside is stone.
                if (at.drawn(x, y - 1, z).isAir()) put(section, lx, ly, lz, (state.is(Blocks.SAND) ? Blocks.SANDSTONE : Blocks.RED_SANDSTONE).defaultBlockState());
                continue;
            }
            if (leaves ? at.joined(x, y, z) : at.holds(state, x, y, z)) continue;
            put(section, lx, ly, lz, at.instead(state, x, y, z));
            if (ly == 0) continue;
            BlockState below = section.getBlockState(lx, ly - 1, lz);
            if (below.hasProperty(SnowyBlock.SNOWY) && below.getValue(SnowyBlock.SNOWY)) put(section, lx, ly - 1, lz, below.setValue(SnowyBlock.SNOWY, false));
        }
    }

    /** Past the section's own setter, where Lithium keeps counts that a copied section does not have yet; they are made anew afterwards. */
    private static void put(LevelChunkSection section, int x, int y, int z, BlockState state) { section.getStates().getAndSetUnchecked(x, y, z, state); }

    /** What stands in for a loose block: the short kind of a tall plant that lost its top, else nothing (or the water it stood in). */
    private BlockState instead(BlockState state, int x, int y, int z) {
        Block small = state.is(Blocks.TALL_GRASS) ? Blocks.SHORT_GRASS : state.is(Blocks.LARGE_FERN) ? Blocks.FERN : state.is(Blocks.TALL_SEAGRASS) ? Blocks.SEAGRASS : null;
        if (small != null && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER && stays(small.defaultBlockState(), x, y, z)) return small.defaultBlockState();
        return state.getFluidState().createLegacyBlock();
    }

    /** Whether a leaf has anything at all beside it. One that has not was left over where trees and buildings cut into each other. */
    private boolean joined(int x, int y, int z) {
        for (Direction d : Direction.values()) {
            // This cube's own blocks first: the next cube may not have been drawn yet.
            if ((x + d.getStepX() >> 4) == cx && (y + d.getStepY() >> 4) == cy && (z + d.getStepZ() >> 4) == cz && !drawn(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()).isAir()) return true;
        }
        for (Direction d : Direction.values()) if (!drawn(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()).isAir()) return true;
        return false;
    }

    private boolean holds(BlockState state, int x, int y, int z) {
        long key = BlockPos.asLong(x - (cx << 4), y - (cy << 4), z - (cz << 4));
        if (known.containsKey(key)) return known.get(key);
        known.put(key, true);  // two that lean on each other stay
        boolean holds = whole(state, x, y, z) && stays(state, x, y, z) && !(state.getBlock() instanceof CarpetBlock && soft(x, y - 1, z));
        known.put(key, holds);
        return holds;
    }

    /** A tall plant's lower half needs its upper; the upper asks for the lower itself. */
    private boolean whole(BlockState state, int x, int y, int z) {
        if (!(state.getBlock() instanceof DoublePlantBlock) || state.getValue(DoublePlantBlock.HALF) != DoubleBlockHalf.LOWER) return true;
        BlockState above = drawn(x, y + 1, z);
        return above.is(state.getBlock()) && above.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER;
    }

    private boolean stays(BlockState state, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        int before = light;
        try {
            // Some plants need light and some dark; which it will be is not known yet.
            light = 0;
            if (state.canSurvive(this, pos)) return true;
            light = 15;
            if (state.canSurvive(this, pos)) return true;
            // A plant on stone or planks is out of place, not loose: ruins and rocky deserts have them.
            Block block = state.getBlock();
            if (block instanceof DoublePlantBlock && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER) return false;
            // Other mods' cacti are neither class; what is fixed to a wall or hangs needs more than ground under it.
            boolean fixed = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) || state.hasProperty(BlockStateProperties.HANGING) || block instanceof VineBlock || block instanceof MultifaceBlock;
            return !fixed && footing(pos.below());
        } catch (UnsupportedOperationException asksMore) {
            return true;
        } finally {
            light = before;
        }
    }

    private boolean footing(BlockPos pos) { return getBlockState(pos).isFaceSturdy(this, pos, Direction.UP); }

    /** The game lets a carpet of moss lie on a blade of grass, or on water. */
    private boolean soft(int x, int y, int z) {
        BlockState below = drawn(x, y, z);
        return below.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    private BlockState drawn(int x, int y, int z) {
        int dx = (x >> 4) - cx, dy = (y >> 4) - cy, dz = (z >> 4) - cz;
        LevelChunkSection section = own;
        if ((dx | dy | dz) != 0) {
            // Kelp and vines can run on through more than one whole cube.
            if (Math.abs(dx) > 1 || Math.abs(dy) > 1 || Math.abs(dz) > 1) return drawn.cube(cx + dx, cy + dy, cz + dz).getBlockState(x & 15, y & 15, z & 15);
            int i = (dy + 1) * 9 + (dz + 1) * 3 + dx + 1;
            section = beside[i];
            if (section == null) section = beside[i] = drawn.cube(cx + dx, cy + dy, cz + dz);
        }
        return section.getBlockState(x & 15, y & 15, z & 15);
    }

    // The world as a block about to be judged sees it -----------------------------------------------

    @Override public BlockState getBlockState(BlockPos pos) {
        if (own == null) return AIR;
        BlockState state = drawn(pos.getX(), pos.getY(), pos.getZ());
        return !needy(level, state) || holds(state, pos.getX(), pos.getY(), pos.getZ()) ? state : state.getFluidState().createLegacyBlock();
    }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Nullable @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public int getBrightness(LightLayer layer, BlockPos pos) { return light; }
    @Override public int getRawBrightness(BlockPos pos, int darkening) { return light; }
    @Override public boolean canSeeSky(BlockPos pos) { return true; }
    @Override public int getHeight(Heightmap.Types type, int x, int z) { return gen == null ? 0 : gen.surfaceY(x, z) + 1; }
    @Override public int getHeight() { return level.getHeight(); }
    @Override public int getMinY() { return level.getMinY(); }
    @Override public int getSkyDarken() { return 0; }
    @Override public int getSeaLevel() { return level.getSeaLevel(); }
    @Override public boolean isClientSide() { return false; }
    @Override public boolean hasChunk(int x, int z) { return true; }
    @Override public DimensionType dimensionType() { return level.dimensionType(); }
    @Override public RegistryAccess registryAccess() { return level.registryAccess(); }
    @Override public FeatureFlagSet enabledFeatures() { return level.enabledFeatures(); }
    @Override public WorldBorder getWorldBorder() { return level.getWorldBorder(); }
    @Override public EnvironmentAttributeReader environmentAttributes() { return EnvironmentAttributeReader.EMPTY; }
    @Override public Holder<Biome> getUncachedNoiseBiome(int qx, int qy, int qz) {
        if (gen == null) throw new UnsupportedOperationException();
        return gen.biomeAt(qx << 2, qy << 2, qz << 2);
    }
    @Override public Holder<Biome> getNoiseBiome(int qx, int qy, int qz) { return getUncachedNoiseBiome(qx, qy, qz); }

    // Nothing that grows or hangs asks for these; one that does is left alone.
    @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean required) { throw new UnsupportedOperationException(); }
    @Override public BlockGetter getChunkForCollisions(int x, int z) { throw new UnsupportedOperationException(); }
    @Override public List<VoxelShape> getEntityCollisions(@Nullable Entity entity, AABB box) { return List.of(); }
    @Override public BiomeManager getBiomeManager() { throw new UnsupportedOperationException(); }
    @Override public LevelLightEngine getLightEngine() { throw new UnsupportedOperationException(); }
}
