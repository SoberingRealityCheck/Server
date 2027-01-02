package io.github.pirut.chunks3.gen;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Deterministic cube source. Implementations are called from several worker threads at once and
 * must return identical cubes for the same seed, so unedited cubes never need saving.
 */
public interface CubeGenerator {
    String id();
    LevelChunkSection generate(int cubeX, int cubeY, int cubeZ);
    /**
     * The same cube, adding what it starts with beyond blocks: block entity tags (spawners, loot
     * chests) to {@code blockEntities} and entity tags (chest minecarts) to {@code entities}, both
     * at absolute positions inside the cube.
     */
    default LevelChunkSection generate(int cubeX, int cubeY, int cubeZ, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        return generate(cubeX, cubeY, cubeZ);
    }
    /** The nearest generated structure of a kind (a structure id) within {@code radius} chunks, or null. Slow; call off-thread. */
    default @javax.annotation.Nullable net.minecraft.core.BlockPos locate(java.util.function.Predicate<net.minecraft.world.level.levelgen.structure.Structure> structure, int x, int z, int radius) { return null; }
    /** Starts of this world's structures reaching a chunk column, at real heights. */
    /**
     * Whether {@link #structureStarts} has its answer for a chunk column at hand. If not, it is being worked out from now on.
     * On the server's own thread {@code structureStarts} is empty until then.
     */
    default boolean structuresKnown(int chunkX, int chunkZ) { return true; }
    default List<net.minecraft.world.level.levelgen.structure.StructureStart> structureStarts(int chunkX, int chunkZ) { return List.of(); }
    /** One structure's start in a chunk at real heights, or null. */
    default @javax.annotation.Nullable net.minecraft.world.level.levelgen.structure.StructureStart structureStart(net.minecraft.world.level.levelgen.structure.Structure structure, int chunkX, int chunkZ) { return null; }
    /** A start of a structure in a chunk as /place structure makes one, in any biome, at real heights; null where it cannot start. */
    default @javax.annotation.Nullable net.minecraft.world.level.levelgen.structure.StructureStart placedStructure(net.minecraft.world.level.levelgen.structure.Structure structure, int chunkX, int chunkZ) { return null; }
    /** The chunk generator vanilla structure code sees this world through, at real heights, or null where it has none. */
    default @javax.annotation.Nullable net.minecraft.world.level.chunk.ChunkGenerator structureView() { return null; }
    /**
     * The nearest biome passing a test, searched as vanilla's /locate biome does: columns every {@code step} blocks
     * spiralling out to {@code radius}, the ground's biome first, then the caves under it. Null where there is none.
     */
    default @javax.annotation.Nullable com.mojang.datafixers.util.Pair<net.minecraft.core.BlockPos, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> findBiome(
            java.util.function.Predicate<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> biomes, net.minecraft.core.BlockPos from, int radius, int step) { return null; }
    /** What structures reach a block, for checking. */
    default String structuresAt(int x, int y, int z) { return ""; }
    /** The biome generated at a block, worked out without generating its cube, or null if unknown. */
    default @javax.annotation.Nullable net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome(int x, int y, int z) { return null; }
    /** Called on the server thread just before a player gets the first cube of a column, to send along what else the client needs. */
    default void columnSent(net.minecraft.server.level.ServerPlayer player, int cubeX, int cubeZ) {}
    /** Called once the server level the cubes are for exists, before any cube generates there. */
    default void attach(ServerLevel level) {}
    /** Generated ground height (top solid block) for a column. */
    int surfaceY(int x, int z);
    /** What this generator is made of beyond the mods installed, such as the version of its map: another answer means the same place may come out different. */
    default String edition() { return ""; }
    /** Hands over the notes on land already visited, which the generator must keep to. Called once, before {@link #attach}. */
    default void remember(Explored explored) {}
    /** A height, by cube Y, above which a cube column holds nothing generated. May be too high, never too low. */
    default int highestCube(int cubeX, int cubeZ) {
        int high = Integer.MIN_VALUE;
        for (int i = 0; i < 256; i++) high = Math.max(high, skyTopY((cubeX << 4) + (i & 15), (cubeZ << 4) + (i >> 4)));
        return high >> 4;
    }
    /**
     * What stands on the ground of a cube column and reaches past it, such as a ruin: for each, the cube columns it covers and
     * its lowest and highest cube Y. Whoever sees one end should find the rest unchanged later. Slow; call off-thread.
     */
    default List<Whole> wholes(int cubeX, int cubeZ) { return List.of(); }
    /** Something built, by the {@link io.github.pirut.chunks3.CubeKey#column} of each cube column it covers. */
    record Whole(it.unimi.dsi.fastutil.longs.LongList columns, int low, int high) {}
    /**
     * Lowest generated ground of a 16 by 16 cube column, for telling which cubes lie buried under it. Slow the first
     * time for a column; call off-thread.
     */
    default int lowestGround(int cubeX, int cubeZ) {
        int low = Integer.MAX_VALUE;
        for (int i = 0; i < 256; i++) low = Math.min(low, surfaceY((cubeX << 4) + (i & 15), (cubeZ << 4) + (i >> 4)));
        return low;
    }
    /** Top generated water block of a column, or {@link Integer#MIN_VALUE} where it is dry. */
    default int waterY(int x, int z) { return Integer.MIN_VALUE; }
    /** Highest generated block that blocks skylight in a column, used as the initial sky top. */
    default int skyTopY(int x, int z) { return surfaceY(x, z); }
    /**
     * Fills a far-terrain column at a level: 16^3-voxel sections whose voxels are 2^level blocks,
     * covering every height the column's surface (and anything on it) can reach. Called from
     * worker threads.
     */
    void farColumn(int level, int columnX, int columnZ, FarColumn out);
    /** One point of distant land: its ground, the top water block over it (or {@link Integer#MIN_VALUE}) and its biome (null when not asked for). */
    record Glimpse(int ground, int water, @javax.annotation.Nullable net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {}
    /**
     * What a far level shows at a point, for maps of land nobody has been to. As cheap as the far view, and from the same
     * data; the biome costs several times the height. Null where the generator can't say. Any thread; fails like {@link #farColumn}.
     */
    default @javax.annotation.Nullable Glimpse glimpse(int level, int x, int z, boolean biome) { return null; }

    /** Top of the ground floor of the building on a column, or {@link Integer#MIN_VALUE} where none was generated. For maps. */
    default int buildingFloor(int x, int z) { return Integer.MIN_VALUE; }
    /** Something large that was built, for maps: what it is ({@code castle}, {@code village}, ...) and a block on the ground in its middle. */
    record Place(String kind, net.minecraft.core.BlockPos at) {}
    /**
     * The places whose middle is in a rectangle of blocks, corners included. The server thread asks, about every half second
     * for each player: must not wait, and leaves out what is not worked out yet.
     */
    default List<Place> places(int x0, int z0, int x1, int z1) { return List.of(); }

    /** Top block of the sea: players arrive on ground above it. */
    int seaLevel();
    /** Ground too cold or high for a new arrival to start on. */
    default boolean barren(int x, int z, int y) { return false; }
    /** Block X and Z around which new players arrive. */
    default int[] arrival() { return new int[]{0, 0}; }
    /** Where a block column is in the generator's own terms (such as latitude and longitude), or empty. */
    default String place(int x, int z) { return ""; }
    /**
     * Where a player standing at {@code feet} is, in the generator's own words (such as latitude,
     * longitude and height above the sea), for the /cubes where reply; empty for the engine's plain answer.
     */
    default String describe(net.minecraft.core.BlockPos feet) { return ""; }
    /**
     * Whether a failure while generating was the generator's data not being at hand yet, such as a
     * download server not answering: the engine then asks again a little later rather than giving up.
     */
    default boolean missingData(Throwable failure) { return false; }
    /** Highest Y anything is generated at: above it every unedited cube is air and is never made. */
    default int highestGenerated() { return io.github.pirut.chunks3.CubeWorld.MAX_Y; }
    /**
     * For a world projected onto a sphere with Web Mercator (as the Earth is), its metres per block at
     * its home latitude; the far terrain then scales its haze to ground distance. 0 for a flat world.
     */
    default double mercatorMetresPerBlock() { return 0; }
    /** Credits for the data the world is made from, shown to players entering it, or empty. */
    default String credits() { return ""; }
    /** Loads whatever generating near a point will need, so the server thread never waits on it. Blocks; call off-thread. */
    default void prepare(int x, int z) {}
    /** Loads only what the cubes about a point need, before {@link #prepare} loads the rest. Blocks; call off-thread. */
    default void prepareNear(int x, int z) { prepare(x, z); }
    /** Loads what {@link #prepare} does and what the far levels read as far as they reach, for a player arriving. Blocks; call off-thread. */
    default void prepareFar(int x, int z) { prepare(x, z); }
}
