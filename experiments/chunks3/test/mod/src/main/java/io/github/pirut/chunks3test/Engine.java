package io.github.pirut.chunks3test;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The only door from the harness to Chunks3. {@code cubic/CubicEngine} implements it; a --stub build
 * leaves that class out, so the harness itself can be run before the engine compiles.
 */
public interface Engine {
    default void register() {}
    default boolean active() { return false; }
    /** Ground height of a column, from the generator. */
    default int surfaceY(ServerLevel level, int x, int z) { return 63; }
    default void loadAround(ServerLevel level, BlockPos pos) {}
    default String describe(ServerLevel level) { return "stub: no cubic engine"; }
    default int loadedCubes(ServerLevel level) { return 0; }
    /** Client: whether the cube at a position has arrived. */
    default boolean clientHasCube(BlockPos pos) { return true; }
    /** Client: cube meshes still to build. */
    default int clientPending() { return 0; }
    /** Client: numbers that stop changing once the near and far terrain are drawn. */
    default String clientProgress() { return ""; }
}
