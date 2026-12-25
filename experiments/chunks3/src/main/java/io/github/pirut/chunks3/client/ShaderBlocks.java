package io.github.pirut.chunks3.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import javax.annotation.Nullable;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The far terrain's hooks for shader packs. Shader packs are not supported in this port, so these all
 * say none is in use and do nothing.
 */
final class ShaderBlocks {
    static final boolean IRIS = false;

    private ShaderBlocks() {}

    /** The pack's block ids: always none. */
    @Nullable static Object2IntMap<BlockState> ids() { return null; }

    static boolean packInUse() { return false; }

    /** The pack's Voxy fragment code: always none. */
    @Nullable static FarShaders.PackPatch voxyPatch() { return null; }

    static void begin(BufferBuilder builder, @Nullable Object2IntMap<BlockState> ids, BlockState state, boolean fluid,
                      int x, int y, int z) {}

    static void end(BufferBuilder builder, @Nullable Object2IntMap<BlockState> ids) {}
}
