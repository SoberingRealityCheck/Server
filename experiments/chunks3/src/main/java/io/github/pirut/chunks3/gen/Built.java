package io.github.pirut.chunks3.gen;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Something large that stands in a {@link SurfaceGenerator}'s land: a ruined town, a space elevator. It is written over
 * the finished ground, trees, plants and vanilla structures, and drawn in the far view. Give it to the generator with
 * {@link SurfaceGenerator#add}.
 *
 * <p>Every method is called from many threads at once and must give the same answer each time, whatever was asked before.
 * One whose data is not at hand yet throws what {@link CubeGenerator#missingData} recognises, and is asked again later.
 */
public interface Built {
    int NOTHING = Integer.MIN_VALUE;

    /** The highest block over a column that keeps out skylight, or {@link #NOTHING}. Must be exact: light starts from it. */
    int skyTop(int x, int z);

    /** The height it reaches over a square of columns, bounds included, or {@link #NOTHING}. May be too high, never too low. */
    int top(int x0, int z0, int x1, int z1);

    /** Whether the place is taken: vanilla's surface structures keep out. */
    default boolean covers(int x, int z) { return false; }

    /**
     * Writes its part of a cube: blocks into {@code section}, by position in the cube, and tags at absolute positions inside
     * the cube. Asked for every cube whose square has a {@link #top}, however deep, except those above it.
     */
    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities);

    /**
     * The last far level it shows at. Beyond it nothing here is asked, not even {@link #top}: what looks closely at the
     * land to find its places must not do so as far as the horizon.
     */
    default int farthest() { return Integer.MAX_VALUE; }

    /** Takes one far voxel, by its index from the corner. Voxels outside the box are ignored. */
    interface Voxels { void set(int vx, int vy, int vz, BlockState state); }

    /**
     * Draws it into a far column: 16 x {@code height} x 16 voxels of {@code 1 << level} blocks, the first at
     * (x0, y0, z0). The ground's voxels are already there, trees come after and only fill what is left empty.
     */
    void far(int level, int x0, int y0, int z0, int height, Voxels out);

    /**
     * Gives what of it is too thin for a far column's voxels and stands in a square of columns, bounds included. Asked at
     * every level, also beyond {@link #farthest()}, so it picks its own, and reads no finer map than suits the level.
     */
    default void slim(int level, int x0, int z0, int x1, int z1, Slim.Out out) {}
}
