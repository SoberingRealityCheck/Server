package dev.elysium.fences;

import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** The 1:1 world keeps its land in cubes. Only touched when Chunks3 is installed. */
public final class Cubes {
    private Cubes() {}

    /** Before the cube is sent to anyone. */
    public static void loaded(CubeWorld cubes, Cube cube) {
        if (!Touched.on || !(cubes.level() instanceof ServerLevel level)) return;
        Joining.loaded(level, new Joining.Land() {
            @Override public LevelChunkSection section(int x, int y, int z) {
                Cube at = cubes.cubeAtBlock(x << 4, y << 4, z << 4);
                return at == null ? null : at.section;
            }
            @Override public void changed(BlockPos pos) { cubes.blockChanged(pos); }
        }, cube.x, cube.y, cube.z);
    }
}
